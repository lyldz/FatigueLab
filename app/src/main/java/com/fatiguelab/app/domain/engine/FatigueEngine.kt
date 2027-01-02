package com.fatiguelab.app.domain.engine

import kotlin.math.exp
import kotlin.math.ln

/**
 * Yorgunluk/toparlanma modeli ayarları.
 *
 * Varsayılanlar: 48 saat yarı ömür, set başına 0,35 kazanç, 500 kg referans
 * hacim (100 kg × 5 tekrar = 1 birim), vücut ağırlığı setlerinde 20 tekrar
 * referans, ikincil kaslar %50 katkı, RPE yoksa 7,5 varsayılan efor.
 */
data class FatigueConfig(
    val baseHalfLifeHours: Double = 48.0,
    val secondaryFactor: Double = MuscleGroups.SECONDARY_FACTOR,
    val volumeReferenceKg: Double = 500.0,
    val bodyweightRepsReference: Double = 20.0,
    val baseSetLoad: Double = 0.5,
    val stimulusGain: Double = 0.35,
    val defaultRpe: Double = 7.5,
    val recoveredThreshold: Float = 0.2f,
    /** İstenirse kas grubu bazlı özel yarı ömür (saat). */
    val halfLifeHoursByMuscle: Map<String, Double> = emptyMap(),
)

/** Tek bir kas grubunun anlık yorgunluk durumu. */
data class MuscleFatigue(
    val muscleGroup: String,
    /** 0f..1f arası yorgunluk (1 = tamamen yorgun). */
    val fatigue: Float,
    /** 0f..100f arası yüzde; [com.fatiguelab.app.ui.theme.fatigueHeatColor] ile uyumlu. */
    val fatiguePercent: Float,
    /** Şu an aktif (sönümlenmiş) toplam uyarı birimi. */
    val activeStimulus: Double,
    val lastTrainedEpochMillis: Long?,
    val hoursSinceLastSet: Double?,
    /** Yorgunluk eşiğin altına düşene kadar tahmini saat; zaten toparlanmışsa 0. */
    val estimatedRecoveryHours: Double,
    val recovered: Boolean,
)

data class FatigueSnapshot(
    val computedAtEpochMillis: Long,
    val recoverySpeedMultiplier: Float,
    val muscles: Map<String, MuscleFatigue>,
) {
    fun forMuscle(muscleGroup: String): MuscleFatigue? = muscles[muscleGroup]

    val hottestMuscle: MuscleFatigue?
        get() = muscles.values.maxByOrNull { it.fatigue }

    val fatigueByMuscle: Map<String, Float>
        get() = muscles.mapValues { (_, value) -> value.fatigue }
}

/**
 * Kas grubu bazlı yorgunluk ve toparlanma motoru.
 *
 * Model:
 * - Her çalışma seti, hacim ve RPE/efor yükünü birleştiren bir uyarı üretir:
 *   `stimulus = kazanç × (0,5 + normalize hacim) × (RPE / 10)`.
 *   Hacim `ağırlık × tekrar / 500 kg`; vücut ağırlığı setlerinde `tekrar / 20`.
 *   RPE yoksa veya geçersizse 7,5 varsayılır. İkincil kaslar aynı uyarıyı
 *   %50 katkıyla alır.
 * - Uyarı zamana bağlı üstel olarak sönümlenir:
 *   `decay = exp(-ln2 × saat × çarpan / yarıÖmür)` (`yarı ömür = 48 saat`).
 *   `recoverySpeedMultiplier` (0,8–1,2) toparlanma hızını ölçekler: 1,2 daha
 *   hızlı, 0,8 daha yavaş toparlanma demektir.
 * - Kas grubunun anlık yorgunluğu doygun üstel toplamdir:
 *   `fatigue = 1 - exp(-Σ aktif uyarı)` ve `0f..1f` aralığına kırpılır.
 * - [MuscleFatigue.fatiguePercent] = `fatigue × 100f`, böylece `ThermalScale`
 *   (`fatigueHeatColor`) doğrudan kullanılabilir.
 */
class FatigueEngine(
    private val config: FatigueConfig = FatigueConfig(),
) {

    /**
     * [sessions] içindeki tüm çalışma setlerinden [nowEpochMillis] anındaki
     * kas grubu yorgunluk anlık görüntüsünü üretir. Isınma ve tamamlanmamış
     * setler yok sayılır. Veri yoksa tüm gruplar 0f ve toparlanmış döner.
     */
    fun computeSnapshot(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        recoverySpeedMultiplier: Float = 1f,
    ): FatigueSnapshot {
        val multiplier = if (recoverySpeedMultiplier.isFinite() && recoverySpeedMultiplier > 0f) {
            recoverySpeedMultiplier.toDouble()
        } else {
            1.0
        }
        val activeStimulus = LinkedHashMap<String, Double>()
        MuscleGroups.ALL.forEach { activeStimulus[it] = 0.0 }
        val lastTrained = HashMap<String, Long>()

        for (session in sessions) {
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                val reps = set.reps
                if (reps <= 0) continue
                val weight = if (set.weightKg.isFinite() && set.weightKg > 0.0) set.weightKg else 0.0
                val effort = effectiveEffort(set.rpe)
                val normalizedVolume = if (weight > 0.0) {
                    (weight * reps) / safePositive(config.volumeReferenceKg, 500.0)
                } else {
                    reps / safePositive(config.bodyweightRepsReference, 20.0)
                }
                val stimulus = config.stimulusGain *
                    (config.baseSetLoad.coerceAtLeast(0.0) + normalizedVolume) *
                    effort
                if (!stimulus.isFinite() || stimulus <= 0.0) continue

                val setTime = set.timestampEpochMillis.takeIf { it > 0L } ?: session.dateEpochMillis
                // Gelecek tarihli setler henüz gerçekleşmediği için yorgunluğa yazılmaz.
                if (setTime > nowEpochMillis) continue
                val elapsedHours =
                    ((nowEpochMillis - setTime).coerceAtLeast(0L)).toDouble() / HOUR_MILLIS
                val primary = resolveGroup(set.muscleGroup)
                    ?: MuscleGroups.classifyName(set.exerciseName).primary
                val secondary = set.secondaryMuscleGroups
                    .mapNotNull(::resolveGroup)
                    .filter { it != primary }
                    .distinct()

                addStimulus(activeStimulus, lastTrained, primary, stimulus, setTime, elapsedHours, multiplier)
                for (group in secondary) {
                    addStimulus(
                        activeStimulus,
                        lastTrained,
                        group,
                        stimulus * config.secondaryFactor.coerceAtLeast(0.0),
                        setTime,
                        elapsedHours,
                        multiplier,
                    )
                }
            }
        }

        val extraGroups = activeStimulus.keys
            .filter { it !in MuscleGroups.ALL }
            .sorted()
        val orderedGroups = MuscleGroups.ALL + extraGroups
        val muscles = LinkedHashMap<String, MuscleFatigue>()
        val recoveredThreshold = config.recoveredThreshold.toDouble().coerceIn(0.0, 0.99)

        for (group in orderedGroups) {
            val total = activeStimulus[group] ?: 0.0
            val rawFatigue = if (total > 0.0) 1.0 - exp(-total) else 0.0
            val fatigue = rawFatigue.coerceIn(0.0, 1.0).toFloat()
            val last = lastTrained[group]
            val fatigueDouble = fatigue.toDouble()
            val recovered = fatigueDouble <= recoveredThreshold
            val recoveryHours = if (recovered) {
                0.0
            } else {
                recoveryHoursForStimulus(group, total, recoveredThreshold, multiplier)
            }
            muscles[group] = MuscleFatigue(
                muscleGroup = group,
                fatigue = fatigue,
                fatiguePercent = (fatigue * 100f).coerceIn(0f, 100f),
                activeStimulus = total,
                lastTrainedEpochMillis = last,
                hoursSinceLastSet = last?.let {
                    ((nowEpochMillis - it).coerceAtLeast(0L)) / HOUR_MILLIS.toDouble()
                },
                estimatedRecoveryHours = recoveryHours,
                recovered = recovered,
            )
        }
        return FatigueSnapshot(
            computedAtEpochMillis = nowEpochMillis,
            recoverySpeedMultiplier = multiplier.toFloat(),
            muscles = muscles,
        )
    }

    /**
     * Verilen aktif uyarı biriminin [threshold] altına inmesi için gereken
     * saat (üstel toparlanma). Uyarı zaten eşiğin altındaysa 0.
     */
    fun recoveryHoursForStimulus(
        muscleGroup: String,
        activeStimulus: Double,
        threshold: Double = config.recoveredThreshold.toDouble().coerceIn(0.0, 0.99),
        recoverySpeedMultiplier: Double = 1.0,
    ): Double {
        if (activeStimulus <= 0.0 || !activeStimulus.isFinite()) return 0.0
        val target = threshold.coerceIn(0.0, 0.99)
        val targetStimulus = -ln(1.0 - target)
        if (activeStimulus <= targetStimulus) return 0.0
        val multiplier = if (recoverySpeedMultiplier.isFinite() && recoverySpeedMultiplier > 0.0) {
            recoverySpeedMultiplier
        } else {
            1.0
        }
        val halfLife = halfLifeFor(muscleGroup)
        return ((halfLife / (LN2 * multiplier)) * ln(activeStimulus / targetStimulus)).coerceAtLeast(0.0)
    }

    fun halfLifeFor(muscleGroup: String): Double {
        val override = config.halfLifeHoursByMuscle[muscleGroup]
        if (override != null && override.isFinite() && override > 0.0) return override
        return safePositive(config.baseHalfLifeHours, 48.0)
    }

    private fun addStimulus(
        activeStimulus: MutableMap<String, Double>,
        lastTrained: MutableMap<String, Long>,
        muscleGroup: String,
        stimulus: Double,
        setTime: Long,
        elapsedHours: Double,
        recoveryMultiplier: Double,
    ) {
        if (stimulus <= 0.0) return
        val halfLife = halfLifeFor(muscleGroup)
        val decay = exp(-LN2 * elapsedHours * recoveryMultiplier / halfLife)
        activeStimulus[muscleGroup] = (activeStimulus[muscleGroup] ?: 0.0) + stimulus * decay
        val previous = lastTrained[muscleGroup]
        if (previous == null || setTime > previous) lastTrained[muscleGroup] = setTime
    }

    private fun effectiveEffort(rpe: Double?): Double {
        val valid = rpe?.takeIf { it.isFinite() && it >= MIN_RPE && it <= MAX_RPE }
        val effective = valid ?: config.defaultRpe
        return (effective / 10.0).coerceIn(0.05, 1.0)
    }

    private fun resolveGroup(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return MuscleGroups.ALL.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    private fun safePositive(value: Double, fallback: Double): Double =
        if (value.isFinite() && value > 0.0) value else fallback

    companion object {
        const val HOUR_MILLIS: Long = 60L * 60L * 1000L
        private const val LN2 = 0.6931471805599453
        private const val MIN_RPE = 1.0
        private const val MAX_RPE = 10.0
    }
}

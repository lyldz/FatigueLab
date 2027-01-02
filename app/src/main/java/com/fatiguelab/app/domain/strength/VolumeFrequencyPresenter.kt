package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.FrequencyStatus
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.PplCategory
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.VolumeAnalyticsEngine
import com.fatiguelab.app.domain.engine.VolumeStatus

/** Hacim & Frekans ekranının 7 / 28 / 84 günlük pencere seçenekleri. */
enum class VolumeWindow(val days: Int, val labelTr: String) {
    DAYS_7(7, "7 gün"),
    DAYS_28(28, "28 gün"),
    DAYS_84(84, "84 gün"),
}

/** Tek kas grubunun MEV/MRV ve frekans satırı (UI'ya hazır). */
data class MuscleVolumeRow(
    val muscleGroup: String,
    val displayNameTr: String,
    val totalSets: Double,
    val weeklySets: Double,
    /** Pencere içinde bu kası çalıştıran farklı UTC gün sayısı. */
    val frequencyDays: Int,
    /** `frequencyDays / analiz haftası` (en az 1 hafta). */
    val weeklyFrequency: Double,
    val frequencyStatus: FrequencyStatus,
    val frequencyStatusLabelTr: String,
    val status: VolumeStatus,
    val statusLabelTr: String,
    /** Çubuk üzerindeki değer/MEV/MRV konumları (0f..1f). */
    val valueFraction: Float,
    val mevFraction: Float,
    val mrvFraction: Float,
)

/** PPL denge dilimi. */
data class PplSlice(
    val category: PplCategory,
    val labelTr: String,
    val sets: Double,
    val percent: Double,
    val fraction: Float,
)

/** Hacim & Frekans ekranının tek seferde hesaplanan modeli. */
data class VolumeFrequencySummary(
    val window: VolumeWindow,
    val range: DateRange,
    val weeks: Double,
    val sessionCount: Int,
    val workingSetCount: Int,
    val activeDays: Int,
    val mev: Int,
    val mrv: Int,
    val muscles: List<MuscleVolumeRow>,
    val ppl: List<PplSlice>,
    val hasData: Boolean,
)

/**
 * Hacim & Frekans ekranının saf sunum motoru.
 *
 * - Set/hacim eşikleri [VolumeAnalyticsEngine] ile hesaplanır; kullanıcının
 *   kayıtlı MEV/MRV değerleri doğrudan geçirilir.
 * - Haftalık frekans, motordaki oturum sayısından farklı olarak **farklı UTC
 *   gün sayısı** üzerinden hesaplanır (aynı gün iki oturum tek gün sayılır).
 * - PPL yüzdeleri sıfır toplamda güvenli biçimde `0.0` döner; NaN/∞ üretilmez.
 */
class VolumeFrequencyPresenter(
    private val engine: VolumeAnalyticsEngine = VolumeAnalyticsEngine(),
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        window: VolumeWindow,
        mev: Int = VolumeAnalyticsEngine.DEFAULT_MEV,
        mrv: Int = VolumeAnalyticsEngine.DEFAULT_MRV,
    ): VolumeFrequencySummary {
        val safeMev = mev.coerceAtLeast(1)
        val safeMrv = mrv.coerceAtLeast(safeMev + 1)
        val range = rangeFor(nowEpochMillis, window.days)
        val analytics = engine.analyzeVolume(
            sessions = sessions,
            range = range,
            mev = safeMev,
            mrv = safeMrv,
        )
        val daysByMuscle = trainingDaysByMuscle(sessions, range)
        val muscles = analytics.muscles.map { stat ->
            val days = daysByMuscle[stat.muscleGroup]?.size ?: 0
            val weeklyFrequency = if (days > 0) days / analytics.weeks else 0.0
            val frequencyStatus = when {
                weeklyFrequency >= VolumeAnalyticsEngine.OPTIMAL_FREQUENCY_PER_WEEK ->
                    FrequencyStatus.OPTIMAL

                weeklyFrequency >= VolumeAnalyticsEngine.MAINTENANCE_FREQUENCY_PER_WEEK ->
                    FrequencyStatus.MAINTENANCE

                else -> FrequencyStatus.LOW
            }
            val scale = maxOf(safeMrv.toDouble(), stat.weeklySets, 1.0)
            MuscleVolumeRow(
                muscleGroup = stat.muscleGroup,
                displayNameTr = displayNameTr(stat.muscleGroup),
                totalSets = stat.totalSets,
                weeklySets = stat.weeklySets,
                frequencyDays = days,
                weeklyFrequency = weeklyFrequency,
                frequencyStatus = frequencyStatus,
                frequencyStatusLabelTr = frequencyLabelTr(frequencyStatus),
                status = stat.status,
                statusLabelTr = volumeStatusLabelTr(stat.status),
                valueFraction = fraction(stat.weeklySets, scale),
                mevFraction = fraction(safeMev.toDouble(), scale),
                mrvFraction = fraction(safeMrv.toDouble(), scale),
            )
        }
        val pplTotal = analytics.pplBalance.totalSets
        val ppl = PplCategory.entries.map { category ->
            val sets = analytics.pplBalance.setsByCategory[category] ?: 0.0
            val percent = analytics.pplBalance.percentages[category]
                ?.takeIf { it.isFinite() }
                ?: 0.0
            PplSlice(
                category = category,
                labelTr = pplLabelTr(category),
                sets = sets,
                percent = percent,
                fraction = if (pplTotal > 0.0) (sets / pplTotal).toFloat().coerceIn(0f, 1f) else 0f,
            )
        }
        val sessionsInRange = sessions.filter { it.dateEpochMillis in range }
        val activeDays = sessionsInRange
            .map { PersonalRecordEngine.utcDayIndex(it.dateEpochMillis) }
            .distinct()
            .size
        return VolumeFrequencySummary(
            window = window,
            range = range,
            weeks = analytics.weeks,
            sessionCount = analytics.sessionCount,
            workingSetCount = analytics.workingSetCount,
            activeDays = activeDays,
            mev = safeMev,
            mrv = safeMrv,
            muscles = muscles,
            ppl = ppl,
            hasData = analytics.workingSetCount > 0,
        )
    }

    private fun trainingDaysByMuscle(
        sessions: List<TrainingSessionInput>,
        range: DateRange,
    ): Map<String, MutableSet<Long>> {
        val result = LinkedHashMap<String, MutableSet<Long>>()
        for (session in sessions) {
            if (session.dateEpochMillis !in range) continue
            val day = PersonalRecordEngine.utcDayIndex(session.dateEpochMillis)
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                val primary = resolveGroup(set.muscleGroup)
                    ?: MuscleGroups.classifyName(set.exerciseName).primary
                result.getOrPut(primary) { LinkedHashSet() }.add(day)
                val secondary = set.secondaryMuscleGroups
                    .mapNotNull(::resolveGroup)
                    .filter { it != primary }
                    .distinct()
                for (group in secondary) {
                    result.getOrPut(group) { LinkedHashSet() }.add(day)
                }
            }
        }
        return result
    }

    private fun resolveGroup(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return MuscleGroups.ALL.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    private fun fraction(value: Double, scale: Double): Float {
        if (!value.isFinite() || !scale.isFinite() || scale <= 0.0) return 0f
        return (value / scale).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        fun rangeFor(nowEpochMillis: Long, days: Int): DateRange {
            val now = nowEpochMillis.coerceAtLeast(0L)
            val endDay = PersonalRecordEngine.utcDayIndex(now)
            val safeDays = days.coerceAtLeast(1)
            val startDay = endDay - safeDays + 1L
            return DateRange(
                startEpochMillis = startDay * PersonalRecordEngine.DAY_MILLIS,
                endEpochMillis = endDay * PersonalRecordEngine.DAY_MILLIS +
                    (PersonalRecordEngine.DAY_MILLIS - 1L),
            )
        }

        fun displayNameTr(muscleGroup: String): String = when (muscleGroup) {
            MuscleGroups.CHEST -> "Göğüs"
            MuscleGroups.BACK -> "Sırt"
            MuscleGroups.SHOULDERS -> "Omuz"
            MuscleGroups.ARMS -> "Kollar"
            MuscleGroups.LEGS -> "Bacaklar"
            MuscleGroups.CORE -> "Karın"
            else -> "Diğer"
        }

        fun volumeStatusLabelTr(status: VolumeStatus): String = when (status) {
            VolumeStatus.BELOW_MEV -> "Altında"
            VolumeStatus.OPTIMAL -> "Optimal"
            VolumeStatus.ABOVE_MRV -> "MRV üstü"
        }

        fun frequencyLabelTr(status: FrequencyStatus): String = when (status) {
            FrequencyStatus.LOW -> "Düşük"
            FrequencyStatus.MAINTENANCE -> "Koruma"
            FrequencyStatus.OPTIMAL -> "Optimal"
        }

        fun pplLabelTr(category: PplCategory): String = when (category) {
            PplCategory.PUSH -> "İtiş"
            PplCategory.PULL -> "Çekiş"
            PplCategory.LEGS -> "Bacak"
            PplCategory.CORE -> "Karın"
            PplCategory.OTHER -> "Diğer"
        }
    }
}

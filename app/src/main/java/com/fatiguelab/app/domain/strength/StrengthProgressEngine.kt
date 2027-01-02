package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.aliases.ExerciseAliases
import com.fatiguelab.app.domain.engine.EffortEngine
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
import java.util.Locale

/** Kuvvet Gelişimi ekranının metrik sekmeleri. */
enum class StrengthMetric(val labelTr: String, val unitLabel: String) {
    E1RM("e1RM", "kg"),
    MAX_WEIGHT("Maks Ağırlık", "kg"),
    VOLUME("Hacim", "kg"),
    REPS("Tekrar", "tekrar"),
    RPE("RPE", "/10"),
}

/** Bir oturumdan türetilen tek trend noktası. */
data class StrengthProgressPoint(
    val sessionId: Long,
    val dateEpochMillis: Long,
    val value: Double,
    val setCount: Int,
)

/** Bir hareketin tek metrik için zaman serisi ve güvenli özetleri. */
data class StrengthProgressSeries(
    val exerciseKey: String,
    val exerciseName: String,
    val metric: StrengthMetric,
    val points: List<StrengthProgressPoint>,
) {
    val hasData: Boolean get() = points.isNotEmpty()
    val minValue: Double? get() = points.minOfOrNull { it.value }
    val maxValue: Double? get() = points.maxOfOrNull { it.value }
    val firstValue: Double? get() = points.firstOrNull()?.value
    val currentValue: Double? get() = points.lastOrNull()?.value
    val delta: Double?
        get() {
            val first = firstValue ?: return null
            val current = currentValue ?: return null
            return (current - first).takeIf { it.isFinite() }
        }
    val deltaPercent: Double?
        get() {
            val first = firstValue ?: return null
            val delta = delta ?: return null
            if (first <= 0.0) return null
            return (delta / first * 100.0).takeIf { it.isFinite() }
        }
}

/** Aranabilir hareket seçicisindeki tek satır. */
data class ExerciseSelectorItem(
    val exerciseKey: String,
    val nameTr: String,
    val nameEn: String,
    val muscleGroup: String,
    val muscleGroupTr: String,
    val hasData: Boolean,
    val sessionCount: Int,
    val workingSetCount: Int,
)

/**
 * Kuvvet Gelişimi ekranının saf hesaplama motoru.
 *
 * Her oturum tek noktaya indirgenir:
 * - [StrengthMetric.E1RM]: oturumun en yüksek RPE/RIR düzeltmeli e1RM'si.
 * - [StrengthMetric.MAX_WEIGHT]: oturumun en ağır geçerli çalışma seti.
 * - [StrengthMetric.VOLUME]: `ağırlık × tekrar` toplamı (geçersiz ağırlık 0).
 * - [StrengthMetric.REPS]: çalışma setlerinin toplam tekrarı.
 * - [StrengthMetric.RPE]: geçerli (1..10, sonlu) set RPE ortalaması; hiç
 *   geçerli RPE yoksa oturum noktası atlanır (`NaN`/eksik RPE koruması).
 *
 * `NaN`, `∞` ve geçersiz değerler seriye hiç girmez.
 */
class StrengthProgressEngine(
    private val effortEngine: EffortEngine = EffortEngine(),
) {

    fun series(
        sessions: List<TrainingSessionInput>,
        exerciseName: String,
        metric: StrengthMetric,
    ): StrengthProgressSeries {
        val key = PersonalRecordEngine.exerciseKey(exerciseName)
        val points = ArrayList<StrengthProgressPoint>()
        val ordered = sessions.sortedWith(
            compareBy<TrainingSessionInput> { it.dateEpochMillis }.thenBy { it.sessionId },
        )
        for (session in ordered) {
            val working = session.sets.filter { set ->
                set.isCompleted &&
                    !set.isWarmup &&
                    PersonalRecordEngine.exerciseKey(set.exerciseName) == key
            }
            if (working.isEmpty()) continue
            val value = sessionValue(working, metric) ?: continue
            if (!value.isFinite()) continue
            points.add(
                StrengthProgressPoint(
                    sessionId = session.sessionId,
                    dateEpochMillis = session.dateEpochMillis,
                    value = value,
                    setCount = working.size,
                ),
            )
        }
        return StrengthProgressSeries(
            exerciseKey = key,
            exerciseName = exerciseName.trim(),
            metric = metric,
            points = points,
        )
    }

    fun seriesByMetric(
        sessions: List<TrainingSessionInput>,
        exerciseName: String,
    ): Map<StrengthMetric, StrengthProgressSeries> =
        StrengthMetric.entries.associateWith { metric ->
            series(sessions, exerciseName, metric)
        }

    fun buildSelector(
        sessions: List<TrainingSessionInput>,
        catalog: List<Exercise> = emptyList(),
    ): List<ExerciseSelectorItem> {
        val directory = ExerciseNameDirectory(catalog)
        val names = LinkedHashMap<String, String>()
        val openGymIds = LinkedHashMap<String, String>()
        for (session in sessions) {
            for (set in session.sets) {
                val raw = set.exerciseName.trim()
                if (raw.isEmpty()) continue
                val key = PersonalRecordEngine.exerciseKey(raw)
                if (key.isEmpty()) continue
                names.putIfAbsent(key, raw)
                val openGymId = set.openGymId?.trim().orEmpty()
                if (openGymId.isNotEmpty() && openGymIds[key].isNullOrEmpty()) {
                    openGymIds[key] = openGymId
                }
            }
        }
        val items = names.map { (key, rawName) ->
            val info = directory.displayInfo(
                openGymId = openGymIds[key],
                analysisName = rawName,
            )
            val matchingSessions = sessions.filter { session ->
                session.sets.any { set ->
                    PersonalRecordEngine.exerciseKey(set.exerciseName) == key &&
                        set.isCompleted && !set.isWarmup
                }
            }
            val workingSets = matchingSessions.sumOf { session ->
                session.sets.count { set ->
                    PersonalRecordEngine.exerciseKey(set.exerciseName) == key &&
                        set.isCompleted && !set.isWarmup
                }
            }
            val hasData = matchingSessions.any { session ->
                session.sets.any { set -> isUsableWorkingSet(set, key) }
            }
            ExerciseSelectorItem(
                exerciseKey = key,
                nameTr = info.nameTr,
                nameEn = info.nameEn,
                muscleGroup = info.muscleGroup,
                muscleGroupTr = info.muscleGroupTr,
                hasData = hasData,
                sessionCount = matchingSessions.size,
                workingSetCount = workingSets,
            )
        }
        return items.sortedWith(
            compareByDescending<ExerciseSelectorItem> { it.hasData }
                .thenByDescending { it.sessionCount }
                .thenByDescending { it.workingSetCount }
                .thenBy { it.nameTr.lowercase(Locale.ROOT) }
                .thenBy { it.exerciseKey },
        )
    }

    fun filterSelector(
        items: List<ExerciseSelectorItem>,
        query: String,
    ): List<ExerciseSelectorItem> {
        val tokens = ExerciseNameDirectory.queryTokens(query)
        if (tokens.isEmpty()) return items
        return items.filter { item ->
            val haystack = ExerciseAliases.nfc(
                "${item.nameTr} ${item.nameEn} ${item.muscleGroupTr}",
            ).lowercase(Locale.ROOT)
            tokens.all { haystack.contains(it) }
        }
    }

    private fun isUsableWorkingSet(set: TrainingSetInput, key: String): Boolean {
        if (!set.isCompleted || set.isWarmup) return false
        if (PersonalRecordEngine.exerciseKey(set.exerciseName) != key) return false
        val validWeight = set.weightKg.isFinite() && set.weightKg > 0.0
        val validRpe = set.rpe?.let { it.isFinite() && it in 1.0..10.0 } == true
        return (validWeight && set.reps > 0) || set.reps > 0 || validRpe
    }

    private fun sessionValue(
        working: List<TrainingSetInput>,
        metric: StrengthMetric,
    ): Double? = when (metric) {
        StrengthMetric.E1RM -> working
            .mapNotNull { set -> effortEngine.estimateE1RmKg(set.weightKg, set.reps, set.rpe) }
            .filter { it.isFinite() && it > 0.0 }
            .maxOrNull()

        StrengthMetric.MAX_WEIGHT -> working
            .map { it.weightKg }
            .filter { it.isFinite() && it > 0.0 }
            .maxOrNull()

        StrengthMetric.VOLUME -> {
            var total = 0.0
            var sawSet = false
            for (set in working) {
                if (!set.weightKg.isFinite()) continue
                val weight = if (set.weightKg > 0.0) set.weightKg else 0.0
                val reps = set.reps.coerceAtLeast(0)
                total += weight * reps
                sawSet = true
            }
            if (!sawSet || !total.isFinite()) null else total
        }

        StrengthMetric.REPS -> {
            val total = working.sumOf { it.reps.coerceAtLeast(0) }
            if (total <= 0) null else total.toDouble()
        }

        StrengthMetric.RPE -> {
            val valid = working.mapNotNull { set ->
                set.rpe?.takeIf { it.isFinite() && it >= 1.0 && it <= 10.0 }
            }
            if (valid.isEmpty()) null else valid.average().takeIf { it.isFinite() }
        }
    }
}

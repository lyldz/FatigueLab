package com.fatiguelab.app.domain.model

/**
 * Liftosaur geçmiş kaydının ayrıştırılmış hâli.
 *
 * Kayıt metni Liftoscript Workouts biçimindedir; tarih, program/gün etiketi,
 * hafta/gün bilgisi ve egzersiz setleri (ağırlık, tekrar, RPE) burada tutulur.
 */
data class WorkoutHistoryRecord(
    val remoteId: String = "",
    val dateEpochMillis: Long = 0L,
    val dateRaw: String? = null,
    val programName: String? = null,
    val dayName: String? = null,
    val week: Int? = null,
    val dayInWeek: Int? = null,
    val durationSeconds: Long? = null,
    val exercises: List<WorkoutHistoryExercise> = emptyList(),
    val rawText: String? = null,
) {
    val workingSets: List<WorkoutHistorySet>
        get() = exercises.flatMap { exercise -> exercise.sets.filter { !it.isWarmup } }

    /** Isınma setleri hariç toplam tonaj (kg). */
    val totalTonnageKg: Double
        get() = workingSets.sumOf { it.weightKg * it.reps }

    fun toPositionHint(): WorkoutPositionHint = WorkoutPositionHint(
        programName = programName,
        week = week,
        dayInWeek = dayInWeek,
        dayName = dayName,
        phase = null,
    )
}

data class WorkoutHistoryExercise(
    val name: String,
    val equipment: String? = null,
    val sets: List<WorkoutHistorySet> = emptyList(),
)

data class WorkoutHistorySet(
    val reps: Int,
    val weightKg: Double,
    val weightRaw: String? = null,
    val rpe: Double? = null,
    val isWarmup: Boolean = false,
    val setOrder: Int = 0,
)

/** Ağırlık birimi dönüşümleri ve Epley 1RM hesabı için yardımcılar. */
object WeightMath {
    const val LB_TO_KG = 0.45359237
    private const val KG_PER_LB = LB_TO_KG

    fun toKg(value: Double, unit: WeightUnit): Double = when (unit) {
        WeightUnit.KG -> value
        WeightUnit.LB -> value * KG_PER_LB
    }

    fun parseWeightToKg(raw: String?): Double? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val match = Regex("""([+-]?\d+(?:\.\d+)?)\s*(lb|kg)""", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val unit = if (match.groupValues[2].equals("lb", ignoreCase = true)) WeightUnit.LB else WeightUnit.KG
        return round2(toKg(value, unit))
    }

    /**
     * Epley formülü: `weight * (1 + reps / 30)`. Tek tekrarda ağırlığın kendisi
     * 1RM kabul edilir. Geçersiz değerlerde `null`.
     */
    fun estimateOneRepMaxKg(weightKg: Double, reps: Int): Double? {
        if (weightKg <= 0.0 || reps <= 0 || weightKg.isNaN() || weightKg.isInfinite()) return null
        if (reps == 1) return round2(weightKg)
        return round2(weightKg * (1.0 + reps / 30.0))
    }

    fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}

enum class WeightUnit { KG, LB }

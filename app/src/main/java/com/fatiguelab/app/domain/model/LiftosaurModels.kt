package com.fatiguelab.app.domain.model

/** Liftosaur REST API'sinden gelen aktif/yüklü program bilgisi. */
data class LiftosaurProgram(
    val id: String,
    val name: String,
    val text: String,
    val isCurrent: Boolean,
)

/** Program listesi öğesi. */
data class LiftosaurProgramSummary(
    val id: String,
    val name: String,
    val isCurrent: Boolean,
)

/** Sayfalanmış antrenman geçmişi kaydı (Liftoscript Workouts metni). */
data class LiftosaurHistoryRecord(
    val id: String,
    val text: String,
)

/** Bir geçmiş sayfası. */
data class LiftosaurHistoryPage(
    val records: List<LiftosaurHistoryRecord>,
    val hasMore: Boolean,
    val nextCursor: String?,
)

/**
 * Liftosaur `/exercise-data` yanıtındaki egzersiz ayarları.
 *
 * [muscleMultipliers] kas adı → çarpan (1 hedef kas, <1 sinerjist) eşlemesidir;
 * [ExerciseMapper] için otomatik fallback verisi olarak kullanılır.
 */
data class LiftosaurExerciseData(
    val key: String,
    val exerciseName: String,
    val rm1Kg: Double?,
    val rm1Raw: String?,
    val rounding: Double?,
    val notes: String?,
    val muscleMultipliers: Map<String, Double>,
    val isUnilateral: Boolean?,
)

/** `/workout/next` yanıtındaki sıradaki antrenman başlığı. */
data class LiftosaurNextWorkout(
    val programId: String?,
    val programName: String?,
    val dayName: String?,
    val day: Int?,
    val week: Int?,
    val dayInWeek: Int?,
)

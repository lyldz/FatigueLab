package com.fatiguelab.app.domain.engine

/**
 * Motorların ortak antrenman veri modeli.
 *
 * Room (`WorkoutSessionEntity` / `CompletedSetEntity`) ve demo/uzak depolardan
 * gelen veriler `TrainingDataMapper` ile bu saf (Android'siz) modele çevrilir.
 * Ağırlıklar her zaman kilogramdır; süreler saniye, tarihler epoch milisaniyedir.
 */
data class TrainingSetInput(
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    /** Set RPE'si (1..10); yoksa veya aralık dışıysa motor güvenli varsayılan kullanır. */
    val rpe: Double? = null,
    val isWarmup: Boolean = false,
    val isAssisted: Boolean = false,
    val isCompleted: Boolean = true,
    val timestampEpochMillis: Long = 0L,
    val setOrder: Int = 0,
    /** Önceden çözülmüş ana kas grubu; `null` ise motor ad üzerinden tahmin eder. */
    val muscleGroup: String? = null,
    /** Önceden çözülmüş ikincil kas grupları (hacimde %50 ağırlıkla sayılır). */
    val secondaryMuscleGroups: List<String> = emptyList(),
    /** Liftosaur egzersiz türü (ör. `assisted`); yalnızca PR eleme kuralı için. */
    val exerciseType: String? = null,
    /** openGym katalog kimliği; kas haritası egzersiz listesi için (yoksa `null`). */
    val openGymId: String? = null,
)

data class TrainingSessionInput(
    val sessionId: Long,
    val dateEpochMillis: Long,
    val durationSeconds: Long? = null,
    val sets: List<TrainingSetInput> = emptyList(),
    /** Kullanıcının tüm oturum için verdiği CR-10 efor puanı (0..10); opsiyonel. */
    val sessionRpe: Double? = null,
)

package com.fatiguelab.app.domain.model

/** Egzersiz eşleştirmesinin hangi kaynaktan geldiğini belirtir. */
enum class MappingSource {
    MANUAL_OVERRIDE,
    STATIC_MAP,
    DIRECT_NAME,
    LIFTOSAUR_MUSCLE_OVERRIDE,
}

/** ExerciseMapper sonucu: güvenli eşleşmiş ya da eşleşmemiş (Unmapped). */
sealed interface ExerciseMappingResult {
    val liftosaurName: String

    data class Mapped(
        override val liftosaurName: String,
        val openGymId: String,
        val exercise: Exercise,
        val source: MappingSource,
    ) : ExerciseMappingResult

    data class Unmapped(
        override val liftosaurName: String,
        val reason: String,
    ) : ExerciseMappingResult

    val openGymIdOrNull: String?
        get() = (this as? Mapped)?.openGymId
}

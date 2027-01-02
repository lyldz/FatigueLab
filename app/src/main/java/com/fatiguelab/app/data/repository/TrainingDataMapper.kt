package com.fatiguelab.app.data.repository

import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.domain.engine.MuscleAssignment
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput

/**
 * Room oturum/set kayıtlarını motorların saf [TrainingSessionInput] modeline çevirir.
 *
 * Kas grubu çözülemediyse egzersiz adı üzerinden tahmin edilir. [muscleLookup]
 * üretimde openGym kataloğu (`openGymId` → `primaryMuscles`/`secondaryMuscles`)
 * ile beslenir; birim testlerinde saf fonksiyon enjekte edilebilir.
 */
class TrainingDataMapper(
    private val muscleLookup: (openGymId: String?, exerciseName: String) -> MuscleAssignment = { _, name ->
        MuscleGroups.classifyName(name)
    },
) {
    fun mapSession(
        session: WorkoutSessionEntity,
        sets: List<CompletedSetEntity>,
    ): TrainingSessionInput = TrainingSessionInput(
        sessionId = session.id,
        dateEpochMillis = session.dateEpochMillis,
        durationSeconds = null,
        sets = sets.map { set ->
            val assignment = muscleLookup(set.openGymId, set.exerciseName)
            TrainingSetInput(
                exerciseName = set.exerciseName,
                weightKg = set.weightKg,
                reps = set.reps,
                rpe = set.rpe,
                // Room'daki CompletedSetEntity yalnızca çalışma setlerini saklar:
                // RemoteWorkoutRepository senkronizasyonda `isWarmup` setleri atar
                // (`if (set.isWarmup) continue`), demo sağlayıcı ısınma seti üretmez
                // ve şemada warmup sütunu yoktur. Bu nedenle kalıcı setler çalışma
                // setidir; ileride Room'a warmup alanı eklenirse burada eşlenmeli.
                isWarmup = false,
                isAssisted = ASSISTED_REGEX.containsMatchIn(set.exerciseName),
                isCompleted = true,
                timestampEpochMillis = set.timestampEpochMillis.takeIf { it > 0L }
                    ?: session.dateEpochMillis,
                setOrder = set.setOrder,
                muscleGroup = assignment.primary,
                secondaryMuscleGroups = assignment.secondary,
                exerciseType = null,
                openGymId = set.openGymId,
            )
        },
        sessionRpe = null,
    )

    fun mapSessions(
        sessions: List<WorkoutSessionEntity>,
        setsBySession: Map<Long, List<CompletedSetEntity>>,
    ): List<TrainingSessionInput> = sessions.map { session ->
        mapSession(session, setsBySession[session.id].orEmpty())
    }

    companion object {
        private val ASSISTED_REGEX = Regex("""assisted""", RegexOption.IGNORE_CASE)
    }
}

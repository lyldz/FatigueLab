package com.fatiguelab.app.data.repository

import com.fatiguelab.app.data.local.ProgramStateEntity
import com.fatiguelab.app.domain.model.ProgramPosition
import com.fatiguelab.app.domain.model.WeightMath

/** Demo modunda üretilen tek bir set. */
data class DemoSet(
    val exerciseName: String,
    val openGymId: String?,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double?,
    val estimated1RmKg: Double?,
    val timestampEpochMillis: Long,
    val setOrder: Int,
)

/** Demo modunda üretilen tek bir antrenman oturumu. */
data class DemoSession(
    val remoteId: String?,
    val dateEpochMillis: Long,
    val phase: Int,
    val week: Int,
    val day: Int,
    val dayName: String,
    val label: String,
    val notes: String?,
    val totalTonnageKg: Double,
    val sets: List<DemoSet>,
)

data class DemoSnapshot(
    val programState: ProgramStateEntity,
    val programPosition: ProgramPosition,
    val sessions: List<DemoSession>,
) {
    val totalSets: Int get() = sessions.sumOf { it.sets.size }
}

/**
 * API anahtarı girilmeden tüm ekranların test edilebilmesi için gerçekçi,
 * deterministik bir **14 günlük** antrenman geçmişi üretir.
 *
 * Aktif konum: `"Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi"`.
 * Tüm egzersiz adları `exercise_map.json` üzerinden gerçek openGym
 * kimliklerine eşlenir (eşleşmeyen olursa `openGymId = null` kalır).
 */
class DemoWorkoutDataProvider(
    private val exerciseMapper: ExerciseMapper,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val openGymIdCache = HashMap<String, String?>()

    suspend fun buildSnapshot(): DemoSnapshot {
        val now = clock()
        val activeProgramName = ACTIVE_PROGRAM_NAME
        val activeDayName = ACTIVE_DAY_NAME
        val activePosition = ProgramPosition(
            programName = activeProgramName,
            phase = ACTIVE_PHASE,
            week = ACTIVE_WEEK,
            day = ACTIVE_DAY,
            dayName = activeDayName,
        )

        val sessions = SESSION_PLANS.map { plan ->
            val sessionStart = now - plan.offsetDays * DAY_MILLIS
            val label = ProgramPosition.formatLabel(
                phase = plan.phase,
                week = plan.week,
                day = plan.day,
                dayName = plan.dayName,
            )
            var setOrder = 0
            val sets = ArrayList<DemoSet>()
            for (exercise in plan.exercises) {
                val openGymId = resolveOpenGymId(exercise.name)
                val weightKg = roundToHalfKg(exercise.baseWeightKg * plan.weightScale)
                for (setIndex in 0 until exercise.sets) {
                    val rpe = (exercise.rpe + setIndex * 0.5).coerceAtMost(10.0)
                    val estimated1Rm = WeightMath.estimateOneRepMaxKg(weightKg, exercise.reps)
                    sets.add(
                        DemoSet(
                            exerciseName = exercise.name,
                            openGymId = openGymId,
                            weightKg = weightKg,
                            reps = exercise.reps,
                            rpe = rpe,
                            estimated1RmKg = estimated1Rm,
                            timestampEpochMillis = sessionStart + setOrder * SET_SPACING_MILLIS,
                            setOrder = setOrder,
                        ),
                    )
                    setOrder++
                }
            }
            val totalTonnage = WeightMath.round2(sets.sumOf { it.weightKg * it.reps })
            DemoSession(
                remoteId = "demo-p${plan.phase}-w${plan.week}-d${plan.day}-${plan.offsetDays}",
                dateEpochMillis = sessionStart,
                phase = plan.phase,
                week = plan.week,
                day = plan.day,
                dayName = plan.dayName,
                label = label,
                notes = plan.notes,
                totalTonnageKg = totalTonnage,
                sets = sets,
            )
        }

        val programState = ProgramStateEntity(
            id = ProgramStateEntity.SINGLETON_ID,
            activeProgramName = activeProgramName,
            phase = activePosition.phase,
            week = activePosition.week,
            day = activePosition.day,
            rawLabel = activePosition.rawLabel,
            lastSyncEpochMillis = now,
            isDemoData = true,
        )

        return DemoSnapshot(
            programState = programState,
            programPosition = activePosition,
            sessions = sessions,
        )
    }

    private suspend fun resolveOpenGymId(exerciseName: String): String? {
        if (openGymIdCache.containsKey(exerciseName)) return openGymIdCache[exerciseName]
        val mapped = exerciseMapper.map(exerciseName).openGymIdOrNull
        openGymIdCache[exerciseName] = mapped
        return mapped
    }

    private fun roundToHalfKg(weightKg: Double): Double {
        if (weightKg <= 0.0) return 0.0
        return kotlin.math.round(weightKg * 2.0) / 2.0
    }

    private data class ExercisePlan(
        val name: String,
        val sets: Int,
        val baseWeightKg: Double,
        val reps: Int,
        val rpe: Double,
    )

    private data class SessionPlan(
        val offsetDays: Int,
        val phase: Int,
        val week: Int,
        val day: Int,
        val dayName: String,
        val weightScale: Double,
        val notes: String?,
        val exercises: List<ExercisePlan>,
    )

    companion object {
        const val DAY_MILLIS = 24L * 60L * 60L * 1000L
        const val SET_SPACING_MILLIS = 3L * 60L * 1000L

        const val ACTIVE_PROGRAM_NAME = "Alt & Üst Vücut Hipertrofi"
        const val ACTIVE_DAY_NAME = "Alt & Üst Vücut Hipertrofi"
        const val ACTIVE_PHASE = 2
        const val ACTIVE_WEEK = 5
        const val ACTIVE_DAY = 4

        /** Demo geçmişinin kapsadığı gün sayısı. */
        const val HISTORY_DAYS = 14

        private val UPPER_STRENGTH = listOf(
            ExercisePlan("Bench Press", sets = 4, baseWeightKg = 75.0, reps = 5, rpe = 7.5),
            ExercisePlan("Overhead Press", sets = 3, baseWeightKg = 45.0, reps = 6, rpe = 8.0),
            ExercisePlan("Barbell Row", sets = 4, baseWeightKg = 65.0, reps = 6, rpe = 7.5),
            ExercisePlan("Lat Pulldown", sets = 3, baseWeightKg = 55.0, reps = 8, rpe = 8.0),
            ExercisePlan("Triceps Pushdown", sets = 3, baseWeightKg = 25.0, reps = 10, rpe = 7.5),
            ExercisePlan("Bicep Curl", sets = 3, baseWeightKg = 15.0, reps = 10, rpe = 8.0),
            ExercisePlan("Lateral Raise", sets = 3, baseWeightKg = 10.0, reps = 12, rpe = 7.5),
            ExercisePlan("Shrug", sets = 3, baseWeightKg = 60.0, reps = 12, rpe = 8.0),
        )

        private val LOWER_STRENGTH = listOf(
            ExercisePlan("Squat", sets = 4, baseWeightKg = 100.0, reps = 5, rpe = 8.0),
            ExercisePlan("Romanian Deadlift", sets = 3, baseWeightKg = 80.0, reps = 6, rpe = 7.5),
            ExercisePlan("Leg Press", sets = 3, baseWeightKg = 140.0, reps = 8, rpe = 8.0),
            ExercisePlan("Leg Curl", sets = 3, baseWeightKg = 40.0, reps = 10, rpe = 7.5),
            ExercisePlan("Hip Thrust", sets = 3, baseWeightKg = 90.0, reps = 8, rpe = 7.5),
            ExercisePlan("Calf Raise", sets = 4, baseWeightKg = 60.0, reps = 12, rpe = 8.0),
            ExercisePlan("Hanging Knee Raise", sets = 3, baseWeightKg = 0.0, reps = 12, rpe = 7.5),
        )

        private val UPPER_HYPERTROPHY = listOf(
            ExercisePlan("Incline Bench Press", sets = 3, baseWeightKg = 65.0, reps = 8, rpe = 8.0),
            ExercisePlan("Lat Pulldown", sets = 4, baseWeightKg = 52.5, reps = 10, rpe = 8.0),
            ExercisePlan("Barbell Row", sets = 3, baseWeightKg = 60.0, reps = 10, rpe = 7.5),
            ExercisePlan("Lateral Raise", sets = 4, baseWeightKg = 9.0, reps = 12, rpe = 8.0),
            ExercisePlan("Face Pull", sets = 3, baseWeightKg = 20.0, reps = 15, rpe = 7.0),
            ExercisePlan("Triceps Pushdown", sets = 4, baseWeightKg = 22.5, reps = 12, rpe = 8.0),
            ExercisePlan("Hammer Curl", sets = 3, baseWeightKg = 12.5, reps = 12, rpe = 8.0),
            ExercisePlan("Bicep Curl", sets = 3, baseWeightKg = 14.0, reps = 10, rpe = 7.5),
        )

        private val LOWER_UPPER_HYPERTROPHY = listOf(
            ExercisePlan("Squat", sets = 3, baseWeightKg = 92.5, reps = 8, rpe = 7.5),
            ExercisePlan("Romanian Deadlift", sets = 3, baseWeightKg = 72.5, reps = 10, rpe = 7.5),
            ExercisePlan("Hip Thrust", sets = 3, baseWeightKg = 85.0, reps = 10, rpe = 8.0),
            ExercisePlan("Leg Extension", sets = 3, baseWeightKg = 55.0, reps = 12, rpe = 8.0),
            ExercisePlan("Leg Curl", sets = 3, baseWeightKg = 37.5, reps = 12, rpe = 8.0),
            ExercisePlan("Calf Raise", sets = 4, baseWeightKg = 55.0, reps = 15, rpe = 8.0),
            ExercisePlan("Hanging Knee Raise", sets = 3, baseWeightKg = 0.0, reps = 15, rpe = 7.5),
            ExercisePlan("Cable Crunch", sets = 3, baseWeightKg = 25.0, reps = 15, rpe = 7.5),
            ExercisePlan("Shrug", sets = 3, baseWeightKg = 55.0, reps = 12, rpe = 7.5),
        )

        private val SESSION_PLANS = listOf(
            SessionPlan(
                offsetDays = 13,
                phase = 1,
                week = 4,
                day = 1,
                dayName = "Üst Vücut Kuvvet",
                weightScale = 0.92,
                notes = "Faz 1 son hafta — üst vücut kuvvet odaklı.",
                exercises = UPPER_STRENGTH,
            ),
            SessionPlan(
                offsetDays = 12,
                phase = 1,
                week = 4,
                day = 2,
                dayName = "Alt Vücut Kuvvet",
                weightScale = 0.92,
                notes = "Faz 1 son hafta — alt vücut kuvvet odaklı.",
                exercises = LOWER_STRENGTH,
            ),
            SessionPlan(
                offsetDays = 10,
                phase = 1,
                week = 4,
                day = 3,
                dayName = "Üst Vücut Hipertrofi",
                weightScale = 0.95,
                notes = null,
                exercises = UPPER_HYPERTROPHY,
            ),
            SessionPlan(
                offsetDays = 9,
                phase = 1,
                week = 4,
                day = 4,
                dayName = "Alt & Üst Vücut Hipertrofi",
                weightScale = 0.95,
                notes = "Faz 1 kapanış antrenmanı.",
                exercises = LOWER_UPPER_HYPERTROPHY,
            ),
            SessionPlan(
                offsetDays = 6,
                phase = 2,
                week = 5,
                day = 1,
                dayName = "Üst Vücut Kuvvet",
                weightScale = 1.0,
                notes = "Faz 2 başlangıcı — yük artışı.",
                exercises = UPPER_STRENGTH,
            ),
            SessionPlan(
                offsetDays = 5,
                phase = 2,
                week = 5,
                day = 2,
                dayName = "Alt Vücut Kuvvet",
                weightScale = 1.0,
                notes = null,
                exercises = LOWER_STRENGTH,
            ),
            SessionPlan(
                offsetDays = 3,
                phase = 2,
                week = 5,
                day = 3,
                dayName = "Üst Vücut Hipertrofi",
                weightScale = 1.02,
                notes = "RPE kontrollü hacim bloğu.",
                exercises = UPPER_HYPERTROPHY,
            ),
            SessionPlan(
                offsetDays = 2,
                phase = 2,
                week = 5,
                day = 4,
                dayName = "Alt & Üst Vücut Hipertrofi",
                weightScale = 1.02,
                notes = "Aktif gün: alt & üst vücut hipertrofi.",
                exercises = LOWER_UPPER_HYPERTROPHY,
            ),
        )
    }
}

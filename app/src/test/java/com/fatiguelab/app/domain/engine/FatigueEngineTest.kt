package com.fatiguelab.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln

class FatigueEngineTest {

    private val engine = FatigueEngine()
    private val hour = FatigueEngine.HOUR_MILLIS

    private fun set(
        name: String = "Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        muscleGroup: String? = MuscleGroups.CHEST,
        secondary: List<String> = emptyList(),
        isWarmup: Boolean = false,
        isCompleted: Boolean = true,
        timestamp: Long = NOW,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup,
        isCompleted = isCompleted,
        timestampEpochMillis = timestamp,
        muscleGroup = muscleGroup,
        secondaryMuscleGroups = secondary,
    )

    private fun session(id: Long = 1L, date: Long = NOW, sets: List<TrainingSetInput>) =
        TrainingSessionInput(sessionId = id, dateEpochMillis = date, sets = sets)

    private fun expectedFatigue(stimulus: Double): Float = (1.0 - exp(-stimulus)).toFloat()

    @Test
    fun emptySessions_allGroupsZeroRecoveredAndOrdered() {
        val snapshot = engine.computeSnapshot(emptyList(), NOW)
        assertEquals(NOW, snapshot.computedAtEpochMillis)
        assertEquals(1f, snapshot.recoverySpeedMultiplier, 1e-6f)
        assertEquals(MuscleGroups.ALL, snapshot.muscles.keys.toList())
        for (muscle in snapshot.muscles.values) {
            assertEquals(0f, muscle.fatigue, 0f)
            assertEquals(0f, muscle.fatiguePercent, 0f)
            assertEquals(0.0, muscle.activeStimulus, 0.0)
            assertNull(muscle.lastTrainedEpochMillis)
            assertNull(muscle.hoursSinceLastSet)
            assertEquals(0.0, muscle.estimatedRecoveryHours, 0.0)
            assertTrue(muscle.recovered)
        }
        assertNotNull(snapshot.hottestMuscle)
        assertEquals(0f, snapshot.hottestMuscle!!.fatigue, 0f)
        assertTrue(snapshot.fatigueByMuscle.values.all { it == 0f })
    }

    @Test
    fun singleSet_usesVolumeAndRpeAndSecondaryHalfFactor() {
        val input = session(
            sets = listOf(
                set(
                    weightKg = 100.0,
                    reps = 5,
                    rpe = 8.0,
                    muscleGroup = MuscleGroups.CHEST,
                    secondary = listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS),
                ),
            ),
        )
        val snapshot = engine.computeSnapshot(listOf(input), NOW)
        // 0.35 * (0.5 + 100*5/500) * 0.8 = 0.42
        val chest = snapshot.forMuscle(MuscleGroups.CHEST)!!
        assertEquals(0.42, chest.activeStimulus, 1e-9)
        assertEquals(expectedFatigue(0.42), chest.fatigue, 1e-6f)
        assertEquals(chest.fatigue * 100f, chest.fatiguePercent, 1e-3f)
        assertEquals(34.295f, chest.fatiguePercent, 0.01f)
        assertFalse(chest.recovered)
        assertEquals(NOW, chest.lastTrainedEpochMillis)
        assertEquals(0.0, chest.hoursSinceLastSet!!, 1e-9)
        assertTrue(chest.fatigue in 0f..1f)
        assertTrue(chest.fatiguePercent in 0f..100f)

        for (secondaryGroup in listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS)) {
            val secondary = snapshot.forMuscle(secondaryGroup)!!
            assertEquals(0.21, secondary.activeStimulus, 1e-9)
            assertEquals(expectedFatigue(0.21), secondary.fatigue, 1e-6f)
            // %18.9 yorgunluk, %20 toparlanma eşiğinin altında -> toparlanmış sayılır.
            assertTrue(secondary.recovered)
        }
        assertEquals(0f, snapshot.forMuscle(MuscleGroups.LEGS)!!.fatigue, 0f)
        assertEquals(MuscleGroups.CHEST, snapshot.hottestMuscle!!.muscleGroup)

        val expectedRecovery = (48.0 / ln(2.0)) * ln(0.42 / -ln(1.0 - 0.2))
        assertEquals(expectedRecovery, chest.estimatedRecoveryHours, 0.01)
    }

    @Test
    fun exponentialRecovery_halvesActiveStimulusEvery48Hours() {
        val stimulus = 0.42
        val at0 = engine.computeSnapshot(listOf(session(sets = listOf(set(timestamp = NOW)))), NOW)
            .forMuscle(MuscleGroups.CHEST)!!
        val at24 = engine.computeSnapshot(
            listOf(session(sets = listOf(set(timestamp = NOW - 24 * hour)))),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!
        val at48 = engine.computeSnapshot(
            listOf(session(sets = listOf(set(timestamp = NOW - 48 * hour)))),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!
        val at96 = engine.computeSnapshot(
            listOf(session(sets = listOf(set(timestamp = NOW - 96 * hour)))),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!

        assertEquals(stimulus, at0.activeStimulus, 1e-9)
        assertEquals(stimulus * 0.7071067811865476, at24.activeStimulus, 1e-9)
        assertEquals(stimulus * 0.5, at48.activeStimulus, 1e-9)
        assertEquals(stimulus * 0.25, at96.activeStimulus, 1e-9)

        assertEquals(expectedFatigue(stimulus), at0.fatigue, 1e-6f)
        assertEquals(expectedFatigue(0.296984848), at24.fatigue, 1e-5f)
        assertEquals(expectedFatigue(0.21), at48.fatigue, 1e-6f)
        assertEquals(expectedFatigue(0.105), at96.fatigue, 1e-6f)
        assertTrue(at0.fatigue > at24.fatigue)
        assertTrue(at24.fatigue > at48.fatigue)
        assertTrue(at48.fatigue > at96.fatigue)
        // 48 saat sonra yorgunluk %20 eşiğinin altında -> toparlanmış.
        assertEquals(24.0, at24.hoursSinceLastSet!!, 1e-9)
        assertFalse(at24.recovered)
        assertTrue(at48.recovered)
        assertEquals(0.0, at48.estimatedRecoveryHours, 0.0)
        assertTrue(at24.estimatedRecoveryHours > 0.0)
    }

    @Test
    fun recoverySpeedMultiplier_scalesDecayRateAndRecoveryTime() {
        val sets = listOf(session(sets = listOf(set(timestamp = NOW - 24 * hour))))
        val slow = engine.computeSnapshot(sets, NOW, recoverySpeedMultiplier = 0.8f)
            .forMuscle(MuscleGroups.CHEST)!!
        val normal = engine.computeSnapshot(sets, NOW, recoverySpeedMultiplier = 1.0f)
            .forMuscle(MuscleGroups.CHEST)!!
        val fast = engine.computeSnapshot(sets, NOW, recoverySpeedMultiplier = 1.2f)
            .forMuscle(MuscleGroups.CHEST)!!

        // 1.2 = %20 daha hızlı toparlanma; 0.8 = %20 daha yavaş.
        val slowStimulus = 0.42 * Math.pow(2.0, -24.0 * 0.8 / 48.0)
        val normalStimulus = 0.42 * Math.pow(2.0, -24.0 / 48.0)
        val fastStimulus = 0.42 * Math.pow(2.0, -24.0 * 1.2 / 48.0)
        assertEquals(slowStimulus, slow.activeStimulus, 1e-6)
        assertEquals(normalStimulus, normal.activeStimulus, 1e-6)
        assertEquals(fastStimulus, fast.activeStimulus, 1e-6)
        assertTrue(slow.fatigue > normal.fatigue)
        assertTrue(normal.fatigue > fast.fatigue)
        assertTrue(slow.estimatedRecoveryHours > normal.estimatedRecoveryHours)
        assertTrue(normal.estimatedRecoveryHours > fast.estimatedRecoveryHours)
        assertEquals(1.2f, engine.computeSnapshot(sets, NOW, 1.2f).recoverySpeedMultiplier, 0f)

        // Geçersiz çarpan 1.0 gibi davranır.
        for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val fallback = engine.computeSnapshot(sets, NOW, invalid)
            assertEquals(normal.fatigue, fallback.forMuscle(MuscleGroups.CHEST)!!.fatigue, 1e-6f)
            assertEquals(1f, fallback.recoverySpeedMultiplier, 0f)
        }
    }

    @Test
    fun missingOrInvalidRpe_defaultsToSevenPointFive() {
        fun chestStimulus(rpe: Double?): Double =
            engine.computeSnapshot(
                listOf(session(sets = listOf(set(rpe = rpe)))),
                NOW,
            ).forMuscle(MuscleGroups.CHEST)!!.activeStimulus

        val expectedDefault = 0.35 * 1.5 * 0.75
        assertEquals(expectedDefault, chestStimulus(null), 1e-9)
        assertEquals(expectedDefault, chestStimulus(0.0), 1e-9)
        assertEquals(expectedDefault, chestStimulus(11.0), 1e-9)
        assertEquals(expectedDefault, chestStimulus(-5.0), 1e-9)
        assertEquals(expectedDefault, chestStimulus(Double.NaN), 1e-9)
        assertEquals(0.0525, chestStimulus(1.0), 1e-9)
        assertEquals(0.2625, chestStimulus(5.0), 1e-9)
        assertEquals(0.42, chestStimulus(8.0), 1e-9)
        assertEquals(0.525, chestStimulus(10.0), 1e-9)
    }

    @Test
    fun bodyweightSets_useRepsReferenceWhenWeightMissingOrInvalid() {
        val bodyweight = engine.computeSnapshot(
            listOf(
                session(
                    sets = listOf(
                        set(
                            name = "Pull-Up",
                            weightKg = 0.0,
                            reps = 12,
                            rpe = 8.0,
                            muscleGroup = MuscleGroups.BACK,
                        ),
                    ),
                ),
            ),
            NOW,
        ).forMuscle(MuscleGroups.BACK)!!
        // 0.35 * (0.5 + 12/20) * 0.8 = 0.308
        assertEquals(0.308, bodyweight.activeStimulus, 1e-9)
        assertEquals(expectedFatigue(0.308), bodyweight.fatigue, 1e-6f)

        val nanWeight = engine.computeSnapshot(
            listOf(session(sets = listOf(set(name = "Pull-Up", weightKg = Double.NaN, reps = 12, rpe = 8.0, muscleGroup = MuscleGroups.BACK)))),
            NOW,
        ).forMuscle(MuscleGroups.BACK)!!
        assertEquals(0.308, nanWeight.activeStimulus, 1e-9)

        val negativeWeight = engine.computeSnapshot(
            listOf(session(sets = listOf(set(name = "Pull-Up", weightKg = -10.0, reps = 12, rpe = 8.0, muscleGroup = MuscleGroups.BACK)))),
            NOW,
        ).forMuscle(MuscleGroups.BACK)!!
        assertEquals(0.308, negativeWeight.activeStimulus, 1e-9)
    }

    @Test
    fun warmupAndIncompleteAndZeroRepSets_areIgnored() {
        val sets = listOf(
            set(),
            set(weightKg = 300.0, reps = 5, rpe = 10.0, isWarmup = true),
            set(weightKg = 250.0, reps = 5, rpe = 10.0, isCompleted = false),
            set(weightKg = 100.0, reps = 0, rpe = 10.0),
        )
        val chest = engine.computeSnapshot(listOf(session(sets = sets)), NOW)
            .forMuscle(MuscleGroups.CHEST)!!
        assertEquals(0.42, chest.activeStimulus, 1e-9)
    }

    @Test
    fun multipleSets_accumulateAndSaturateWithinZeroToOne() {
        val twoSets = engine.computeSnapshot(
            listOf(session(sets = List(2) { set() })),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!
        assertEquals(0.84, twoSets.activeStimulus, 1e-9)
        assertEquals(expectedFatigue(0.84), twoSets.fatigue, 1e-6f)
        assertTrue(twoSets.fatigue > 0.5f)
        assertTrue(twoSets.fatigue < 1f)

        val many = engine.computeSnapshot(
            listOf(session(sets = List(100) { set() })),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!
        assertEquals(42.0, many.activeStimulus, 1e-6)
        assertTrue(many.fatigue <= 1f)
        assertTrue(many.fatigue > 0.999f)
        assertEquals(100f, many.fatiguePercent, 0.01f)
    }

    @Test
    fun muscleGroupFallbackAndSecondaryDeduplicationWork() {
        // Kas grubu verilmemişse ad tahmini (Bench Press -> Chest).
        val guessed = engine.computeSnapshot(
            listOf(
                session(
                    sets = listOf(
                        set(name = "Bench Press", muscleGroup = null, secondary = emptyList()),
                    ),
                ),
            ),
            NOW,
        )
        assertEquals(0.42, guessed.forMuscle(MuscleGroups.CHEST)!!.activeStimulus, 1e-9)

        // Küçük harfli grup adları normalize edilir, tekrarlanan ikincil gruplar bir kez sayılır.
        val normalized = engine.computeSnapshot(
            listOf(
                session(
                    sets = listOf(
                        set(
                            muscleGroup = "chest",
                            secondary = listOf("arms", "ARMS", "chest"),
                        ),
                    ),
                ),
            ),
            NOW,
        )
        assertEquals(0.42, normalized.forMuscle(MuscleGroups.CHEST)!!.activeStimulus, 1e-9)
        assertEquals(0.21, normalized.forMuscle(MuscleGroups.ARMS)!!.activeStimulus, 1e-9)

        val squat = engine.computeSnapshot(
            listOf(session(sets = listOf(set(name = "Back Squat", muscleGroup = null, secondary = emptyList())))),
            NOW,
        )
        assertEquals(0.42, squat.forMuscle(MuscleGroups.LEGS)!!.activeStimulus, 1e-9)
    }

    @Test
    fun perMuscleHalfLifeOverrideAndSetTimestampFallback() {
        val custom = FatigueEngine(
            FatigueConfig(
                halfLifeHoursByMuscle = mapOf(MuscleGroups.CHEST to 24.0),
            ),
        )
        val snapshot = custom.computeSnapshot(
            listOf(
                session(
                    id = 1,
                    date = NOW - 24 * hour,
                    sets = listOf(
                        set(
                            muscleGroup = MuscleGroups.CHEST,
                            timestamp = 0L, // oturum tarihine düşer
                        ),
                        set(
                            muscleGroup = MuscleGroups.LEGS,
                            timestamp = 0L,
                        ),
                    ),
                ),
            ),
            NOW,
        )
        assertEquals(0.42 * 0.5, snapshot.forMuscle(MuscleGroups.CHEST)!!.activeStimulus, 1e-9)
        assertEquals(
            0.42 * Math.pow(2.0, -24.0 / 48.0),
            snapshot.forMuscle(MuscleGroups.LEGS)!!.activeStimulus,
            1e-9,
        )
        assertEquals(24.0, custom.halfLifeFor(MuscleGroups.CHEST), 1e-9)
        assertEquals(48.0, custom.halfLifeFor(MuscleGroups.LEGS), 1e-9)
        assertEquals(48.0, custom.halfLifeFor("OtherGroup"), 1e-9)
    }

    @Test
    fun recoveryHoursForStimulus_solvesThresholdAndHandlesEdges() {
        val active = 0.42
        val expected = (48.0 / ln(2.0)) * ln(active / -ln(1.0 - 0.2))
        assertEquals(expected, engine.recoveryHoursForStimulus(MuscleGroups.CHEST, active), 1e-4)
        assertEquals(0.0, engine.recoveryHoursForStimulus(MuscleGroups.CHEST, 0.0), 0.0)
        assertEquals(0.0, engine.recoveryHoursForStimulus(MuscleGroups.CHEST, -1.0), 0.0)
        assertEquals(0.0, engine.recoveryHoursForStimulus(MuscleGroups.CHEST, Double.NaN), 0.0)
        // Hedef uyarı (-ln(0.8)=0.2231) altındaki uyarı zaten toparlanmıştır.
        assertEquals(0.0, engine.recoveryHoursForStimulus(MuscleGroups.CHEST, 0.2), 0.0)
        // 2x toparlanma hızı süreyi yarıya indirir.
        val fast = engine.recoveryHoursForStimulus(
            muscleGroup = MuscleGroups.CHEST,
            activeStimulus = active,
            recoverySpeedMultiplier = 2.0,
        )
        assertEquals(expected / 2.0, fast, 1e-4)
        // Geçersiz çarpan 1.0 gibi davranır.
        assertEquals(
            expected,
            engine.recoveryHoursForStimulus(MuscleGroups.CHEST, active, recoverySpeedMultiplier = Double.NaN),
            1e-4,
        )
    }

    @Test
    fun laterSetsFromDifferentSessions_accumulateWithIndividualDecay() {
        val sessions = listOf(
            session(id = 1, date = NOW - 48 * hour, sets = listOf(set(timestamp = NOW - 48 * hour))),
            session(id = 2, date = NOW, sets = listOf(set(timestamp = NOW))),
        )
        val chest = engine.computeSnapshot(sessions, NOW).forMuscle(MuscleGroups.CHEST)!!
        // Eski set 0.42*0.5=0.21, yeni set 0.42 -> toplam 0.63.
        assertEquals(0.63, chest.activeStimulus, 1e-9)
        assertEquals(expectedFatigue(0.63), chest.fatigue, 1e-6f)
        assertEquals(NOW, chest.lastTrainedEpochMillis)
        assertEquals(0.0, chest.hoursSinceLastSet!!, 1e-9)
    }

    @Test
    fun futureDatedSets_areIgnoredAndDoNotProduceNegativeHours() {
        val futureOnly = engine.computeSnapshot(
            listOf(
                session(
                    id = 1,
                    date = NOW + 24 * hour,
                    sets = listOf(set(timestamp = NOW + 24 * hour)),
                ),
            ),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!
        assertEquals(0.0, futureOnly.activeStimulus, 0.0)
        assertEquals(0f, futureOnly.fatigue, 0f)
        assertNull(futureOnly.lastTrainedEpochMillis)
        assertNull(futureOnly.hoursSinceLastSet)
        assertTrue(futureOnly.recovered)

        val mixed = engine.computeSnapshot(
            listOf(
                session(id = 2, date = NOW, sets = listOf(set(timestamp = NOW))),
                session(
                    id = 3,
                    date = NOW + hour,
                    sets = listOf(set(timestamp = NOW + hour)),
                ),
            ),
            NOW,
        ).forMuscle(MuscleGroups.CHEST)!!
        assertEquals(0.42, mixed.activeStimulus, 1e-9)
        assertEquals(NOW, mixed.lastTrainedEpochMillis)
        val hoursSince = mixed.hoursSinceLastSet
        assertNotNull(hoursSince)
        assertEquals(0.0, hoursSince ?: -1.0, 1e-9)
        assertTrue((hoursSince ?: -1.0) >= 0.0)
    }

    companion object {
        private const val NOW = 1_800_000_000_000L
    }
}

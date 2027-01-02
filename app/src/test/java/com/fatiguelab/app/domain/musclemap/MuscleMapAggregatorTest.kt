package com.fatiguelab.app.domain.musclemap

import com.fatiguelab.app.domain.engine.FatigueEngine
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.engine.VolumeStatus
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.data.local.OpenGymCatalogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleMapAggregatorTest {

    private val now = 1_800_000_000_000L
    private val hour = 60L * 60L * 1000L
    private val day = 24L * hour

    private fun set(
        name: String = "Barbell Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        muscleGroup: String? = MuscleGroups.CHEST,
        secondary: List<String> = emptyList(),
        openGymId: String? = null,
        timestamp: Long = now - hour,
        isWarmup: Boolean = false,
        isCompleted: Boolean = true,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        muscleGroup = muscleGroup,
        secondaryMuscleGroups = secondary,
        openGymId = openGymId,
        timestampEpochMillis = timestamp,
        isWarmup = isWarmup,
        isCompleted = isCompleted,
    )

    private fun session(id: Long = 1L, date: Long = now - hour, sets: List<TrainingSetInput>) =
        TrainingSessionInput(sessionId = id, dateEpochMillis = date, sets = sets)

    private fun exercise(
        id: String,
        nameEn: String,
        nameTr: String = nameEn,
        primary: List<String>,
        secondary: List<String> = emptyList(),
        variantOf: String? = null,
    ) = Exercise(
        id = id,
        nameEn = nameEn,
        nameTr = nameTr,
        bodyPart = "test",
        equipment = "barbell",
        category = "strength",
        primaryMuscles = primary,
        secondaryMuscles = secondary,
        instructionsTr = listOf("Adım"),
        variantOf = variantOf,
    )

    @Test
    fun emptySessions_returnsSanitizedZeroStatsAndCatalogExercises() {
        val catalog = OpenGymCatalogParser.parseDomainExercises(MuscleMapTestFixtures.catalogJson())
        val aggregator = MuscleMapAggregator()
        val data = aggregator.build(emptyList(), catalog, now)

        assertFalse(data.hasTrainingData)
        assertEquals(0, data.sessionCount)
        assertEquals(0, data.workingSetCount)
        assertEquals(10, data.mev)
        assertEquals(20, data.mrv)
        assertEquals(MuscleRegion.entries.toSet(), data.regions.keys)
        for (region in MuscleRegion.entries) {
            val detail = data.detailFor(region)
            assertEquals(region.muscleGroup, detail.muscleGroup)
            assertEquals(0f, detail.fatigue, 0f)
            assertEquals(0f, detail.fatiguePercent, 0f)
            assertEquals(100f, detail.recoveryPercent, 0f)
            assertTrue(detail.recovered)
            assertEquals(0.0, detail.estimatedRecoveryHours, 0.0)
            assertNull(detail.lastTrainedEpochMillis)
            assertEquals(0.0, detail.weeklySets, 0.0)
            assertEquals(0.0, detail.totalSets, 0.0)
            assertEquals(VolumeStatus.BELOW_MEV, detail.volumeStatus)
            assertEquals(0f, detail.volumeDensity, 0f)
            assertTrue("${region.name} için openGym egzersizi bulunmalı", detail.exercises.isNotEmpty())
            assertTrue(detail.exercises.all { it.nameTr.isNotBlank() && it.nameEn.isNotBlank() })
            assertEquals(MuscleExerciseSource.OPEN_GYM_CATALOG, detail.exercises.first().source)
        }
        assertTrue(data.hottestRegion != null)
        assertEquals(0f, data.hottestRegion!!.fatiguePercent, 0f)
    }

    @Test
    fun fatigueAndLastTrained_areAggregatedFromMuscleGroupMapping() {
        val timestamp = now - 2 * hour
        val sessions = listOf(
            session(
                id = 1L,
                date = timestamp,
                sets = listOf(
                    set(
                        timestamp = timestamp,
                        muscleGroup = MuscleGroups.CHEST,
                        secondary = listOf(MuscleGroups.SHOULDERS, MuscleGroups.ARMS),
                    ),
                ),
            ),
        )
        val expectedSnapshot = FatigueEngine().computeSnapshot(sessions, now)
        val data = MuscleMapAggregator().build(sessions, emptyList(), now)

        val chest = data.detailFor(MuscleRegion.CHEST)
        val expectedChest = expectedSnapshot.forMuscle(MuscleGroups.CHEST)!!
        assertEquals(expectedChest.fatigue, chest.fatigue, 1e-6f)
        assertEquals(expectedChest.fatiguePercent, chest.fatiguePercent, 1e-4f)
        assertEquals(100f - chest.fatiguePercent, chest.recoveryPercent, 1e-4f)
        assertEquals(timestamp, chest.lastTrainedEpochMillis)
        assertTrue(chest.fatigue > 0f)
        assertFalse(chest.recovered)

        // Aynı MuscleGroup'a bağlı anatomik bölgeler aynı grup istatistiğini paylaşır.
        for (region in MuscleRegion.forMuscleGroup(MuscleGroups.SHOULDERS)) {
            assertEquals(chest.muscleGroup, MuscleGroups.CHEST)
            val detail = data.detailFor(region)
            assertEquals(MuscleGroups.SHOULDERS, detail.muscleGroup)
            assertTrue(detail.fatigue > 0f)
            assertTrue(detail.fatigue < chest.fatigue)
            assertEquals(expectedSnapshot.forMuscle(MuscleGroups.SHOULDERS)!!.fatiguePercent, detail.fatiguePercent, 1e-4f)
        }
        // İkincil kas grubu olan ARMS'a bağlı tüm bölgeler de veri alır.
        for (region in MuscleRegion.forMuscleGroup(MuscleGroups.ARMS)) {
            assertTrue(data.detailFor(region).fatigue > 0f)
        }
        assertTrue(data.hasTrainingData)
        assertEquals(1, data.sessionCount)
        assertEquals(1, data.workingSetCount)
    }

    @Test
    fun weeklyEffectiveSets_andMevMrvStatus_areComputedOverSevenDays() {
        val tenChestSets = (1..10).map { index ->
            set(name = "Bench $index", muscleGroup = MuscleGroups.CHEST, timestamp = now - index * hour)
        }
        val twentyFiveLegSets = (1..25).map { index ->
            set(name = "Squat $index", muscleGroup = MuscleGroups.LEGS, timestamp = now - index * hour)
        }
        val twoArmSets = (1..2).map { index ->
            set(name = "Curl $index", muscleGroup = MuscleGroups.ARMS, timestamp = now - index * hour)
        }
        val oldSet = set(name = "Old Bench", muscleGroup = MuscleGroups.CHEST, timestamp = now - 8 * day)
        val sessions = listOf(
            session(1L, now - hour, tenChestSets),
            session(2L, now - hour, twentyFiveLegSets),
            session(3L, now - hour, twoArmSets),
            session(4L, now - 8 * day, listOf(oldSet)),
        )
        val data = MuscleMapAggregator().build(sessions, emptyList(), now, mev = 10, mrv = 20)

        val chest = data.detailFor(MuscleRegion.CHEST)
        assertEquals(10.0, chest.weeklySets, 1e-6)
        assertEquals(10.0, chest.totalSets, 1e-6)
        assertEquals(10, chest.mev)
        assertEquals(20, chest.mrv)
        assertEquals(VolumeStatus.OPTIMAL, chest.volumeStatus)
        assertEquals(0.5f, chest.volumeDensity, 1e-6f)

        val quads = data.detailFor(MuscleRegion.QUADS)
        assertEquals(25.0, quads.weeklySets, 1e-6)
        assertEquals(VolumeStatus.ABOVE_MRV, quads.volumeStatus)
        assertEquals(1f, quads.volumeDensity, 0f)

        val biceps = data.detailFor(MuscleRegion.BICEPS)
        assertEquals(2.0, biceps.weeklySets, 1e-6)
        assertEquals(VolumeStatus.BELOW_MEV, biceps.volumeStatus)
        assertEquals(0.1f, biceps.volumeDensity, 1e-5f)

        // 8 gün önceki set haftalık pencerenin dışında kalır.
        assertEquals(0.0, data.detailFor(MuscleRegion.OBLIQUES).weeklySets, 0.0)
        assertTrue(data.hasTrainingData)
        assertEquals(38, data.workingSetCount)
    }

    @Test
    fun oldOnlyTrainingData_isTrueButWeeklyVolumeIsZero() {
        val oldSessions = listOf(
            session(1L, now - 10 * day, listOf(set(muscleGroup = MuscleGroups.LEGS, timestamp = now - 10 * day))),
        )
        val data = MuscleMapAggregator().build(oldSessions, emptyList(), now)
        assertTrue(data.hasTrainingData)
        val quads = data.detailFor(MuscleRegion.QUADS)
        assertEquals(0.0, quads.weeklySets, 0.0)
        assertEquals(VolumeStatus.BELOW_MEV, quads.volumeStatus)
        assertEquals(now - 10 * day, quads.lastTrainedEpochMillis)
    }

    @Test
    fun futureSets_areIgnoredForWorkingSetCountAndFatigue() {
        val future = now + 2 * day
        val sessions = listOf(
            session(1L, future, listOf(set(muscleGroup = MuscleGroups.CHEST, timestamp = future))),
        )
        val data = MuscleMapAggregator().build(sessions, emptyList(), now)
        assertFalse(data.hasTrainingData)
        assertEquals(0, data.workingSetCount)
        assertEquals(0, data.sessionCount)
        assertEquals(0f, data.detailFor(MuscleRegion.CHEST).fatigue, 0f)
    }

    @Test
    fun recentExercises_comeFirstWithTurkishAndEnglishNames() {
        val catalog = listOf(
            exercise(
                id = "e1",
                nameEn = "Barbell Bench Press",
                nameTr = "Barbel Göğüs Presi",
                primary = listOf("chest"),
                secondary = listOf("triceps", "shoulders"),
            ),
            exercise(
                id = "e2",
                nameEn = "Dumbbell Fly",
                nameTr = "Dambıl Açma",
                primary = listOf("chest"),
            ),
            exercise(
                id = "e3",
                nameEn = "Triceps Pushdown",
                nameTr = "Triceps İtiş",
                primary = listOf("triceps"),
            ),
            exercise(
                id = "e4",
                nameEn = "Cable Crossover",
                nameTr = "Kablo Çapraz",
                primary = listOf("chest"),
            ),
        )
        val timestamp = now - 3 * hour
        val sessions = listOf(
            session(
                id = 1L,
                date = timestamp,
                sets = listOf(
                    set(
                        name = "Barbell Bench Press",
                        openGymId = "e1",
                        muscleGroup = MuscleGroups.CHEST,
                        secondary = listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS),
                        timestamp = timestamp,
                    ),
                    set(
                        name = "Triceps Pushdown",
                        openGymId = "e3",
                        muscleGroup = MuscleGroups.ARMS,
                        timestamp = timestamp,
                    ),
                    set(
                        name = "Bilinmeyen Göğüs Hareketi",
                        openGymId = null,
                        muscleGroup = MuscleGroups.CHEST,
                        timestamp = timestamp,
                    ),
                ),
            ),
        )
        val data = MuscleMapAggregator().build(sessions, catalog, now)
        val chestExercises = data.detailFor(MuscleRegion.CHEST).exercises
        assertEquals(4, chestExercises.size)
        val first = chestExercises.first()
        assertEquals("Barbel Göğüs Presi", first.nameTr)
        assertEquals("Barbell Bench Press", first.nameEn)
        assertEquals("e1", first.openGymId)
        assertEquals(MuscleExerciseSource.RECENT_WORKOUT, first.source)
        assertEquals(timestamp, first.lastPerformedEpochMillis)
        assertEquals(1, first.workingSetCount)
        assertTrue(chestExercises.any { it.openGymId == "e2" && it.nameTr == "Dambıl Açma" && it.nameEn == "Dumbbell Fly" })
        assertTrue(chestExercises.any { it.nameTr == "Bilinmeyen Göğüs Hareketi" && it.nameEn == "Bilinmeyen Göğüs Hareketi" && it.openGymId == null })
        assertTrue(chestExercises.none { it.openGymId == "e3" })

        // Bench press triceps'i ikincil çalıştırır: triceps detayında da görünür.
        val tricepsExercises = data.detailFor(MuscleRegion.TRICEPS).exercises
        val benchAsSecondary = tricepsExercises.firstOrNull { it.openGymId == "e1" }
        assertNotNull(benchAsSecondary)
        assertEquals(MuscleExerciseSource.RECENT_WORKOUT, benchAsSecondary!!.source)
        assertFalse(benchAsSecondary.isPrimary)
        assertTrue(tricepsExercises.any { it.openGymId == "e3" && it.nameTr == "Triceps İtiş" })
    }

    @Test
    fun exerciseList_respectsMaximumLimit() {
        val catalog = (1..5).map { index ->
            exercise(
                id = "c$index",
                nameEn = "Chest Exercise $index",
                nameTr = "Göğüs Egzersizi $index",
                primary = listOf("chest"),
            )
        }
        val aggregator = MuscleMapAggregator(maxExercisesPerRegion = 2)
        val data = aggregator.build(emptyList(), catalog, now)
        val chest = data.detailFor(MuscleRegion.CHEST)
        assertEquals(2, chest.exercises.size)
        assertEquals(listOf("Göğüs Egzersizi 1", "Göğüs Egzersizi 2"), chest.exercises.map { it.nameTr })
    }

    @Test
    fun nanAndInfiniteValues_areSanitizedEverywhere() {
        val sessions = listOf(
            session(
                id = 1L,
                date = now - hour,
                sets = listOf(
                    set(
                        name = "NaN Set",
                        weightKg = Double.NaN,
                        rpe = Double.NaN,
                        muscleGroup = MuscleGroups.CHEST,
                        timestamp = now - hour,
                    ),
                    set(
                        name = "Inf Set",
                        weightKg = Double.POSITIVE_INFINITY,
                        reps = 5,
                        rpe = 12.0,
                        muscleGroup = MuscleGroups.CHEST,
                        timestamp = now - hour,
                    ),
                    set(
                        name = "Valid Set",
                        weightKg = 80.0,
                        reps = 5,
                        rpe = 8.0,
                        muscleGroup = MuscleGroups.CHEST,
                        timestamp = now - hour,
                    ),
                ),
            ),
        )
        val data = MuscleMapAggregator().build(
            sessions = sessions,
            catalog = emptyList(),
            nowEpochMillis = now,
            recoverySpeedMultiplier = Float.NaN,
            mev = -5,
            mrv = 3,
        )
        assertEquals(10, data.mev)
        assertEquals(20, data.mrv)
        assertTrue(data.hasTrainingData)
        for (detail in data.regions.values) {
            assertTrue(detail.fatigue.isFinite() && detail.fatigue in 0f..1f)
            assertTrue(detail.fatiguePercent.isFinite() && detail.fatiguePercent in 0f..100f)
            assertTrue(detail.recoveryPercent.isFinite() && detail.recoveryPercent in 0f..100f)
            assertTrue(detail.estimatedRecoveryHours.isFinite() && detail.estimatedRecoveryHours >= 0.0)
            assertTrue(detail.weeklySets.isFinite() && detail.weeklySets >= 0.0)
            assertTrue(detail.totalSets.isFinite() && detail.totalSets >= 0.0)
            assertTrue(detail.volumeDensity.isFinite() && detail.volumeDensity in 0f..1f)
        }
        assertEquals(0f, MuscleMapAggregator.volumeDensity(Double.NaN, 20), 0f)
        assertEquals(0f, MuscleMapAggregator.volumeDensity(-3.0, 20), 0f)
        assertEquals(0f, MuscleMapAggregator.volumeDensity(10.0, 0), 0f)
        assertEquals(0.5f, MuscleMapAggregator.volumeDensity(10.0, 20), 1e-6f)
        assertEquals(VolumeStatus.BELOW_MEV, MuscleMapAggregator.volumeStatusFor(Double.NaN, 10, 20))
        assertEquals(VolumeStatus.OPTIMAL, MuscleMapAggregator.volumeStatusFor(10.0, 10, 20))
        assertEquals(VolumeStatus.ABOVE_MRV, MuscleMapAggregator.volumeStatusFor(20.1, 10, 20))
    }

    @Test
    fun emptyDataModel_hasFiniteDefaultsForEveryRegion() {
        val data = MuscleMapData.empty(nowEpochMillis = now)
        assertFalse(data.hasTrainingData)
        for (region in MuscleRegion.entries) {
            val detail = data.detailFor(region)
            assertTrue(detail.fatigue.isFinite())
            assertTrue(detail.fatiguePercent.isFinite())
            assertTrue(detail.recoveryPercent.isFinite())
            assertEquals(100f, detail.recoveryPercent, 0f)
            assertTrue(detail.weeklySets.isFinite())
            assertTrue(detail.volumeDensity.isFinite())
        }
        val range = MuscleMapAggregator.rollingWeekRange(now)
        assertEquals(now, range.endEpochMillis)
        assertEquals(now - 7 * day + 1L, range.startEpochMillis)
        assertTrue(now in range)
        assertTrue((now - 6 * day) in range)
        assertFalse((now - 8 * day) in range)
    }
}

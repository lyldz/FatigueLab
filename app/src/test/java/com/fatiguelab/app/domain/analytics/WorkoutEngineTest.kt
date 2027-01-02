package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutEngineTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun atDay(dayIndex: Long): Long = dayIndex * day + 12L * 3_600_000L

    private val catalog = listOf(
        Exercise(
            id = "0025",
            nameEn = "barbell bench press",
            nameTr = "Halter Bench Press",
            bodyPart = "chest",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("chest"),
            secondaryMuscles = listOf("triceps"),
            instructionsTr = listOf("Adım"),
        ),
        Exercise(
            id = "0043",
            nameEn = "barbell full squat",
            nameTr = "Halter Tam Squat",
            bodyPart = "legs",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("quadriceps", "glutes"),
            secondaryMuscles = listOf("hamstrings"),
            instructionsTr = listOf("Adım"),
        ),
    )

    private fun session(
        id: Long,
        dayIndex: Long = 10L,
        label: String = "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
        dayName: String? = "Alt & Üst Vücut Hipertrofi",
        notes: String? = null,
    ) = WorkoutSessionEntity(
        id = id,
        remoteId = "remote-$id",
        dateEpochMillis = atDay(dayIndex),
        phase = 2,
        week = 5,
        day = 4,
        dayName = dayName,
        label = label,
        totalTonnageKg = 0.0,
        notes = notes,
        isDemoData = false,
    )

    private fun set(
        sessionId: Long,
        name: String,
        weightKg: Double,
        reps: Int,
        rpe: Double? = 8.0,
        openGymId: String? = "0025",
        setOrder: Int = 0,
    ) = CompletedSetEntity(
        id = 0L,
        sessionId = sessionId,
        exerciseName = name,
        openGymId = openGymId,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        estimated1RmKg = null,
        timestampEpochMillis = 0L,
        setOrder = setOrder,
    )

    private fun fixture(): Pair<List<WorkoutSessionEntity>, Map<Long, List<CompletedSetEntity>>> {
        val s1 = session(id = 1L, dayIndex = 5L)
        val s2 = session(id = 2L, dayIndex = 30L, notes = "RPE kontrollü hacim bloğu")
        val s3 = session(id = 3L, dayIndex = 38L, dayName = "Üst Vücut Kuvvet")
        val sets = mapOf(
            1L to listOf(
                set(1L, "Bench Press", 80.0, 5, setOrder = 0),
                set(1L, "Bench Press", 80.0, 5, setOrder = 1),
                set(1L, "Bench Press", 80.0, 5, setOrder = 2),
            ),
            2L to listOf(
                set(2L, "Bench Press", 100.0, 5, setOrder = 0),
                set(2L, "Bench Press", 100.0, 5, setOrder = 1),
                set(2L, "Squat", 100.0, 5, openGymId = "0043", setOrder = 2),
                set(2L, "Pull-Up", 0.0, 8, openGymId = null, setOrder = 3),
            ),
            3L to listOf(
                set(3L, "Bench Press", 95.0, 5, setOrder = 0),
            ),
        )
        return listOf(s1, s2, s3) to sets
    }

    @Test
    fun listSessions_sortedNewestFirstAndMappedToTurkishNamesWithOriginalEnglish() {
        val (sessions, sets) = fixture()
        val engine = WorkoutEngine(catalog = catalog)
        val result = engine.listSessions(sessions, sets, nowEpochMillis = now)

        assertEquals(listOf(3L, 2L, 1L), result.map { it.sessionId })

        val second = result.first { it.sessionId == 2L }
        assertEquals(1500.0, second.totalVolumeKg, 1e-9)
        assertEquals(4, second.workingSetCount)
        assertEquals(3, second.exerciseCount)
        assertEquals(3, second.exerciseNames.size)
        val benchName = second.exerciseNames.first { it.nameEn == "Bench Press" }
        assertEquals("Halter Bench Press", benchName.nameTr)
        assertEquals("Bench Press", benchName.nameEn)
        val squatName = second.exerciseNames.first { it.nameEn == "Squat" }
        assertEquals("Halter Tam Squat", squatName.nameTr)
        assertTrue(MuscleGroups.CHEST in second.muscleGroups)
        assertTrue(MuscleGroups.LEGS in second.muscleGroups)
        assertTrue(MuscleGroups.BACK in second.muscleGroups)
        assertNotNull(second.effortScore)
        assertNotNull(second.effortLoad)
        assertNotNull(second.effortIntensityCr10)
        assertEquals("RPE kontrollü hacim bloğu", second.notes)
    }

    @Test
    fun listSessions_searchMatchesExercisesTurkishNamesLabelAndNotes() {
        val (sessions, sets) = fixture()
        val engine = WorkoutEngine(catalog = catalog)

        assertEquals(
            listOf(3L, 2L, 1L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "bench"), now).map { it.sessionId },
        )
        assertEquals(
            listOf(2L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "SQUAT"), now).map { it.sessionId },
        )
        assertEquals(
            listOf(2L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "pull up"), now).map { it.sessionId },
        )
        assertEquals(
            listOf(3L, 2L, 1L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "halter"), now).map { it.sessionId },
        )
        assertEquals(
            listOf(3L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "üst vücut kuvvet"), now).map { it.sessionId },
        )
        assertEquals(
            listOf(2L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "hacim bloğu"), now).map { it.sessionId },
        )
        assertEquals(
            listOf(2L),
            engine.listSessions(sessions, sets, WorkoutFilter(query = "bench squat"), now).map { it.sessionId },
        )
        assertTrue(
            engine.listSessions(sessions, sets, WorkoutFilter(query = "bulunmayan"), now).isEmpty(),
        )
    }

    @Test
    fun listSessions_dateAndMuscleFiltersWorkTogether() {
        val (sessions, sets) = fixture()
        val engine = WorkoutEngine(catalog = catalog)

        assertEquals(
            listOf(2L),
            engine.listSessions(sessions, sets, WorkoutFilter(muscleGroup = MuscleGroups.LEGS), now)
                .map { it.sessionId },
        )
        assertEquals(
            listOf(3L, 2L, 1L),
            engine.listSessions(sessions, sets, WorkoutFilter(muscleGroup = MuscleGroups.CHEST), now)
                .map { it.sessionId },
        )
        assertEquals(
            listOf(3L),
            engine.listSessions(sessions, sets, WorkoutFilter(dateFilter = WorkoutDateFilter.DAYS_7), now)
                .map { it.sessionId },
        )
        assertEquals(
            listOf(3L, 2L),
            engine.listSessions(sessions, sets, WorkoutFilter(dateFilter = WorkoutDateFilter.DAYS_28), now)
                .map { it.sessionId },
        )
        assertEquals(
            listOf(3L, 2L, 1L),
            engine.listSessions(sessions, sets, WorkoutFilter(dateFilter = WorkoutDateFilter.DAYS_84), now)
                .map { it.sessionId },
        )
        assertEquals(
            listOf(2L),
            engine.listSessions(
                sessions,
                sets,
                WorkoutFilter(
                    query = "squat",
                    dateFilter = WorkoutDateFilter.DAYS_28,
                    muscleGroup = MuscleGroups.LEGS,
                ),
                now,
            ).map { it.sessionId },
        )
        assertTrue(
            engine.listSessions(
                sessions,
                sets,
                WorkoutFilter(dateFilter = WorkoutDateFilter.DAYS_7, muscleGroup = MuscleGroups.LEGS),
                now,
            ).isEmpty(),
        )
    }

    @Test
    fun sessionDetail_groupsSetsAndComparesWithPreviousSameExerciseSession() {
        val (sessions, sets) = fixture()
        val engine = WorkoutEngine(catalog = catalog)
        val detail = engine.sessionDetail(sessions.first { it.id == 2L }, sessions, sets)

        assertEquals(2L, detail.summary.sessionId)
        assertEquals(3, detail.exercises.size)
        val bench = detail.exercises.first()
        assertEquals("Bench Press", bench.rawName)
        assertEquals("Bench Press", bench.nameEn)
        assertEquals("Halter Bench Press", bench.nameTr)
        assertEquals("0025", bench.openGymId)
        assertEquals(2, bench.sets.size)
        assertEquals(1000.0, bench.totalVolumeKg, 1e-9)
        assertEquals(100.0, bench.bestSetWeightKg, 1e-9)
        assertEquals(123.33, bench.bestSetE1RmKg!!, 1e-9)
        assertEquals(0, bench.sets[0].setOrder)
        assertEquals(100.0, bench.sets[0].weightKg, 1e-9)
        assertEquals(5, bench.sets[0].reps)
        assertEquals(500.0, bench.sets[0].volumeKg, 1e-9)
        assertEquals(123.33, bench.sets[0].e1RmKg!!, 1e-9)

        val comparison = bench.comparison
        assertNotNull("Önceki Bench Press oturumu bulunmalı", comparison)
        assertEquals(1L, comparison!!.previousSessionId)
        assertEquals(atDay(5L), comparison.previousDateEpochMillis)
        assertEquals(1200.0, comparison.previousVolumeKg, 1e-9)
        assertEquals(80.0, comparison.previousBestSetWeightKg, 1e-9)
        assertEquals(98.67, comparison.previousBestSetE1RmKg!!, 1e-9)
        assertEquals(-200.0, comparison.volumeDeltaKg, 1e-9)
        assertEquals(-16.67, comparison.volumePercent, 0.01)
        assertEquals(20.0, comparison.bestSetWeightDeltaKg, 1e-9)
        assertEquals(25.0, comparison.bestSetWeightPercent, 1e-9)
        assertEquals(24.66, comparison.bestSetE1RmDeltaKg!!, 0.01)
        assertEquals(24.66, comparison.e1RmDeltaKg!!, 0.01)
        assertEquals(24.99, comparison.e1RmPercent, 0.02)

        val squat = detail.exercises.first { it.rawName == "Squat" }
        assertEquals("Halter Tam Squat", squat.nameTr)
        assertNull("Squat önceki oturumda yoktu", squat.comparison)
        val pullUp = detail.exercises.first { it.rawName == "Pull-Up" }
        assertEquals("Pull-Up", pullUp.nameTr)
        assertNull(pullUp.bestSetE1RmKg)
        assertEquals(0.0, pullUp.totalVolumeKg, 1e-9)
        assertNull(pullUp.comparison)
    }

    @Test
    fun sessionDetail_comparesWithMostRecentPriorSession() {
        val (sessions, sets) = fixture()
        val engine = WorkoutEngine(catalog = catalog)
        val detail = engine.sessionDetail(sessions.first { it.id == 3L }, sessions, sets)

        val bench = detail.exercises.single()
        val comparison = bench.comparison!!
        assertEquals("En yakın önceki oturum 2 olmalı", 2L, comparison.previousSessionId)
        assertEquals(atDay(30L), comparison.previousDateEpochMillis)
        assertEquals(1000.0, comparison.previousVolumeKg, 1e-9)
        assertEquals(475.0, bench.totalVolumeKg, 1e-9)
        assertEquals(-525.0, comparison.volumeDeltaKg, 1e-9)
        assertEquals(-52.5, comparison.volumePercent, 1e-9)
        assertEquals(-5.0, comparison.bestSetWeightDeltaKg, 1e-9)
        assertEquals(-5.0, comparison.bestSetWeightPercent, 1e-9)
        assertEquals(117.17, bench.bestSetE1RmKg!!, 1e-9)
        assertEquals(-6.16, comparison.e1RmDeltaKg!!, 0.01)
        assertEquals(-5.0, comparison.e1RmPercent, 0.02)
    }

    @Test
    fun sessionDetail_usesAliasesOnlyForMatchingAndKeepsOriginalLiftosaurName() {
        val old = session(id = 10L, dayIndex = 10L, dayName = "Sırt")
        val recent = session(id = 11L, dayIndex = 12L, dayName = "Sırt")
        val sets = mapOf(
            10L to listOf(set(10L, "Pull Up", 20.0, 5, openGymId = null)),
            11L to listOf(set(11L, "Pull-Up", 25.0, 5, openGymId = null)),
        )
        val sessions = listOf(old, recent)

        val withoutAlias = WorkoutEngine(catalog = catalog).sessionDetail(recent, sessions, sets)
        assertNull("Takma ad yokken farklı yazım eşleşmemeli", withoutAlias.exercises.single().comparison)

        val aliases = listOf(ExerciseAlias(aliasName = "Pull-Up", canonicalName = "Pull Up"))
        val withAlias = WorkoutEngine(catalog = catalog, aliases = aliases)
            .sessionDetail(recent, sessions, sets)
        val exercise = withAlias.exercises.single()
        assertEquals("Pull-Up", exercise.rawName)
        assertEquals("Pull-Up", exercise.nameEn)
        assertEquals("Pull-Up", exercise.nameTr)
        assertEquals("Orijinal set kaydı değişmemeli", "Pull-Up", sets.getValue(11L).single().exerciseName)
        val comparison = exercise.comparison
        assertNotNull("Takma ad eşleştirmesi önceki oturumu bulmalı", comparison)
        assertEquals(10L, comparison!!.previousSessionId)
        assertEquals(100.0, comparison.previousVolumeKg, 1e-9)
        assertEquals(125.0, exercise.totalVolumeKg, 1e-9)
        assertEquals(25.0, comparison.volumeDeltaKg, 1e-9)
        assertEquals(25.0, comparison.volumePercent, 1e-9)
        assertEquals(5.0, comparison.bestSetWeightDeltaKg, 1e-9)
        assertEquals(6.16, comparison.e1RmDeltaKg!!, 0.01)
    }

    @Test
    fun sessionDetail_sameDayPreviousUsesLowerSessionId() {
        val first = session(id = 20L, dayIndex = 20L)
        val second = session(id = 21L, dayIndex = 20L)
        val sets = mapOf(
            20L to listOf(set(20L, "Bench Press", 80.0, 5)),
            21L to listOf(set(21L, "Bench Press", 90.0, 5)),
        )
        val detail = WorkoutEngine(catalog = catalog).sessionDetail(second, listOf(second, first), sets)
        val comparison = detail.exercises.single().comparison
        assertNotNull(comparison)
        assertEquals(20L, comparison!!.previousSessionId)
        assertEquals(10.0, comparison.bestSetWeightDeltaKg, 1e-9)
        assertEquals(12.5, comparison.bestSetWeightPercent, 1e-9)
        assertTrue(comparison.volumeDeltaKg > 0.0)
        assertFalse(detail.exercises.single().sets.isEmpty())
    }
}

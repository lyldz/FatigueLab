package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalRecordPresenterTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L
    private val presenter = PersonalRecordPresenter()

    private val catalog = listOf(
        exercise(
            id = "bench",
            nameEn = "Bench Press",
            nameTr = "Göğüs Press",
            muscles = listOf("chest"),
        ),
        exercise(
            id = "squat",
            nameEn = "Back Squat",
            nameTr = "Arka Squat",
            muscles = listOf("quadriceps"),
        ),
        exercise(
            id = "pull",
            nameEn = "Pull Up",
            nameTr = "Barfiks",
            muscles = listOf("lats"),
        ),
    )

    private fun exercise(
        id: String,
        nameEn: String,
        nameTr: String,
        muscles: List<String>,
    ) = Exercise(
        id = id,
        nameEn = nameEn,
        nameTr = nameTr,
        bodyPart = "body",
        equipment = "barbell",
        category = "strength",
        primaryMuscles = muscles,
        secondaryMuscles = emptyList(),
        instructionsTr = emptyList(),
    )

    private fun set(
        name: String,
        weightKg: Double,
        reps: Int,
        rpe: Double? = 8.0,
        openGymId: String? = null,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        openGymId = openGymId,
    )

    private fun session(
        id: Long,
        daysAgo: Long,
        sets: List<TrainingSetInput>,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = now - daysAgo * day,
        sets = sets,
    )

    @Test
    fun build_resolvesTurkishNameAndKeepsOriginalEnglishName() {
        val sessions = listOf(
            session(1L, 4L, listOf(set("Bench Press", 100.0, 5, openGymId = "bench"))),
            session(2L, 2L, listOf(set("Back Squat", 150.0, 5, openGymId = "squat"))),
        )
        val data = presenter.build(sessions, now, catalog)
        assertEquals(2, data.items.size)
        val bench = data.items.first { it.exerciseKey == "bench press" }
        assertEquals("Göğüs Press", bench.nameTr)
        assertEquals("Bench Press", bench.nameEn)
        assertEquals(MuscleGroups.CHEST, bench.muscleGroup)
        assertEquals("Göğüs", bench.muscleGroupTr)
        val squat = data.items.first { it.exerciseKey == "back squat" }
        assertEquals("Arka Squat", squat.nameTr)
        assertEquals("Back Squat", squat.nameEn)
        assertEquals(MuscleGroups.LEGS, squat.muscleGroup)
        assertEquals(listOf(MuscleGroups.CHEST, MuscleGroups.LEGS), data.availableMuscles)
    }

    @Test
    fun searchAndMuscleFilter_matchTurkishEnglishAndMuscle() {
        val sessions = listOf(
            session(1L, 4L, listOf(set("Bench Press", 100.0, 5, openGymId = "bench"))),
            session(2L, 2L, listOf(set("Back Squat", 150.0, 5, openGymId = "squat"))),
        )
        val items = presenter.build(sessions, now, catalog).items

        assertEquals(
            listOf("bench press"),
            presenter.filter(items, "göğüs", muscleGroup = null).map { it.exerciseKey },
        )
        assertEquals(
            listOf("back squat"),
            presenter.filter(items, "squat", muscleGroup = null).map { it.exerciseKey },
        )
        assertEquals(
            listOf("back squat"),
            presenter.filter(items, "", muscleGroup = MuscleGroups.LEGS).map { it.exerciseKey },
        )
        assertTrue(presenter.filter(items, "bench", muscleGroup = MuscleGroups.LEGS).isEmpty())
        assertEquals(2, presenter.filter(items, "  ", muscleGroup = null).size)
    }

    @Test
    fun aliases_mergeRecordsForAnalysisWithoutChangingOriginalSessions() {
        val rawSessions = listOf(
            session(
                1L,
                daysAgo = 14L,
                sets = listOf(set("Pull-Up", 10.0, 5, openGymId = "pull")),
            ),
            session(
                2L,
                daysAgo = 2L,
                sets = listOf(set("Pull Up", 15.0, 5, openGymId = "pull")),
            ),
        )
        val aliases = listOf(ExerciseAlias(aliasName = "Pull-Up", canonicalName = "Pull Up"))
        val data = presenter.build(rawSessions, now, catalog, aliases)

        assertEquals(1, data.items.size)
        val item = data.items.single()
        assertEquals("pull up", item.exerciseKey)
        assertEquals("Barfiks", item.nameTr)
        assertEquals("Pull Up", item.nameEn)
        assertEquals(15.0, item.bestWeightKg, 1e-9)
        assertEquals(2, item.trendValues.size)
        assertNotNull(item.deltaPercent)
        assertTrue(item.deltaPercent!! > 0.0)

        // Analiz kopyası uygulanır; özgün oturum/set adları asla değişmez.
        assertEquals("Pull-Up", rawSessions[0].sets.single().exerciseName)
        assertEquals("Pull Up", rawSessions[1].sets.single().exerciseName)

        // Takma ad olmadan iki ayrı hareket olarak kalır.
        val withoutAlias = presenter.build(rawSessions, now, catalog)
        assertEquals(2, withoutAlias.items.size)
    }

    @Test
    fun delta52Weeks_andTrendSparkline_singleSessionHasNoDelta() {
        val twoSessions = listOf(
            session(1L, 20L, listOf(set("Bench Press", 100.0, 5))),
            session(2L, 1L, listOf(set("Bench Press", 110.0, 5))),
        )
        val improved = presenter.build(twoSessions, now, catalog).items.single()
        assertEquals(2, improved.trendValues.size)
        assertNotNull(improved.trend52Weeks)
        assertNotNull(improved.deltaPercent)
        assertNotNull(improved.deltaKg)
        assertTrue(improved.deltaKg!! > 0.0)
        assertTrue(improved.deltaPercent!! > 0.0)
        assertTrue(improved.trendValues.all { it.isFinite() })

        val single = presenter.build(
            listOf(session(1L, 1L, listOf(set("Bench Press", 100.0, 5)))),
            now,
            catalog,
        ).items.single()
        assertEquals(1, single.trendValues.size)
        assertNull(single.deltaPercent)
        assertNull(single.deltaKg)
        assertNotNull(single.trend52Weeks)
        assertEquals(1, single.trend52Weeks!!.points.size)
    }

    @Test
    fun emptySessions_returnEmptyDataSafe() {
        val data = presenter.build(emptyList(), now, catalog)
        assertTrue(data.items.isEmpty())
        assertEquals(MuscleGroups.ALL, data.availableMuscles)
        assertTrue(presenter.filter(data.items, "bench", null).isEmpty())
        assertFalse(data.items.any { it.trendValues.isNotEmpty() })
    }
}

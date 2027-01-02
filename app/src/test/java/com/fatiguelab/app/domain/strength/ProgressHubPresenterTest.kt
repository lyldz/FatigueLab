package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthLevel
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressHubPresenterTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L
    private val presenter = ProgressHubPresenter()
    private val standardsEngine = StrengthStandardsEngine.fromJson(MINIMAL_JSON)

    private val catalog = listOf(
        Exercise(
            id = "bench",
            nameEn = "Bench Press",
            nameTr = "Göğüs Press",
            bodyPart = "chest",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("chest"),
            secondaryMuscles = emptyList(),
            instructionsTr = emptyList(),
        ),
        Exercise(
            id = "squat",
            nameEn = "Back Squat",
            nameTr = "Arka Squat",
            bodyPart = "legs",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("quadriceps"),
            secondaryMuscles = emptyList(),
            instructionsTr = emptyList(),
        ),
    )

    private fun set(
        name: String,
        weightKg: Double,
        muscleGroup: String,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = 5,
        rpe = 8.0,
        muscleGroup = muscleGroup,
    )

    private fun session(
        id: Long,
        daysAgo: Long,
        sets: List<TrainingSetInput>,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = now - daysAgo * day,
        sets = sets,
        sessionRpe = 8.0,
    )

    private fun sessions() = listOf(
        session(
            1L,
            0L,
            listOf(
                set("Bench Press", 100.0, MuscleGroups.CHEST),
                set("Bench Press", 100.0, MuscleGroups.CHEST),
            ),
        ),
        session(2L, 5L, listOf(set("Back Squat", 150.0, MuscleGroups.LEGS))),
        session(3L, 15L, listOf(set("Bench Press", 105.0, MuscleGroups.CHEST))),
        // Önceki 28 günlük döneme düşer.
        session(4L, 35L, listOf(set("Bench Press", 90.0, MuscleGroups.CHEST))),
    )

    @Test
    fun build_producesLiveSummariesForAllFourStrengthScreensAndAnalysisShortcuts() {
        val summary = presenter.build(
            sessions = sessions(),
            nowEpochMillis = now,
            catalog = catalog,
            mev = 10,
            mrv = 20,
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            standardsEngine = standardsEngine,
        )
        assertTrue(summary.hasData)

        val volume = summary.volume
        assertEquals(28, volume.windowDays)
        assertEquals(4, volume.workingSetCount)
        assertEquals(3, volume.sessionCount)
        assertEquals(3, volume.activeDays)
        assertTrue(volume.hasData)
        assertTrue(volume.belowMevCount >= 1)
        assertEquals(75.0, volume.pplPercentages.getValue("PUSH"), 1e-6)
        assertEquals(25.0, volume.pplPercentages.getValue("LEGS"), 1e-6)
        assertEquals(100.0, volume.pplPercentages.values.sum(), 1e-6)
        assertTrue(volume.pplPercentages.values.all { it.isFinite() })

        val records = summary.records
        assertEquals(2, records.exerciseCount)
        assertTrue(records.hasData)
        assertEquals("Arka Squat", records.topExerciseNameTr)
        assertEquals(185.0, records.topE1RmKg!!, 0.5)

        val progress = summary.progress
        assertEquals(2, progress.trackedExerciseCount)
        assertEquals(5, progress.totalWorkingSets)
        assertEquals(now, progress.latestSessionDateEpochMillis)
        assertTrue(progress.hasData)

        val standards = summary.standards
        assertTrue(standards.profileComplete)
        assertEquals(1, standards.evaluatedLiftCount)
        assertEquals(StrengthLevel.ADVANCED, standards.bestLevel)
        assertEquals("İleri", standards.bestLevelLabelTr)

        val period = summary.period
        assertEquals(28, period.windowDays)
        assertEquals(3, period.currentSessions)
        assertEquals(2275.0, period.currentVolumeKg, 1e-6)
        assertEquals((2275.0 - 450.0) / 450.0 * 100.0, period.volumeDeltaPercent, 0.01)
        assertTrue(period.hasData)

        val load = summary.load
        assertEquals(28, load.windowDays)
        assertTrue(load.totalLoad > 0)
        assertTrue(load.averageWeeklyLoad > 0.0)
        assertEquals(8.0, load.averageIntensityCr10!!, 1e-6)
        assertTrue(load.hasData)
    }

    @Test
    fun missingProfile_reportsMissingFieldsAndZeroEvaluation() {
        val summary = presenter.build(
            sessions = sessions(),
            nowEpochMillis = now,
            catalog = catalog,
            sex = Sex.MALE,
            age = null,
            bodyWeightKg = 83.0,
            standardsEngine = standardsEngine,
        )
        val standards = summary.standards
        assertFalse(standards.profileComplete)
        assertEquals(listOf("Yaş"), standards.missingFieldLabels)
        assertEquals(0, standards.evaluatedLiftCount)
        assertEquals(null, standards.bestLevel)
        assertEquals(null, standards.bestLevelLabelTr)
    }

    @Test
    fun emptySessions_allSummariesAreZeroSafeAndFinite() {
        val summary = presenter.build(
            sessions = emptyList(),
            nowEpochMillis = now,
            catalog = catalog,
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            standardsEngine = standardsEngine,
        )
        assertFalse(summary.hasData)
        assertEquals(0, summary.volume.workingSetCount)
        assertFalse(summary.volume.hasData)
        assertTrue(summary.volume.pplPercentages.values.all { it == 0.0 && it.isFinite() })
        assertEquals(0, summary.records.exerciseCount)
        assertFalse(summary.records.hasData)
        assertEquals(null, summary.records.topExerciseNameTr)
        assertEquals(0, summary.progress.trackedExerciseCount)
        assertFalse(summary.progress.hasData)
        assertTrue(summary.standards.profileComplete)
        assertEquals(0, summary.standards.evaluatedLiftCount)
        assertEquals(null, summary.standards.bestLevel)
        assertFalse(summary.period.hasData)
        assertEquals(0.0, summary.period.volumeDeltaPercent, 0.0)
        assertTrue(summary.period.volumeDeltaPercent.isFinite())
        assertFalse(summary.load.hasData)
        assertEquals(0, summary.load.totalLoad)
        assertEquals(0.0, summary.load.averageWeeklyLoad, 0.0)
        assertNotNull(summary.standards.missingFieldLabels)
    }

    @Test
    fun recordsSummary_resolvesTurkishCatalogNameFromOpenGymId() {
        val catalog = listOf(
            Exercise(
                id = "0025",
                nameEn = "barbell bench press",
                nameTr = "halter bench press",
                bodyPart = "chest",
                equipment = "barbell",
                category = "strength",
                primaryMuscles = listOf("chest"),
                secondaryMuscles = emptyList(),
                instructionsTr = emptyList(),
            ),
        )
        val sessions = listOf(
            TrainingSessionInput(
                sessionId = 1L,
                dateEpochMillis = now,
                sets = listOf(
                    TrainingSetInput(
                        exerciseName = "Bench Press",
                        weightKg = 100.0,
                        reps = 5,
                        rpe = 8.0,
                        muscleGroup = MuscleGroups.CHEST,
                        openGymId = "0025",
                    ),
                ),
            ),
        )
        val summary = presenter.build(
            sessions = sessions,
            nowEpochMillis = now,
            catalog = catalog,
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            standardsEngine = standardsEngine,
        )
        assertEquals("halter bench press", summary.records.topExerciseNameTr)
        assertTrue(summary.records.hasData)
    }

    companion object {
        private val MINIMAL_JSON = """
            {
              "meta": {
                "weight_classes": {
                  "male": [59, 66, 74, 83, 93, 105, 120, 121],
                  "female": [47, 52, 57, 63, 69, 76, 84, 85]
                }
              },
              "age_multipliers": {
                "male": {"20-29": 1.0, "30-39": 1.0},
                "female": {"20-29": 1.0}
              },
              "strength_standards": {
                "Back Squat": {
                  "male": {"83": [102, 135, 171, 222]},
                  "female": {"63": [49, 72, 100, 130]}
                }
              }
            }
        """.trimIndent()
    }
}

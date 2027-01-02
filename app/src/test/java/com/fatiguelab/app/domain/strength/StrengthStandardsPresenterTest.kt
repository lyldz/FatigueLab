package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthLevel
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthStandardsPresenterTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L
    private val presenter = StrengthStandardsPresenter()
    private val engine = StrengthStandardsEngine.fromJson(MINIMAL_STANDARDS_JSON)

    private fun session(
        id: Long,
        name: String,
        weightKg: Double,
        reps: Int = 1,
        rpe: Double? = 10.0,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = now - id * day,
        sets = listOf(
            TrainingSetInput(
                exerciseName = name,
                weightKg = weightKg,
                reps = reps,
                rpe = rpe,
            ),
        ),
    )

    @Test
    fun profileCheck_missingFieldsAreReportedAndListIsEmpty() {
        val missingAge = presenter.build(
            sessions = emptyList(),
            nowEpochMillis = now,
            sex = Sex.MALE,
            age = null,
            bodyWeightKg = 83.0,
            engine = engine,
        )
        assertFalse(missingAge.profileCheck.isComplete)
        assertNull(missingAge.profile)
        assertEquals(listOf("Yaş"), missingAge.profileCheck.missingFieldLabels)
        assertTrue(missingAge.items.isEmpty())
        assertEquals(0, missingAge.evaluatedCount)

        val missingWeight = presenter.build(
            sessions = emptyList(),
            nowEpochMillis = now,
            sex = Sex.FEMALE,
            age = 30,
            bodyWeightKg = null,
            engine = engine,
        )
        assertEquals(listOf("Vücut ağırlığı"), missingWeight.profileCheck.missingFieldLabels)
        assertTrue(missingWeight.items.isEmpty())

        val allMissing = presenter.build(
            sessions = emptyList(),
            nowEpochMillis = now,
            sex = null,
            age = null,
            bodyWeightKg = Double.NaN,
            engine = engine,
        )
        assertEquals(
            listOf("Cinsiyet", "Yaş", "Vücut ağırlığı"),
            allMissing.profileCheck.missingFieldLabels,
        )
        assertNull(allMissing.profileCheck.profile)
    }

    @Test
    fun validProfileWithoutTrainingData_returnsAllStandardsWithoutEvaluation() {
        val data = presenter.build(
            sessions = emptyList(),
            nowEpochMillis = now,
            sex = Sex.MALE,
            age = 25,
            bodyWeightKg = 83.0,
            engine = engine,
        )
        assertTrue(data.profileCheck.isComplete)
        assertNotNull(data.profile)
        assertEquals("20-29", data.ageBand)
        assertEquals(83, data.weightClassKg)
        assertEquals(1.0, data.ageMultiplier!!, 0.0)
        assertEquals(2, data.items.size)
        assertTrue(data.items.all { !it.hasData && it.level == null })
        assertFalse(data.hasTrainingData)
        assertEquals(0, data.evaluatedCount)
        val squat = data.items.first { it.lift == "Back Squat" }
        assertEquals("Arka Squat", squat.liftNameTr)
        assertEquals("Back Squat", squat.lift)
        assertEquals(102, squat.thresholds.p25)
        assertEquals(135, squat.thresholds.p50)
        assertEquals(171, squat.thresholds.p75)
        assertEquals(222, squat.thresholds.p100)
        assertEquals(listOf("P25", "P50", "P75", "P100"), squat.markers.map { it.label })
        assertEquals(1f, squat.markers.last().fraction, 0.0001f)
        assertEquals("Veri yok", squat.levelLabelTr)
    }

    @Test
    fun ageMultiplier_changesThresholdsLevelAndRemainingKg() {
        // 130 kg × 1 @ RPE 10 → 134,33 kg e1RM.
        val sessions = listOf(session(1L, "Back Squat", weightKg = 130.0))
        val young = presenter.build(
            sessions = sessions,
            nowEpochMillis = now,
            sex = Sex.MALE,
            age = 25,
            bodyWeightKg = 83.0,
            engine = engine,
        )
        val youngSquat = young.items.first { it.lift == "Back Squat" }
        assertEquals(134.33, youngSquat.e1RmKg!!, 0.01)
        assertEquals(102, youngSquat.thresholds.p25)
        assertEquals(135, youngSquat.thresholds.p50)
        assertEquals(171, youngSquat.thresholds.p75)
        assertEquals(StrengthLevel.NOVICE, youngSquat.level)
        assertEquals("Acemi", youngSquat.levelLabelTr)
        assertEquals(StrengthLevel.INTERMEDIATE, youngSquat.nextLevel)
        assertEquals("Orta", youngSquat.nextLevelLabelTr)
        assertEquals(0.67, youngSquat.kgToNextLevel!!, 0.01)

        val middleAged = presenter.build(
            sessions = sessions,
            nowEpochMillis = now,
            sex = Sex.MALE,
            age = 45,
            bodyWeightKg = 83.0,
            engine = engine,
        )
        val oldSquat = middleAged.items.first { it.lift == "Back Squat" }
        assertEquals("40-49", middleAged.ageBand)
        assertEquals(0.95, middleAged.ageMultiplier!!, 0.0)
        assertEquals(97, oldSquat.thresholds.p25)
        assertEquals(128, oldSquat.thresholds.p50)
        assertEquals(162, oldSquat.thresholds.p75)
        assertEquals(222, oldSquat.thresholds.p100)
        assertEquals(StrengthLevel.INTERMEDIATE, oldSquat.level)
        assertEquals(StrengthLevel.ADVANCED, oldSquat.nextLevel)
        assertEquals(27.67, oldSquat.kgToNextLevel!!, 0.01)
        assertEquals(
            (134.33 - 128.0) / (162.0 - 128.0) * 100.0,
            oldSquat.progressPercent!!,
            0.1,
        )
        assertEquals(100.0 - oldSquat.progressPercent!!, oldSquat.remainingPercent!!, 1e-9)
        assertEquals(134.33 / 83.0, oldSquat.bodyWeightRatio!!, 0.01)
        assertEquals(134.33 / 222.0, oldSquat.valueFraction.toDouble(), 0.001)
        assertEquals(1, middleAged.evaluatedCount)
        assertTrue(middleAged.hasTrainingData)
        // Kadın dalı da aynı motorla çözülür.
        val female = presenter.build(
            sessions = listOf(session(1L, "Back Squat", weightKg = 70.0)),
            nowEpochMillis = now,
            sex = Sex.FEMALE,
            age = 25,
            bodyWeightKg = 63.0,
            engine = engine,
        )
        val femaleSquat = female.items.first { it.lift == "Back Squat" }
        assertEquals(49, femaleSquat.thresholds.p25)
        assertEquals(130, femaleSquat.thresholds.p100)
    }

    @Test
    fun levelBoundaries_beginnerToElite() {
        fun squatFor(weightKg: Double): StrengthStandardItem = presenter.build(
            sessions = listOf(session(1L, "Back Squat", weightKg = weightKg)),
            nowEpochMillis = now,
            sex = Sex.MALE,
            age = 45,
            bodyWeightKg = 83.0,
            engine = engine,
        ).items.first { it.lift == "Back Squat" }

        // Eşikler: 97 / 128 / 162 / 222.
        val beginner = squatFor(80.0) // 82,67
        assertEquals(StrengthLevel.BEGINNER, beginner.level)
        assertEquals("Başlangıç", beginner.levelLabelTr)
        assertEquals(StrengthLevel.NOVICE, beginner.nextLevel)

        val novice = squatFor(100.0) // 103,33
        assertEquals(StrengthLevel.NOVICE, novice.level)

        val intermediate = squatFor(130.0) // 134,33
        assertEquals(StrengthLevel.INTERMEDIATE, intermediate.level)

        val advanced = squatFor(160.0) // 165,33
        assertEquals(StrengthLevel.ADVANCED, advanced.level)
        assertEquals("İleri", advanced.levelLabelTr)
        assertEquals(StrengthLevel.ELITE, advanced.nextLevel)

        val elite = squatFor(230.0) // 237,67
        assertEquals(StrengthLevel.ELITE, elite.level)
        assertEquals("Elit", elite.levelLabelTr)
        assertNull(elite.nextLevel)
        assertNull(elite.kgToNextLevel)
        assertEquals(0.0, elite.remainingPercent!!, 0.0)
    }

    @Test
    fun weightedPullUp_addsBodyWeightForStandardsComparison() {
        val data = presenter.build(
            sessions = listOf(
                session(1L, "Weighted Pull-Up", weightKg = 10.0, reps = 5, rpe = 8.0),
            ),
            nowEpochMillis = now,
            sex = Sex.MALE,
            age = 25,
            bodyWeightKg = 83.0,
            engine = engine,
        )
        val pullUp = data.items.first { it.lift == "Weighted Pull-Up" }
        assertTrue(pullUp.hasData)
        assertEquals(12.33, pullUp.e1RmKg!!, 0.01)
        assertEquals(pullUp.e1RmKg!! + 83.0, pullUp.adjustedE1rmKg!!, 1e-9)
        // Eşikler 87/100/125/156 → 95,33 kg NOVICE.
        assertEquals(StrengthLevel.NOVICE, pullUp.level)
        assertEquals(StrengthLevel.INTERMEDIATE, pullUp.nextLevel)
        assertEquals((12.33 + 83.0) / 83.0, pullUp.bodyWeightRatio!!, 0.01)
    }

    companion object {
        private val MINIMAL_STANDARDS_JSON = """
            {
              "meta": {
                "name": "Test Standards",
                "license": "MIT",
                "unit": "kg",
                "weight_classes": {
                  "male": [59, 66, 74, 83, 93, 105, 120, 121],
                  "female": [47, 52, 57, 63, 69, 76, 84, 85]
                },
                "p100_age_adjusted": false
              },
              "age_multipliers": {
                "male": {"20-29": 1.0, "30-39": 1.0, "40-49": 0.95, "50-59": 0.85, "60-69": 0.72, "70+": 0.58},
                "female": {"20-29": 1.0, "30-39": 1.0, "40-49": 0.95, "50-59": 0.86, "60-69": 0.74, "70+": 0.6}
              },
              "strength_standards": {
                "Back Squat": {
                  "male": {"83": [102, 135, 171, 222]},
                  "female": {"63": [49, 72, 100, 130]}
                },
                "Weighted Pull-Up": {
                  "male": {"83": [87, 100, 125, 156]},
                  "female": {"63": [37, 50, 68, 92]}
                }
              }
            }
        """.trimIndent()
    }
}

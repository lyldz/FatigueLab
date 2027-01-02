package com.fatiguelab.app.ui.screens.strengthstandards

import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthLevel
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StrengthStandardsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L
    private val engine = StrengthStandardsEngine.fromJson(MINIMAL_JSON)

    private fun session() = TrainingSessionInput(
        sessionId = 1L,
        dateEpochMillis = now - day,
        sets = listOf(
            TrainingSetInput(
                exerciseName = "Back Squat",
                weightKg = 130.0,
                reps = 1,
                rpe = 10.0,
            ),
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun missingProfile_showsMissingFieldsThenRefreshWithValidProfileEvaluates() = runTest(dispatcher) {
        var input = StrengthStandardsLoadInput(
            sessions = listOf(session()),
            sex = Sex.MALE,
            age = null,
            bodyWeightKg = 83.0,
        )
        val vm = StrengthStandardsViewModel(
            loadInput = { input },
            clock = { now },
            engine = engine,
        )
        advanceUntilIdle()
        val missing = vm.uiState.value
        assertFalse(missing.isLoading)
        assertNull(missing.errorMessage)
        assertNotNull(missing.data)
        assertFalse(missing.data!!.profileCheck.isComplete)
        assertEquals(listOf("Yaş"), missing.data!!.profileCheck.missingFieldLabels)
        assertTrue(missing.data!!.items.isEmpty())

        input = input.copy(age = 45)
        vm.refresh()
        advanceUntilIdle()
        val complete = vm.uiState.value.data!!
        assertTrue(complete.profileCheck.isComplete)
        assertEquals("40-49", complete.ageBand)
        assertEquals(0.95, complete.ageMultiplier!!, 0.0)
        val squat = complete.items.first { it.lift == "Back Squat" }
        assertEquals(97, squat.thresholds.p25)
        assertEquals(128, squat.thresholds.p50)
        assertEquals(162, squat.thresholds.p75)
        assertEquals(222, squat.thresholds.p100)
        assertEquals(StrengthLevel.INTERMEDIATE, squat.level)
        assertEquals(1, complete.evaluatedCount)
        assertTrue(complete.hasTrainingData)
    }

    @Test
    fun missingWeightAndSex_areReportedClearly() = runTest(dispatcher) {
        val vm = StrengthStandardsViewModel(
            loadInput = {
                StrengthStandardsLoadInput(
                    sessions = emptyList(),
                    sex = null,
                    age = 30,
                    bodyWeightKg = null,
                )
            },
            clock = { now },
            engine = engine,
        )
        advanceUntilIdle()
        val check = vm.uiState.value.data!!.profileCheck
        assertFalse(check.isComplete)
        assertEquals(listOf("Cinsiyet", "Vücut ağırlığı"), check.missingFieldLabels)
        assertTrue(vm.uiState.value.data!!.items.isEmpty())
    }

    @Test
    fun loadFailure_setsErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = StrengthStandardsViewModel(
            loadInput = {
                if (fail) throw IllegalStateException("standart hatası")
                StrengthStandardsLoadInput(
                    sessions = listOf(session()),
                    sex = Sex.MALE,
                    age = 25,
                    bodyWeightKg = 83.0,
                )
            },
            clock = { now },
            engine = engine,
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("standart hatası", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.data)

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.data)
        assertEquals(1, vm.uiState.value.data!!.evaluatedCount)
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
                "male": {"20-29": 1.0, "40-49": 0.95},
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

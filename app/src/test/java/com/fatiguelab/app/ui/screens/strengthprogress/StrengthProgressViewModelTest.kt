package com.fatiguelab.app.ui.screens.strengthprogress

import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.strength.StrengthMetric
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
class StrengthProgressViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private val catalog = listOf(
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

    private fun session(
        id: Long,
        daysAgo: Long,
        name: String,
        weightKg: Double,
        reps: Int,
        rpe: Double? = 8.0,
        isWarmup: Boolean = false,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = now - daysAgo * day,
        sets = listOf(
            TrainingSetInput(
                exerciseName = name,
                weightKg = weightKg,
                reps = reps,
                rpe = rpe,
                isWarmup = isWarmup,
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
    fun loadSelectsFirstDataBearingExerciseAndAllMetricTabsUpdateSeries() = runTest(dispatcher) {
        val sessions = listOf(
            // Yalnızca ısınma seti olan hareket veri olmayan gruba düşer.
            session(1L, 10L, "Bench Press", 60.0, 5, isWarmup = true),
            session(2L, 8L, "Back Squat", 100.0, 5),
            session(3L, 1L, "Back Squat", 110.0, 5),
            session(4L, 1L, "Bench Press", 90.0, 5),
        )
        val vm = StrengthProgressViewModel(
            loadInput = { StrengthProgressLoadInput(sessions, catalog) },
        )
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(2, state.selector.size)
        assertTrue(state.selector.first().hasData)
        assertEquals(StrengthMetric.E1RM, state.selectedMetric)
        assertNotNull(state.series)
        assertEquals("back squat", state.selectedExerciseKey)
        assertEquals(2, state.series!!.points.size)
        assertEquals("Arka Squat", state.selectedExercise!!.nameTr)

        vm.selectMetric(StrengthMetric.VOLUME)
        assertEquals(StrengthMetric.VOLUME, vm.uiState.value.selectedMetric)
        assertEquals(listOf(500.0, 550.0), vm.uiState.value.series!!.points.map { it.value })

        vm.selectMetric(StrengthMetric.RPE)
        assertEquals(2, vm.uiState.value.series!!.points.size)

        vm.selectExercise("bench press")
        assertEquals("bench press", vm.uiState.value.selectedExerciseKey)
        assertEquals(StrengthMetric.RPE, vm.uiState.value.selectedMetric)
        assertEquals(1, vm.uiState.value.series!!.points.size)
    }

    @Test
    fun searchFiltersSelectorWithoutChangingSelection() = runTest(dispatcher) {
        val sessions = listOf(
            session(1L, 2L, "Back Squat", 100.0, 5),
            session(2L, 1L, "Bench Press", 90.0, 5),
        )
        val vm = StrengthProgressViewModel(
            loadInput = { StrengthProgressLoadInput(sessions, catalog) },
        )
        advanceUntilIdle()
        val initialKey = vm.uiState.value.selectedExerciseKey

        vm.onQueryChange("arka")
        assertEquals(listOf("back squat"), vm.uiState.value.filteredSelector.map { it.exerciseKey })
        assertEquals(initialKey, vm.uiState.value.selectedExerciseKey)

        vm.onQueryChange("bench")
        assertEquals(listOf("bench press"), vm.uiState.value.filteredSelector.map { it.exerciseKey })

        vm.onQueryChange("eşleşmeyen")
        assertTrue(vm.uiState.value.filteredSelector.isEmpty())
        assertEquals(initialKey, vm.uiState.value.selectedExerciseKey)
    }

    @Test
    fun emptySessionsAndLoadFailureAreSafe() = runTest(dispatcher) {
        val emptyVm = StrengthProgressViewModel(
            loadInput = { StrengthProgressLoadInput(emptyList(), catalog) },
        )
        advanceUntilIdle()
        assertFalse(emptyVm.uiState.value.isLoading)
        assertTrue(emptyVm.uiState.value.selector.isEmpty())
        assertNull(emptyVm.uiState.value.series)

        var fail = true
        val failVm = StrengthProgressViewModel(
            loadInput = {
                if (fail) throw IllegalStateException("gelişim hatası")
                StrengthProgressLoadInput(
                    listOf(session(1L, 1L, "Back Squat", 100.0, 5)),
                    catalog,
                )
            },
        )
        advanceUntilIdle()
        assertEquals("gelişim hatası", failVm.uiState.value.errorMessage)
        assertFalse(failVm.uiState.value.isLoading)
        assertTrue(failVm.uiState.value.selector.isEmpty())

        fail = false
        failVm.refresh()
        advanceUntilIdle()
        assertNull(failVm.uiState.value.errorMessage)
        assertEquals(1, failVm.uiState.value.selector.size)
        assertNotNull(failVm.uiState.value.series)
    }
}

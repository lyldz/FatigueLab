package com.fatiguelab.app.ui.screens.personalrecords

import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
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
class PersonalRecordsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private val catalog = listOf(
        exercise("bench", "Bench Press", "Göğüs Press", "chest"),
        exercise("squat", "Back Squat", "Arka Squat", "quadriceps"),
    )

    private fun exercise(id: String, en: String, tr: String, muscle: String) = Exercise(
        id = id,
        nameEn = en,
        nameTr = tr,
        bodyPart = "body",
        equipment = "barbell",
        category = "strength",
        primaryMuscles = listOf(muscle),
        secondaryMuscles = emptyList(),
        instructionsTr = emptyList(),
    )

    private fun session(id: Long, daysAgo: Long, name: String, idInCatalog: String) =
        TrainingSessionInput(
            sessionId = id,
            dateEpochMillis = now - daysAgo * day,
            sets = listOf(
                TrainingSetInput(
                    exerciseName = name,
                    weightKg = 100.0 + id * 5,
                    reps = 5,
                    rpe = 8.0,
                    openGymId = idInCatalog,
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
    fun loadFilterSearchAndExpand_collapse() = runTest(dispatcher) {
        val sessions = listOf(
            session(1L, 10L, "Bench Press", "bench"),
            session(2L, 2L, "Bench Press", "bench"),
            session(3L, 1L, "Back Squat", "squat"),
        )
        val vm = PersonalRecordsViewModel(
            loadInput = {
                PersonalRecordsLoadInput(sessions = sessions, catalog = catalog)
            },
            clock = { now },
        )
        advanceUntilIdle()
        val loaded = vm.uiState.value
        assertFalse(loaded.isLoading)
        assertEquals(2, loaded.totalCount)
        assertEquals(2, loaded.items.size)
        assertNull(loaded.expandedExerciseKey)

        vm.onMuscleFilterChange(MuscleGroups.LEGS)
        assertEquals(listOf("back squat"), vm.uiState.value.items.map { it.exerciseKey })

        vm.onMuscleFilterChange(null)
        vm.onQueryChange("göğüs")
        assertEquals(listOf("bench press"), vm.uiState.value.items.map { it.exerciseKey })

        vm.onQueryChange("bulunmayan")
        assertTrue(vm.uiState.value.items.isEmpty())

        vm.onQueryChange("")
        vm.toggleExpanded("bench press")
        assertEquals("bench press", vm.uiState.value.expandedExerciseKey)
        vm.toggleExpanded("bench press")
        assertNull(vm.uiState.value.expandedExerciseKey)
    }

    @Test
    fun loadFailure_setsErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = PersonalRecordsViewModel(
            loadInput = {
                if (fail) throw IllegalStateException("rekor hatası")
                PersonalRecordsLoadInput(
                    sessions = listOf(session(1L, 1L, "Bench Press", "bench")),
                    catalog = catalog,
                )
            },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("rekor hatası", vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.allItems.isEmpty())

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.items.firstOrNull())
        assertEquals(1, vm.uiState.value.totalCount)
    }

    @Test
    fun emptyData_loadsWithoutError() = runTest(dispatcher) {
        val vm = PersonalRecordsViewModel(
            loadInput = { PersonalRecordsLoadInput(emptyList(), catalog) },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.items.isEmpty())
    }
}

package com.fatiguelab.app.ui.screens.workouts

import com.fatiguelab.app.data.SessionDataSet
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.domain.analytics.WorkoutDateFilter
import com.fatiguelab.app.domain.engine.MuscleGroups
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
class WorkoutsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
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
            primaryMuscles = listOf("quadriceps"),
            secondaryMuscles = emptyList(),
            instructionsTr = listOf("Adım"),
        ),
    )

    private fun session(id: Long, dayIndex: Long) = WorkoutSessionEntity(
        id = id,
        remoteId = "remote-$id",
        dateEpochMillis = atDay(dayIndex),
        phase = 2,
        week = 5,
        day = 4,
        dayName = "Alt & Üst Vücut",
        label = "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut",
        totalTonnageKg = 0.0,
        notes = null,
        isDemoData = false,
    )

    private fun set(
        sessionId: Long,
        name: String,
        weightKg: Double,
        reps: Int,
        openGymId: String?,
        order: Int = 0,
        rpe: Double? = 8.0,
    ) = CompletedSetEntity(
        sessionId = sessionId,
        exerciseName = name,
        openGymId = openGymId,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        estimated1RmKg = null,
        timestampEpochMillis = 0L,
        setOrder = order,
    )

    private fun loadInput(): WorkoutsLoadInput {
        val sessions = listOf(
            session(1L, 5L),
            session(2L, 30L),
            session(3L, 38L),
        )
        val sets = mapOf(
            1L to listOf(set(1L, "Bench Press", 80.0, 5, "0025")),
            2L to listOf(set(2L, "Bench Press", 90.0, 5, "0025")),
            3L to listOf(
                set(3L, "Bench Press", 100.0, 5, "0025", order = 0),
                set(3L, "Squat", 120.0, 5, "0043", order = 1),
            ),
        )
        return WorkoutsLoadInput(
            dataSet = SessionDataSet(sessions = sessions, setsBySession = sets),
            catalog = catalog,
            aliases = emptyList(),
        )
    }

    private fun viewModel(
        load: suspend () -> WorkoutsLoadInput = { loadInput() },
    ) = WorkoutsViewModel(loadInput = load, clock = { now })

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialLoad_sortsSessionsNewestFirst() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(listOf(3L, 2L, 1L), state.sessions.map { it.sessionId })
        assertNull(state.selectedSessionId)
        assertNull(state.detail)
    }

    @Test
    fun queryDateAndMuscleFilters_updateVisibleSessions() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onQueryChange("squat")
        assertEquals(listOf(3L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onQueryChange("halter")
        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onQueryChange("bulunmayan")
        assertTrue(vm.uiState.value.sessions.isEmpty())
        vm.onQueryChange("")
        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.sessions.map { it.sessionId })

        vm.onDateFilterChange(WorkoutDateFilter.DAYS_7)
        assertEquals(listOf(3L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onDateFilterChange(WorkoutDateFilter.DAYS_28)
        assertEquals(listOf(3L, 2L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onDateFilterChange(WorkoutDateFilter.ALL)

        vm.onMuscleFilterChange(MuscleGroups.LEGS)
        assertEquals(listOf(3L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onMuscleFilterChange(MuscleGroups.CHEST)
        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onQueryChange("squat")
        assertEquals(listOf(3L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onMuscleFilterChange(null)
        assertEquals(listOf(3L), vm.uiState.value.sessions.map { it.sessionId })
        vm.onDateFilterChange(WorkoutDateFilter.DAYS_7)
        assertEquals(listOf(3L), vm.uiState.value.sessions.map { it.sessionId })
    }

    @Test
    fun openSession_buildsDetailWithComparisonAndCloseClearsIt() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.openSession(3L)
        val opened = vm.uiState.value
        assertEquals(3L, opened.selectedSessionId)
        val detail = opened.detail
        assertNotNull(detail)
        assertEquals(3L, detail!!.summary.sessionId)
        val bench = detail.exercises.first { it.rawName == "Bench Press" }
        assertEquals("Halter Bench Press", bench.nameTr)
        assertEquals("Bench Press", bench.nameEn)
        assertNotNull(bench.comparison)
        assertEquals(2L, bench.comparison!!.previousSessionId)
        val squat = detail.exercises.first { it.rawName == "Squat" }
        assertEquals("Halter Tam Squat", squat.nameTr)
        assertNull(squat.comparison)

        vm.closeSession()
        assertNull(vm.uiState.value.selectedSessionId)
        assertNull(vm.uiState.value.detail)
        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.sessions.map { it.sessionId })
    }

    @Test
    fun openSession_unknownIdIsIgnored() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.openSession(999L)
        assertNull(vm.uiState.value.selectedSessionId)
        assertNull(vm.uiState.value.detail)
    }

    @Test
    fun refresh_reloadsDataAndKeepsSelectedDetailInSync() = runTest(dispatcher) {
        var includeNew = false
        val vm = viewModel(load = {
            val base = loadInput()
            if (!includeNew) {
                base
            } else {
                val newSession = session(4L, 39L)
                val newSets = mapOf(
                    4L to listOf(set(4L, "Bench Press", 110.0, 5, "0025")),
                )
                base.copy(
                    dataSet = SessionDataSet(
                        sessions = base.dataSet.sessions + newSession,
                        setsBySession = base.dataSet.setsBySession + newSets,
                    ),
                )
            }
        })
        advanceUntilIdle()
        vm.openSession(2L)
        assertEquals(2L, vm.uiState.value.detail!!.summary.sessionId)

        includeNew = true
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf(4L, 3L, 2L, 1L), vm.uiState.value.sessions.map { it.sessionId })
        assertEquals("Açık detay yenilemeden sonra korunmalı", 2L, vm.uiState.value.detail!!.summary.sessionId)
    }

    @Test
    fun loadFailure_setsErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = viewModel(load = {
            if (fail) throw IllegalStateException("antrenman hatası")
            loadInput()
        })
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("antrenman hatası", vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.sessions.isEmpty())

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.sessions.map { it.sessionId })
    }
}

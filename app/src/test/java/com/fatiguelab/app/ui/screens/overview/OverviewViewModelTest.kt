package com.fatiguelab.app.ui.screens.overview

import com.fatiguelab.app.domain.analytics.OverviewWindow
import com.fatiguelab.app.domain.engine.MuscleGroups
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
class OverviewViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun atDay(dayIndex: Long): Long = dayIndex * day + 12L * 3_600_000L

    private fun session(id: Long, dayIndex: Long, sets: Int = 2) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = atDay(dayIndex),
        sets = List(sets) { index ->
            TrainingSetInput(
                exerciseName = "Bench Press",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                setOrder = index,
                muscleGroup = MuscleGroups.CHEST,
            )
        },
    )

    private fun input(sessions: List<TrainingSessionInput> = listOf(session(1L, 40L), session(2L, 30L))) =
        OverviewLoadInput(
            sessions = sessions,
            recoverySpeedMultiplier = 1.1f,
            lastSyncEpochMillis = now - 3_600_000L,
            isDemoMode = true,
        )

    private fun viewModel(
        load: suspend () -> OverviewLoadInput = { input() },
        refresh: suspend () -> String? = { null },
    ) = OverviewViewModel(
        loadInput = load,
        refreshSource = refresh,
        clock = { now },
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
    fun initialLoad_buildsDefault28DaySummary() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isRefreshing)
        assertNull(state.errorMessage)
        assertNull(state.infoMessage)
        assertEquals(OverviewWindow.DAYS_28, state.selectedWindow)
        assertNotNull(state.summary)
        assertEquals(2, state.summary!!.activeDays)
        assertEquals(2, state.summary!!.totalSessions)
        assertEquals(4, state.summary!!.totalWorkingSets)
        assertEquals(4, state.summary!!.bars.size)
        assertEquals(now - 3_600_000L, state.lastSyncEpochMillis)
        assertTrue(state.isDemoMode)
    }

    @Test
    fun selectWindow_updatesSummaryWithoutReloading() = runTest(dispatcher) {
        var loads = 0
        val vm = viewModel(load = {
            loads++
            input(
                listOf(
                    session(1L, 40L),
                    session(2L, 38L),
                    session(3L, 30L),
                    session(4L, 10L),
                ),
            )
        })
        advanceUntilIdle()
        assertEquals(1, loads)
        assertEquals(3, vm.uiState.value.summary!!.activeDays) // 30, 38, 40 son 28 gün

        vm.selectWindow(OverviewWindow.DAYS_7)
        assertEquals(OverviewWindow.DAYS_7, vm.uiState.value.selectedWindow)
        assertEquals(2, vm.uiState.value.summary!!.activeDays) // 38, 40
        assertEquals(7, vm.uiState.value.summary!!.bars.size)
        assertEquals(1, loads)

        vm.selectWindow(OverviewWindow.DAYS_84)
        assertEquals(4, vm.uiState.value.summary!!.activeDays)
        assertEquals(12, vm.uiState.value.summary!!.bars.size)
        assertEquals(1, loads)
    }

    @Test
    fun refresh_callsSourceAndSurfacesSyncErrorWhileKeepingSummary() = runTest(dispatcher) {
        var syncCalls = 0
        var syncError: String? = null
        val vm = viewModel(
            load = { input() },
            refresh = {
                syncCalls++
                syncError
            },
        )
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, syncCalls)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals("Veriler güncellendi.", vm.uiState.value.infoMessage)
        assertFalse(vm.uiState.value.isRefreshing)
        assertNotNull(vm.uiState.value.summary)

        syncError = "Ağ bağlantısı yok"
        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, syncCalls)
        assertEquals("Ağ bağlantısı yok", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.infoMessage)
        assertNotNull("Hata olsa da son özet korunmalı", vm.uiState.value.summary)
    }

    @Test
    fun loadFailure_setsErrorWithoutSummaryAndRetryCanRecover() = runTest(dispatcher) {
        var fail = true
        val vm = viewModel(load = {
            if (fail) throw IllegalStateException("veri yok")
            input()
        })
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("veri yok", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.summary)

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.summary)
    }
}

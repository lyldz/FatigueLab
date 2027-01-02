package com.fatiguelab.app.ui.screens.periodcompare

import com.fatiguelab.app.domain.analytics.PeriodQuickSelect
import com.fatiguelab.app.domain.engine.DateRange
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PeriodCompareViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun atDay(dayIndex: Long): Long = dayIndex * day + 12L * 3_600_000L

    private fun session(id: Long, dayIndex: Long, sets: Int) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = atDay(dayIndex),
        sets = List(sets) { index ->
            TrainingSetInput(
                exerciseName = "Bench Press",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                setOrder = index,
            )
        },
    )

    private val sessions = listOf(
        session(1L, 38L, 2),
        session(2L, 30L, 1),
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
    fun initialLoadAndQuickSelect_updateComparison() = runTest(dispatcher) {
        val vm = PeriodCompareViewModel(
            loadSessions = { sessions },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals(PeriodQuickSelect.DAYS_28, vm.uiState.value.selectedQuick)
        assertNotNull(vm.uiState.value.comparison)
        assertEquals(2, vm.uiState.value.comparison!!.current.sessionCount)

        vm.selectQuick(PeriodQuickSelect.DAYS_7)
        assertEquals(PeriodQuickSelect.DAYS_7, vm.uiState.value.selectedQuick)
        val comparison = vm.uiState.value.comparison!!
        assertEquals(1, comparison.current.sessionCount)
        assertEquals(1000.0, comparison.current.totalVolumeKg, 1e-9)
        assertEquals(500.0, comparison.previous.totalVolumeKg, 1e-9)
        assertEquals(500.0, comparison.volume.delta, 1e-9)
        assertEquals(100.0, comparison.volume.percent, 1e-9)
    }

    @Test
    fun compareCustom_clearsQuickSelectionAndUsesGivenRanges() = runTest(dispatcher) {
        val vm = PeriodCompareViewModel(
            loadSessions = { sessions },
            clock = { now },
        )
        advanceUntilIdle()

        val recent = DateRange(atDay(38L), atDay(38L) + 3_600_000L)
        val older = DateRange(atDay(30L), atDay(30L) + 3_600_000L)
        vm.compareCustom(recent, older)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.selectedQuick)
        assertFalse(state.isLoading)
        val comparison = state.comparison!!
        assertEquals(recent, comparison.currentRange)
        assertEquals(older, comparison.previousRange)
        assertEquals(1000.0, comparison.current.totalVolumeKg, 1e-9)
        assertEquals(500.0, comparison.previous.totalVolumeKg, 1e-9)
        assertEquals(100.0, comparison.volume.percent, 1e-9)
    }

    @Test
    fun loadFailure_setsErrorAndRefreshRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = PeriodCompareViewModel(
            loadSessions = {
                if (fail) throw IllegalStateException("dönem hatası")
                sessions
            },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("dönem hatası", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.comparison)

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.comparison)
    }
}

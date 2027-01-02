package com.fatiguelab.app.ui.screens.trainingload

import com.fatiguelab.app.domain.analytics.TrainingLoadWindow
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
class TrainingLoadViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun session(id: Long, daysAgo: Long, sets: Int = 3) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = (40L - daysAgo) * day + 12L * 3_600_000L,
        sets = List(sets) { index ->
            TrainingSetInput(
                exerciseName = "Squat",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                setOrder = index,
            )
        },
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
    fun loadAndWindowSelection_updatesSummary() = runTest(dispatcher) {
        val sessions = listOf(session(1L, 0L), session(2L, 3L), session(3L, 20L))
        val vm = TrainingLoadViewModel(
            loadSessions = { sessions },
            clock = { now },
        )
        advanceUntilIdle()
        val initial = vm.uiState.value
        assertFalse(initial.isLoading)
        assertEquals(TrainingLoadWindow.DAYS_28, initial.selectedWindow)
        assertEquals(3, initial.summary!!.sessionCount)
        assertTrue(initial.summary!!.totalLoad > 0)
        assertEquals(4, initial.summary!!.weekly.size)

        vm.selectWindow(TrainingLoadWindow.DAYS_7)
        assertEquals(TrainingLoadWindow.DAYS_7, vm.uiState.value.selectedWindow)
        assertEquals(2, vm.uiState.value.summary!!.sessionCount)
        assertEquals(7, vm.uiState.value.summary!!.daily.size)
        assertEquals(1, vm.uiState.value.summary!!.weekly.size)
    }

    @Test
    fun loadFailure_setsErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = TrainingLoadViewModel(
            loadSessions = {
                if (fail) throw IllegalStateException("yük hatası")
                listOf(session(1L, 0L))
            },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("yük hatası", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.summary)

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.summary)
        assertEquals(1, vm.uiState.value.summary!!.sessionCount)
    }
}

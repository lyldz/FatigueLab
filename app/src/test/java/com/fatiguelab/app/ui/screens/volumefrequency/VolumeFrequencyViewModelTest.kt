package com.fatiguelab.app.ui.screens.volumefrequency

import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.strength.VolumeWindow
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
class VolumeFrequencyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun session(id: Long, daysAgo: Long, sets: Int = 3) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = now - daysAgo * day,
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

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadAndWindowSelection_recomputesFromCachedSessionsWithUserThresholds() = runTest(dispatcher) {
        var loadCount = 0
        val sessions = listOf(session(1L, 0L, sets = 20), session(2L, 20L, sets = 4))
        val vm = VolumeFrequencyViewModel(
            loadInput = {
                loadCount++
                VolumeFrequencyLoadInput(sessions = sessions, mev = 5, mrv = 8)
            },
            clock = { now },
        )
        advanceUntilIdle()
        val initial = vm.uiState.value
        assertFalse(initial.isLoading)
        assertEquals(VolumeWindow.DAYS_28, initial.selectedWindow)
        assertNotNull(initial.summary)
        assertEquals(5, initial.summary!!.mev)
        assertEquals(8, initial.summary!!.mrv)
        assertTrue(initial.summary!!.hasData)
        assertEquals(2, initial.summary!!.sessionCount)
        // 24 set / 4 hafta = 6 set/hafta → 5/8 eşiklerinde OPTIMAL.
        val chest = initial.summary!!.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(6.0, chest.weeklySets, 1e-9)
        assertEquals("Optimal", chest.statusLabelTr)

        vm.selectWindow(VolumeWindow.DAYS_7)
        val week = vm.uiState.value
        assertEquals(VolumeWindow.DAYS_7, week.selectedWindow)
        assertEquals(1, week.summary!!.sessionCount)
        // 20 set / 1 hafta = 20 set/hafta → MRV üstü.
        assertEquals(
            "MRV üstü",
            week.summary!!.muscles.first { it.muscleGroup == MuscleGroups.CHEST }.statusLabelTr,
        )

        vm.selectWindow(VolumeWindow.DAYS_84)
        assertEquals(VolumeWindow.DAYS_84, vm.uiState.value.selectedWindow)
        assertEquals(12.0, vm.uiState.value.summary!!.weeks, 1e-9)
        assertEquals("Pencere değişimi önbellekten hesaplanmalı", 1, loadCount)
    }

    @Test
    fun selectWindow_beforeLoadTriggersLoadAndEmptyDataIsSafe() = runTest(dispatcher) {
        val vm = VolumeFrequencyViewModel(
            loadInput = { VolumeFrequencyLoadInput(emptyList(), mev = 10, mrv = 20) },
            clock = { now },
        )
        vm.selectWindow(VolumeWindow.DAYS_7)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(VolumeWindow.DAYS_7, state.selectedWindow)
        assertNotNull(state.summary)
        assertFalse(state.summary!!.hasData)
        assertTrue(state.summary!!.muscles.all { it.weeklySets == 0.0 })
    }

    @Test
    fun loadFailure_setsErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = VolumeFrequencyViewModel(
            loadInput = {
                if (fail) throw IllegalStateException("hacim hatası")
                VolumeFrequencyLoadInput(listOf(session(1L, 0L)), mev = 10, mrv = 20)
            },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("hacim hatası", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.summary)

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.summary)
        assertEquals(3, vm.uiState.value.summary!!.workingSetCount)
    }
}

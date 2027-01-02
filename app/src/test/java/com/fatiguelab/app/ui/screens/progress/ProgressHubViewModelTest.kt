package com.fatiguelab.app.ui.screens.progress

import com.fatiguelab.app.data.security.AppPreferences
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
class ProgressHubViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun session(id: Long, daysAgo: Long, sets: Int) = TrainingSessionInput(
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
        sessionRpe = 8.0,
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
    fun loadAndRefresh_usesPreferencesAndPublishesSummary() = runTest(dispatcher) {
        var loads = 0
        val sessions = listOf(session(1L, 0L, sets = 20), session(2L, 5L, sets = 4))
        val vm = ProgressHubViewModel(
            loadInput = {
                loads++
                ProgressHubLoadInput(
                    sessions = sessions,
                    preferences = AppPreferences(mev = 5, mrv = 8),
                )
            },
            clock = { now },
        )
        advanceUntilIdle()
        val loaded = vm.uiState.value
        assertFalse(loaded.isLoading)
        assertFalse(loaded.isRefreshing)
        assertNull(loaded.errorMessage)
        assertNotNull(loaded.summary)
        // 24 set / 4 hafta = 6 set/hafta → 5/8 eşikleriyle göğüs OPTIMAL.
        assertTrue(loaded.summary!!.volume.optimalMuscleCount >= 1)
        assertTrue(loaded.summary!!.hasData)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, loads)
        assertFalse(vm.uiState.value.isRefreshing)
        assertNotNull(vm.uiState.value.summary)
    }

    @Test
    fun loadFailure_setsErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val vm = ProgressHubViewModel(
            loadInput = {
                if (fail) throw IllegalStateException("özet hatası")
                ProgressHubLoadInput(
                    sessions = listOf(session(1L, 0L, sets = 3)),
                    preferences = AppPreferences(),
                )
            },
            clock = { now },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("özet hatası", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.summary)

        fail = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.summary)
        assertEquals(3, vm.uiState.value.summary!!.volume.workingSetCount)
    }
}

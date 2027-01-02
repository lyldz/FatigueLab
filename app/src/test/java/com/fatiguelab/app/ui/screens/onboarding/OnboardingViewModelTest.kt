package com.fatiguelab.app.ui.screens.onboarding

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
class OnboardingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private var connectCalls = 0
    private var demoCalls = 0
    private var scheduleCalls = 0
    private var syncCalls = 0
    private var lastKey: String? = null
    private var connectError: Throwable? = null
    private var demoError: Throwable? = null
    private var syncError: String? = null

    private fun viewModel() = OnboardingViewModel(
        activateApiKey = { key ->
            connectCalls++
            lastKey = key
            connectError?.let { throw it }
        },
        activateDemoMode = {
            demoCalls++
            demoError?.let { throw it }
        },
        scheduleWork = { scheduleCalls++ },
        syncAfterApiConnect = {
            syncCalls++
            syncError
        },
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        connectCalls = 0
        demoCalls = 0
        scheduleCalls = 0
        syncCalls = 0
        lastKey = null
        connectError = null
        demoError = null
        syncError = null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun invalidApiKey_setsFieldErrorWithoutCallingDependencies() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onApiKeyChange("sk_wrong")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNotNull(state.apiKeyError)
        assertTrue(state.apiKeyError!!.contains("lftsk_"))
        assertNull(state.errorMessage)
        assertFalse(state.isSubmitting)
        assertFalse(state.completed)
        assertEquals(0, connectCalls)
        assertEquals(0, scheduleCalls)
        assertEquals(0, syncCalls)

        vm.onApiKeyChange("lftsk_valid_key_123")
        assertNull(vm.uiState.value.apiKeyError)
    }

    @Test
    fun connectWithValidApiKey_savesKeySchedulesWorkAndCompletes() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onApiKeyChange("  lftsk_live_key_123  ")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, connectCalls)
        assertEquals("lftsk_live_key_123", lastKey)
        assertEquals(1, syncCalls)
        assertEquals(1, scheduleCalls)
        assertTrue(state.completed)
        assertFalse(state.isSubmitting)
        assertEquals("", state.apiKey)
        assertNull(state.errorMessage)
        assertNull(state.apiKeyError)
    }

    @Test
    fun connectFailure_surfacesErrorAndDoesNotSchedule() = runTest(dispatcher) {
        connectError = IllegalStateException("şifreleme hatası")
        val vm = viewModel()
        vm.onApiKeyChange("lftsk_key")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, connectCalls)
        assertEquals(0, scheduleCalls)
        assertEquals(0, syncCalls)
        assertFalse(state.completed)
        assertFalse(state.isSubmitting)
        assertEquals("şifreleme hatası", state.errorMessage)
    }

    @Test
    fun startDemoMode_loadsDemoSchedulesAndCompletes() = runTest(dispatcher) {
        val vm = viewModel()
        vm.startDemoMode()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, demoCalls)
        assertEquals(1, scheduleCalls)
        assertTrue(state.completed)
        assertFalse(state.isSubmitting)
        assertNull(state.errorMessage)
    }

    @Test
    fun startDemoModeFailure_surfacesErrorAndDoesNotSchedule() = runTest(dispatcher) {
        demoError = IllegalStateException("demo verisi yüklenemedi")
        val vm = viewModel()
        vm.startDemoMode()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, demoCalls)
        assertEquals(0, scheduleCalls)
        assertFalse(state.completed)
        assertEquals("demo verisi yüklenemedi", state.errorMessage)
        assertEquals(0, syncCalls)
    }

    @Test
    fun connectWithApiKey_syncFailureStillCompletesOnboarding() = runTest(dispatcher) {
        syncError = "Ağ bağlantısı yok"
        val vm = viewModel()
        vm.onApiKeyChange("lftsk_live_key_123")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, connectCalls)
        assertEquals(1, syncCalls)
        assertEquals(1, scheduleCalls)
        assertTrue(state.completed)
        assertFalse(state.isSubmitting)
        assertEquals("", state.apiKey)
    }
}

package com.fatiguelab.app.ui.screens.settings

import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.navigation.ModuleVisibility
import com.fatiguelab.app.domain.navigation.ModuleVisibilityPreferences
import com.fatiguelab.app.domain.settings.ProfileInput
import com.fatiguelab.app.domain.settings.ProfileValidator
import com.fatiguelab.app.domain.settings.TrainingThresholds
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
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeSettingsBackend {
        var preferences = AppPreferences()
        var tokenPresent = false
        var syncError: String? = null
        val savedKeys = mutableListOf<String>()
        val savedProfiles = mutableListOf<ProfileInput>()
        val savedThresholds = mutableListOf<Pair<Int, Int>>()
        val savedVisibilities = mutableListOf<ModuleVisibilityPreferences>()
        var demoCalls = 0
        var syncCalls = 0
        var scheduleCalls = 0
        var notifyCalls = 0
        var failLoad = false

        fun loadState(): SettingsLoadState {
            if (failLoad) throw IllegalStateException("ayar yüklenemedi")
            return SettingsLoadState(preferences = preferences, tokenPresent = tokenPresent)
        }

        fun saveApiKey(key: String) {
            savedKeys.add(key)
            tokenPresent = true
            preferences = preferences.copy(demoModeEnabled = false, onboardingCompleted = true)
        }

        fun useDemoMode() {
            demoCalls++
            preferences = preferences.copy(demoModeEnabled = true, onboardingCompleted = true)
        }

        fun setProfile(profile: ProfileInput) {
            savedProfiles.add(profile)
            preferences = preferences.copy(
                profileSex = profile.sex,
                profileAge = ProfileValidator.clampAge(profile.age),
                profileBodyWeightKg = ProfileValidator.clampBodyWeight(profile.bodyWeightKg),
            )
        }

        fun setThresholds(mev: Int, mrv: Int) {
            savedThresholds.add(mev to mrv)
            val safe = TrainingThresholds.sanitize(mev, mrv)
            preferences = preferences.copy(mev = safe.mev, mrv = safe.mrv)
        }

        fun setModuleVisibility(visibility: ModuleVisibilityPreferences) {
            savedVisibilities.add(visibility)
            preferences = preferences.copy(
                racesVisibility = visibility.races,
                hiitVisibility = visibility.hiit,
            )
        }
    }

    private fun viewModel(backend: FakeSettingsBackend) = SettingsViewModel(
        loadState = { backend.loadState() },
        saveApiKey = { backend.saveApiKey(it) },
        useDemoMode = { backend.useDemoMode() },
        setProfile = { backend.setProfile(it) },
        setThresholds = { mev, mrv -> backend.setThresholds(mev, mrv) },
        setModuleVisibility = { backend.setModuleVisibility(it) },
        performSync = {
            backend.syncCalls++
            backend.syncError
        },
        scheduleWork = { backend.scheduleCalls++ },
        notifyDataChanged = { backend.notifyCalls++ },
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
    fun init_loadsPreferencesAndTokenPresence() = runTest(dispatcher) {
        val backend = FakeSettingsBackend().apply {
            tokenPresent = true
            preferences = AppPreferences(
                demoModeEnabled = true,
                profileSex = Sex.FEMALE,
                profileAge = 28,
                profileBodyWeightKg = 62.5,
                mev = 12,
                mrv = 22,
                racesVisibility = ModuleVisibility.SHOW,
                hiitVisibility = ModuleVisibility.HIDE,
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.tokenPresent)
        assertTrue(state.isDemoMode)
        assertEquals("Demo Modu", state.dataSourceLabel)
        assertEquals(Sex.FEMALE, state.profileSex)
        assertEquals("28", state.profileAge)
        assertEquals("62,5", state.profileWeightKg)
        assertEquals("12", state.mevText)
        assertEquals("22", state.mrvText)
        assertEquals(ModuleVisibility.SHOW, state.preferences.racesVisibility)
        assertEquals(ModuleVisibility.HIDE, state.preferences.hiitVisibility)
    }

    @Test
    fun connectWithInvalidApiKey_showsFieldErrorWithoutSavingOrRescheduling() = runTest(dispatcher) {
        val backend = FakeSettingsBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()
        vm.onApiKeyChange("invalid_key")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNotNull(state.apiKeyError)
        assertTrue(state.apiKeyError!!.contains("lftsk_"))
        assertTrue(backend.savedKeys.isEmpty())
        assertEquals(0, backend.scheduleCalls)
        assertEquals(0, backend.syncCalls)
    }

    @Test
    fun connectWithValidApiKey_savesEncryptedKeyReschedulesWorkAndSyncs() = runTest(dispatcher) {
        val backend = FakeSettingsBackend().apply { preferences = AppPreferences(demoModeEnabled = true) }
        val vm = viewModel(backend)
        advanceUntilIdle()
        vm.onApiKeyChange("  lftsk_valid_key_123  ")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(listOf("lftsk_valid_key_123"), backend.savedKeys)
        assertEquals(1, backend.scheduleCalls)
        assertEquals(1, backend.syncCalls)
        assertFalse(state.isBusy)
        assertEquals("", state.apiKeyInput)
        assertNull(state.apiKeyError)
        assertNull(state.errorMessage)
        assertNotNull(state.statusMessage)
        assertTrue(state.statusMessage!!.contains("kaydedildi"))
        assertTrue(state.tokenPresent)
        assertFalse(state.isDemoMode)
        assertEquals("Liftosaur API", state.dataSourceLabel)
    }

    @Test
    fun connectWithApiKey_whenSyncFails_stillSavesAndReportsSyncError() = runTest(dispatcher) {
        val backend = FakeSettingsBackend().apply { syncError = "Ağ bağlantısı yok" }
        val vm = viewModel(backend)
        advanceUntilIdle()
        vm.onApiKeyChange("lftsk_valid_key_123")
        vm.connectWithApiKey()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, backend.savedKeys.size)
        assertEquals(1, backend.scheduleCalls)
        assertEquals("Ağ bağlantısı yok", state.errorMessage)
        assertTrue(state.statusMessage!!.contains("senkronizasyon başarısız"))
        assertTrue(state.tokenPresent)
    }

    @Test
    fun startDemoMode_reseedsDemoDataAndReschedulesWork() = runTest(dispatcher) {
        val backend = FakeSettingsBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.startDemoMode()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(1, backend.demoCalls)
        assertEquals(1, backend.scheduleCalls)
        assertTrue(state.isDemoMode)
        assertEquals("Demo Modu", state.dataSourceLabel)
        assertTrue(state.statusMessage!!.contains("Demo Modu"))
        assertFalse(state.isBusy)
    }

    @Test
    fun saveProfile_validatesInputAndPersistsValidProfile() = runTest(dispatcher) {
        val backend = FakeSettingsBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.onProfileSexChange(Sex.MALE)
        vm.onProfileAgeChange("12")
        vm.onProfileWeightChange("80")
        vm.saveProfile()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage!!.contains("13"))
        assertTrue(backend.savedProfiles.isEmpty())

        vm.onProfileAgeChange("35")
        vm.onProfileWeightChange("82,5")
        vm.saveProfile()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertNull(state.errorMessage)
        assertEquals(listOf(ProfileInput(Sex.MALE, 35, 82.5)), backend.savedProfiles)
        assertEquals("Profil kaydedildi.", state.statusMessage)
        assertEquals("35", state.profileAge)
        assertEquals("82,5", state.profileWeightKg)
        assertEquals(0, backend.scheduleCalls)
        assertEquals(1, backend.notifyCalls)
    }

    @Test
    fun thresholds_validateSafeBoundsPersistAndReset() = runTest(dispatcher) {
        val backend = FakeSettingsBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.onMevChange("20")
        vm.onMrvChange("20")
        vm.saveThresholds()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage!!.contains("büyük"))
        assertTrue(backend.savedThresholds.isEmpty())

        vm.onMevChange("50")
        vm.onMrvChange("20")
        vm.saveThresholds()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage!!.contains("MEV"))
        assertTrue(backend.savedThresholds.isEmpty())

        vm.onMevChange("12")
        vm.onMrvChange("24")
        vm.saveThresholds()
        advanceUntilIdle()
        var state = vm.uiState.value
        assertNull(state.errorMessage)
        assertEquals(listOf(12 to 24), backend.savedThresholds)
        assertEquals("12", state.mevText)
        assertEquals("24", state.mrvText)
        assertNotNull(state.statusMessage)
        assertEquals(1, backend.notifyCalls)

        vm.resetThresholds()
        state = vm.uiState.value
        assertEquals("10", state.mevText)
        assertEquals("20", state.mrvText)
    }

    @Test
    fun moduleVisibility_updatesImmediatelyAndPersistsRacesAndHiit() = runTest(dispatcher) {
        val backend = FakeSettingsBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.setRacesVisibility(ModuleVisibility.HIDE)
        assertEquals(ModuleVisibility.HIDE, vm.uiState.value.preferences.racesVisibility)
        assertEquals(ModuleVisibility.AUTO, vm.uiState.value.preferences.hiitVisibility)
        advanceUntilIdle()
        assertEquals(
            listOf(ModuleVisibilityPreferences(ModuleVisibility.HIDE, ModuleVisibility.AUTO)),
            backend.savedVisibilities,
        )

        vm.setHiitVisibility(ModuleVisibility.SHOW)
        advanceUntilIdle()
        assertEquals(
            ModuleVisibilityPreferences(ModuleVisibility.HIDE, ModuleVisibility.SHOW),
            backend.savedVisibilities.last(),
        )
        assertEquals(ModuleVisibility.SHOW, vm.uiState.value.preferences.hiitVisibility)
        assertEquals(2, backend.notifyCalls)
        assertEquals(0, backend.scheduleCalls)
    }

    @Test
    fun syncNow_reportsSuccessFailureAndBusyState() = runTest(dispatcher) {
        val backend = FakeSettingsBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.syncNow()
        advanceUntilIdle()
        assertEquals(1, backend.syncCalls)
        assertFalse(vm.uiState.value.isSyncing)
        assertEquals("Senkronizasyon tamamlandı.", vm.uiState.value.statusMessage)
        assertNull(vm.uiState.value.errorMessage)

        backend.syncError = "API anahtarı geçersiz"
        vm.syncNow()
        advanceUntilIdle()
        assertEquals(2, backend.syncCalls)
        assertEquals("API anahtarı geçersiz", vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.statusMessage)
    }

    @Test
    fun loadFailure_setsErrorAndKeepsDefaults() = runTest(dispatcher) {
        val backend = FakeSettingsBackend().apply { failLoad = true }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals("ayar yüklenemedi", state.errorMessage)
        assertEquals(10, state.preferences.mev)
        assertEquals(20, state.preferences.mrv)
        assertEquals("10", state.mevText)
        assertEquals("20", state.mrvText)
    }
}

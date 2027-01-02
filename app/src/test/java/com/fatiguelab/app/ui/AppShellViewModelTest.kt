package com.fatiguelab.app.ui

import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.navigation.DrawerCategory
import com.fatiguelab.app.domain.navigation.FatigueLabScreen
import com.fatiguelab.app.domain.navigation.ModuleRecordFlags
import com.fatiguelab.app.domain.navigation.ModuleVisibility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun onboardingGate_followsPreferencesAndTokenState() = runTest(dispatcher) {
        val flow = MutableStateFlow(AppPreferences(onboardingCompleted = false))
        val vm = AppShellViewModel(
            preferencesFlow = flow,
            loadModuleRecords = { ModuleRecordFlags.NONE },
            hasToken = { true },
        )
        advanceUntilIdle()
        var state = vm.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.needsOnboarding)
        assertTrue(state.tokenPresent)
        assertFalse(state.preferences.demoModeEnabled)

        flow.value = AppPreferences(onboardingCompleted = true, demoModeEnabled = true)
        advanceUntilIdle()
        state = vm.uiState.value
        assertFalse(state.needsOnboarding)
        assertTrue(state.preferences.demoModeEnabled)
    }

    @Test
    fun preferencesChange_recomputesDrawerVisibility() = runTest(dispatcher) {
        val flow = MutableStateFlow(AppPreferences(onboardingCompleted = true))
        val vm = AppShellViewModel(
            preferencesFlow = flow,
            loadModuleRecords = { ModuleRecordFlags.NONE },
            hasToken = { false },
        )
        advanceUntilIdle()
        var content = vm.uiState.value.drawerContent
        assertEquals(2, content.sections.size)
        assertFalse(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.RACES })
        assertFalse(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.HIIT })

        flow.value = AppPreferences(
            onboardingCompleted = true,
            racesVisibility = ModuleVisibility.SHOW,
            hiitVisibility = ModuleVisibility.AUTO,
        )
        advanceUntilIdle()
        content = vm.uiState.value.drawerContent
        assertTrue(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.RACES })
        assertFalse(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.HIIT })
        assertFalse(content.sections.any { it.category == DrawerCategory.CONDITIONING })
    }

    @Test
    fun refreshModuleRecords_addsAutoModulesWhenRecordsAppear() = runTest(dispatcher) {
        var records = ModuleRecordFlags.NONE
        var recordLoads = 0
        val flow = MutableStateFlow(AppPreferences(onboardingCompleted = true))
        val vm = AppShellViewModel(
            preferencesFlow = flow,
            loadModuleRecords = {
                recordLoads++
                records
            },
            hasToken = { false },
        )
        advanceUntilIdle()
        assertEquals(1, recordLoads)
        assertFalse(
            vm.uiState.value.drawerContent.sections.flatMap { it.screens }
                .any { it == FatigueLabScreen.HIIT },
        )

        records = ModuleRecordFlags(hasRaces = false, hasHiit = true)
        vm.refreshModuleRecords()
        advanceUntilIdle()
        assertEquals(2, recordLoads)
        val content = vm.uiState.value.drawerContent
        assertTrue(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.HIIT })
        assertTrue(content.sections.any { it.category == DrawerCategory.CONDITIONING })
    }

    @Test
    fun failingDependencies_fallBackToSafeDefaults() = runTest(dispatcher) {
        val flow = MutableStateFlow(AppPreferences(onboardingCompleted = true))
        val vm = AppShellViewModel(
            preferencesFlow = flow,
            loadModuleRecords = { throw IllegalStateException("db yok") },
            hasToken = { throw IllegalStateException("datastore yok") },
        )
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.tokenPresent)
        assertEquals(ModuleRecordFlags.NONE, state.moduleRecords)
        assertFalse(state.needsOnboarding)
    }

    @Test
    fun dataRevisionChange_reloadsModuleRecordsAndUpdatesDrawerImmediately() = runTest(dispatcher) {
        var records = ModuleRecordFlags.NONE
        var recordLoads = 0
        val revision = MutableStateFlow(0)
        val flow = MutableStateFlow(AppPreferences(onboardingCompleted = true))
        val vm = AppShellViewModel(
            preferencesFlow = flow,
            loadModuleRecords = {
                recordLoads++
                records
            },
            hasToken = { false },
            dataRevisionFlow = revision,
        )
        advanceUntilIdle()
        assertEquals(1, recordLoads)
        assertFalse(
            vm.uiState.value.drawerContent.sections.flatMap { it.screens }
                .any { it == FatigueLabScreen.RACES },
        )

        records = ModuleRecordFlags(hasRaces = true, hasHiit = true)
        revision.value = 1
        advanceUntilIdle()
        assertEquals(2, recordLoads)
        val content = vm.uiState.value.drawerContent
        assertTrue(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.RACES })
        assertTrue(content.sections.flatMap { it.screens }.any { it == FatigueLabScreen.HIIT })

        records = ModuleRecordFlags.NONE
        revision.value = 2
        advanceUntilIdle()
        assertEquals(3, recordLoads)
        val afterDelete = vm.uiState.value.drawerContent
        assertFalse(afterDelete.sections.flatMap { it.screens }.any { it == FatigueLabScreen.RACES })
        assertFalse(afterDelete.sections.any { it.category == DrawerCategory.CONDITIONING })
    }
}

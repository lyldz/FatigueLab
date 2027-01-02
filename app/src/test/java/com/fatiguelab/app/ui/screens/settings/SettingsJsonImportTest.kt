package com.fatiguelab.app.ui.screens.settings

import com.fatiguelab.app.data.importer.LiftosaurImportResult
import com.fatiguelab.app.data.security.AppPreferences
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsJsonImportTest {

    private val dispatcher = StandardTestDispatcher()

    private fun viewModel(
        importJson: suspend (String) -> LiftosaurImportResult,
        afterImport: suspend (LiftosaurImportResult.Success) -> Unit = {},
    ) = SettingsViewModel(
        loadState = {
            SettingsLoadState(
                preferences = AppPreferences(onboardingCompleted = true, demoModeEnabled = true),
                tokenPresent = false,
            )
        },
        saveApiKey = {},
        useDemoMode = {},
        setProfile = {},
        setThresholds = { _, _ -> },
        setModuleVisibility = {},
        importJson = importJson,
        afterImport = afterImport,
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
    fun successfulImport_showsSummaryAndRunsPostImportRefresh() = runTest(dispatcher) {
        val success = LiftosaurImportResult.Success(
            addedSessions = 3,
            skippedDuplicates = 1,
            addedSets = 12,
            message = "3 yeni antrenman eklendi, 1 mükerrer atlandı",
        )
        val afterResults = mutableListOf<LiftosaurImportResult.Success>()
        var receivedContent: String? = null
        val vm = viewModel(
            importJson = { content ->
                receivedContent = content
                success
            },
            afterImport = { afterResults += it },
        )
        advanceUntilIdle()

        vm.importLiftosaurJson("""{"history":[]}""")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals("""{"history":[]}""", receivedContent)
        assertEquals(listOf(success), afterResults)
        assertFalse(state.isImporting)
        assertNull(state.errorMessage)
        assertEquals("3 yeni antrenman eklendi, 1 mükerrer atlandı", state.statusMessage)
    }

    @Test
    fun failedImport_surfacesTurkishErrorWithoutPostRefresh() = runTest(dispatcher) {
        val afterResults = mutableListOf<LiftosaurImportResult.Success>()
        val vm = viewModel(
            importJson = {
                LiftosaurImportResult.Failure("Geçersiz JSON dosyası. Dosyanın bozuk olmadığından emin olup tekrar deneyin.")
            },
            afterImport = { afterResults += it },
        )
        advanceUntilIdle()

        vm.importLiftosaurJson("{bozuk")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isImporting)
        assertNull(state.statusMessage)
        assertTrue(state.errorMessage!!.contains("Geçersiz JSON"))
        assertTrue(afterResults.isEmpty())
    }

    @Test
    fun thrownImportError_isReportedSafely() = runTest(dispatcher) {
        val vm = viewModel(importJson = { throw IllegalStateException("io hatası") })
        advanceUntilIdle()
        vm.importLiftosaurJson("{}")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isImporting)
        assertEquals("io hatası", state.errorMessage)
    }

    @Test
    fun fileReadError_isShownAndClearsBusyFlags() = runTest(dispatcher) {
        val vm = viewModel(importJson = { LiftosaurImportResult.Failure("beklenmez") })
        advanceUntilIdle()
        vm.onImportFileError("Dosya çok büyük (en fazla 10 MB desteklenir).")
        val state = vm.uiState.value
        assertFalse(state.isImporting)
        assertNull(state.statusMessage)
        assertEquals("Dosya çok büyük (en fazla 10 MB desteklenir).", state.errorMessage)
    }
}

package com.fatiguelab.app.ui.screens.onboarding

import com.fatiguelab.app.data.importer.LiftosaurImportResult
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
class OnboardingJsonImportTest {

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
    fun successfulJsonImport_completesOnboardingAndSchedulesLocalWork() = runTest(dispatcher) {
        var afterCalls = 0
        var scheduleCalls = 0
        var received: String? = null
        val vm = OnboardingViewModel(
            activateApiKey = {},
            activateDemoMode = {},
            scheduleWork = { scheduleCalls++ },
            importJson = { content ->
                received = content
                LiftosaurImportResult.Success(2, 0, 8, "2 yeni antrenman eklendi, 0 mükerrer atlandı")
            },
            afterJsonImport = { afterCalls++ },
        )

        vm.importLiftosaurJson("""{"history":[]}""")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals("""{"history":[]}""", received)
        assertEquals(1, afterCalls)
        assertEquals(1, scheduleCalls)
        assertTrue(state.completed)
        assertFalse(state.isSubmitting)
        assertFalse(state.isImporting)
        assertNull(state.errorMessage)
    }

    @Test
    fun failedJsonImport_keepsOnboardingIncompleteAndSurfaceTurkishError() = runTest(dispatcher) {
        var afterCalls = 0
        var scheduleCalls = 0
        val vm = OnboardingViewModel(
            activateApiKey = {},
            activateDemoMode = {},
            scheduleWork = { scheduleCalls++ },
            importJson = { LiftosaurImportResult.Failure("Dosyada içe aktarılacak antrenman kaydı bulunamadı.") },
            afterJsonImport = { afterCalls++ },
        )
        vm.importLiftosaurJson("[]")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(0, afterCalls)
        assertEquals(0, scheduleCalls)
        assertFalse(state.completed)
        assertFalse(state.isSubmitting)
        assertFalse(state.isImporting)
        assertEquals("Dosyada içe aktarılacak antrenman kaydı bulunamadı.", state.errorMessage)
    }

    @Test
    fun thrownPostImportError_doesNotCompleteOnboarding() = runTest(dispatcher) {
        val vm = OnboardingViewModel(
            activateApiKey = {},
            activateDemoMode = {},
            scheduleWork = {},
            importJson = { LiftosaurImportResult.Success(1, 0, 1, "1 yeni antrenman eklendi, 0 mükerrer atlandı") },
            afterJsonImport = { throw IllegalStateException("önbellek yazılamadı") },
        )
        vm.importLiftosaurJson("{}")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.completed)
        assertFalse(state.isImporting)
        assertEquals("önbellek yazılamadı", state.errorMessage)
    }

    @Test
    fun fileReadError_isShownWithoutSubmitting() = runTest(dispatcher) {
        val vm = OnboardingViewModel(
            activateApiKey = {},
            activateDemoMode = {},
        )
        vm.onImportFileError("Seçilen dosyaya erişim izni verilmedi. Lütfen dosyayı yeniden seçin.")
        val state = vm.uiState.value
        assertFalse(state.isSubmitting)
        assertFalse(state.isImporting)
        assertEquals(
            "Seçilen dosyaya erişim izni verilmedi. Lütfen dosyayı yeniden seçin.",
            state.errorMessage,
        )
    }
}

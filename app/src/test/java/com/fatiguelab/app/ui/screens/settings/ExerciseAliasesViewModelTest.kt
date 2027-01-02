package com.fatiguelab.app.ui.screens.settings

import com.fatiguelab.app.domain.aliases.AliasLinkError
import com.fatiguelab.app.domain.aliases.AliasLinkResult
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.aliases.ExerciseAliases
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
class ExerciseAliasesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val originalNames = listOf("Bench Press", "Pull Up", "Pull-Up")

    private class FakeAliasBackend(
        var names: List<String> = listOf("Bench Press", "Pull Up", "Pull-Up"),
        var stored: List<ExerciseAlias> = emptyList(),
    ) {
        var addCalls = 0
        var undoCalls = 0
        var failLoad = false
        var failAdd = false
        var forcedFailure: AliasLinkError? = null

        suspend fun load() = ExerciseAliasesLoadInput(names = names, aliases = stored)

        suspend fun add(alias: String, canonical: String): AliasLinkResult {
            addCalls++
            if (failAdd) throw IllegalStateException("disk hatası")
            forcedFailure?.let { return AliasLinkResult.Failure(it) }
            val result = ExerciseAliases.linkAlias(stored, alias, canonical)
            if (result is AliasLinkResult.Success) stored = result.aliases
            return result
        }

        suspend fun undo(alias: String): List<ExerciseAlias> {
            undoCalls++
            stored = ExerciseAliases.undoAlias(stored, alias)
            return stored
        }
    }

    private fun viewModel(backend: FakeAliasBackend) = ExerciseAliasesViewModel(
        loadInput = {
            if (backend.failLoad) throw IllegalStateException("adlar yüklenemedi")
            backend.load()
        },
        addAlias = { alias, canonical -> backend.add(alias, canonical) },
        undoAlias = { alias -> backend.undo(alias) },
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
    fun init_loadsNamesAliasesAndNfcSuggestions() = runTest(dispatcher) {
        val backend = FakeAliasBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(originalNames, state.names)
        assertTrue(state.aliases.isEmpty())
        assertEquals(1, state.suggestions.size)
        assertEquals("Pull-Up", state.suggestions.single().aliasName)
        assertEquals("Pull Up", state.suggestions.single().canonicalName)
    }

    @Test
    fun selectAliasAndCanonical_areMutuallyExclusiveAndLinkSelectedValidates() = runTest(dispatcher) {
        val backend = FakeAliasBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.linkSelected()
        assertEquals(0, backend.addCalls)
        assertNotNull(vm.uiState.value.errorMessage)

        vm.selectAlias("Pull-Up")
        assertEquals("Pull-Up", vm.uiState.value.selectedAlias)
        assertNull(vm.uiState.value.selectedCanonical)
        vm.selectCanonical("Pull Up")
        assertEquals("Pull Up", vm.uiState.value.selectedCanonical)
        assertEquals("Pull-Up", vm.uiState.value.selectedAlias)

        vm.linkSelected()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(1, backend.addCalls)
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), state.aliases)
        assertNull(state.selectedAlias)
        assertNull(state.selectedCanonical)
        assertNull(state.errorMessage)
        assertNotNull(state.statusMessage)
        assertEquals(originalNames, state.names)
        assertEquals("Orijinal antrenman adları korunmalı", originalNames, backend.names)
    }

    @Test
    fun linkFromSuggestion_undoesPersistentlyAndRestoresSuggestions() = runTest(dispatcher) {
        val backend = FakeAliasBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.link("Pull-Up", "Pull Up")
        advanceUntilIdle()
        assertEquals(1, backend.addCalls)
        assertTrue(vm.uiState.value.suggestions.isEmpty())
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), vm.uiState.value.aliases)

        vm.undo("Pull-Up")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(1, backend.undoCalls)
        assertTrue(state.aliases.isEmpty())
        assertEquals(1, state.suggestions.size)
        assertTrue(state.statusMessage!!.contains("geri alındı"))
    }

    @Test
    fun invalidLink_setsErrorWithoutCallingBackend() = runTest(dispatcher) {
        val backend = FakeAliasBackend(stored = listOf(ExerciseAlias("Pull-Up", "Pull Up")))
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.link("Café", "Cafe\u0301")
        advanceUntilIdle()
        assertEquals(0, backend.addCalls)
        assertEquals(AliasLinkError.SAME_NAME.messageTr, vm.uiState.value.errorMessage)

        vm.link("Pull-Up", "Other")
        advanceUntilIdle()
        assertEquals(0, backend.addCalls)
        assertEquals(AliasLinkError.ALIAS_ALREADY_LINKED.messageTr, vm.uiState.value.errorMessage)
    }

    @Test
    fun backendFailureAndLoadFailure_surfaceErrors() = runTest(dispatcher) {
        val addBackend = FakeAliasBackend().apply { failAdd = true }
        val addVm = viewModel(addBackend)
        advanceUntilIdle()
        addVm.link("Pull-Up", "Pull Up")
        advanceUntilIdle()
        assertEquals("disk hatası", addVm.uiState.value.errorMessage)
        assertFalse(addVm.uiState.value.isBusy)

        val failureBackend = FakeAliasBackend().apply {
            forcedFailure = AliasLinkError.CANONICAL_ALREADY_LINKED
        }
        val failureVm = viewModel(failureBackend)
        advanceUntilIdle()
        failureVm.link("Pull-Up", "Pull Up")
        advanceUntilIdle()
        assertEquals(
            AliasLinkError.CANONICAL_ALREADY_LINKED.messageTr,
            failureVm.uiState.value.errorMessage,
        )

        val loadBackend = FakeAliasBackend().apply { failLoad = true }
        val loadVm = viewModel(loadBackend)
        advanceUntilIdle()
        assertFalse(loadVm.uiState.value.isLoading)
        assertEquals("adlar yüklenemedi", loadVm.uiState.value.errorMessage)
    }
}

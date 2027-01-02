package com.fatiguelab.app.ui.screens.races

import com.fatiguelab.app.data.local.RaceRecordEntity
import com.fatiguelab.app.domain.conditioning.ConditioningDate
import com.fatiguelab.app.domain.conditioning.RaceCategory
import com.fatiguelab.app.domain.conditioning.RaceFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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
class RacesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val now = ConditioningDate.parseToEpochMillis("2026-06-15")!! + 15 * 3_600_000L

    private class FakeBackend {
        val records = MutableStateFlow<List<RaceRecordEntity>>(emptyList())
        var nextId = 1L
        val inserted = mutableListOf<RaceRecordEntity>()
        val updated = mutableListOf<RaceRecordEntity>()
        val deleted = mutableListOf<RaceRecordEntity>()
        var notifyCount = 0
        var failInsert: Throwable? = null
        var failUpdate: Throwable? = null
        var failDelete: Throwable? = null

        fun insert(entity: RaceRecordEntity): Long {
            failInsert?.let { throw it }
            val assigned = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            inserted += assigned
            records.value = records.value.filterNot { it.id == assigned.id } + assigned
            return assigned.id
        }

        fun update(entity: RaceRecordEntity) {
            failUpdate?.let { throw it }
            updated += entity
            records.value = records.value.map { if (it.id == entity.id) entity else it }
        }

        fun delete(entity: RaceRecordEntity) {
            failDelete?.let { throw it }
            deleted += entity
            records.value = records.value.filterNot { it.id == entity.id }
        }

        fun seed(vararg entities: RaceRecordEntity) {
            records.value = entities.toList()
            nextId = (entities.maxOfOrNull { it.id } ?: 0L) + 1L
        }
    }

    private fun viewModel(backend: FakeBackend) = RacesViewModel(
        observeRecords = backend.records,
        insertRecord = { backend.insert(it) },
        updateRecord = { backend.update(it) },
        deleteRecord = { backend.delete(it) },
        notifyDataChanged = { backend.notifyCount++ },
        clock = { now },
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
    fun emptyDatabase_exposesEmptyStateAndZeroSummary() = runTest(dispatcher) {
        val backend = FakeBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.records.isEmpty())
        assertTrue(state.visibleRecords.isEmpty())
        assertEquals(0, state.summary.total)
        assertEquals(0, state.summary.upcoming)
        assertEquals(0, state.summary.completed)
        assertNull(state.errorMessage)
    }

    @Test
    fun addValidation_rejectsBlankTitleAndInvalidDateWithoutWriting() = runTest(dispatcher) {
        val backend = FakeBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.openCreateForm()
        assertEquals("15.06.2026", vm.uiState.value.form.dateText)
        vm.onTitleChange("   ")
        vm.saveForm()
        advanceUntilIdle()
        var state = vm.uiState.value
        assertNotNull(state.formError)
        assertTrue(state.formError!!.contains("başlı", ignoreCase = true))
        assertTrue(backend.inserted.isEmpty())
        assertTrue(state.isEditorOpen)

        vm.onTitleChange("Bölgesel Powerlifting")
        vm.onDateChange("31.02.2026")
        vm.saveForm()
        advanceUntilIdle()
        state = vm.uiState.value
        assertTrue(state.formError!!.contains("tarih", ignoreCase = true))
        assertTrue(backend.inserted.isEmpty())
        assertEquals(0, backend.notifyCount)
    }

    @Test
    fun addValidRecord_persistsTrimsFieldsUpdatesSummaryAndNotifiesDrawer() = runTest(dispatcher) {
        val backend = FakeBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.openCreateForm()
        vm.onTitleChange("  Bölgesel Powerlifting ")
        vm.onCategoryChange(RaceCategory.POWERLIFTING)
        vm.onDateChange("20.07.2026")
        vm.onLocationChange(" Ankara ")
        vm.onResultChange("  ")
        vm.onNotesChange(" ilk müsabaka ")
        vm.onCompletedChange(false)
        vm.saveForm()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.formError)
        assertNull(state.errorMessage)
        assertEquals("Yarış kaydı eklendi.", state.statusMessage)
        assertFalse(state.isEditorOpen)
        assertNull(state.editingId)
        assertEquals(1, backend.inserted.size)
        assertEquals(1, backend.notifyCount)

        val saved = backend.records.value.single()
        assertEquals("Bölgesel Powerlifting", saved.title)
        assertEquals("Powerlifting", saved.category)
        assertEquals(ConditioningDate.parseToEpochMillis("2026-07-20"), saved.dateEpochMillis)
        assertEquals("Ankara", saved.location)
        assertNull(saved.resultText)
        assertEquals("ilk müsabaka", saved.notes)
        assertFalse(saved.isCompleted)

        assertEquals(1, state.records.size)
        assertEquals(1, state.summary.total)
        assertEquals(1, state.summary.upcoming)
        assertEquals(0, state.summary.completed)
        assertEquals("Bölgesel Powerlifting", state.visibleRecords.single().title)
        assertEquals(RaceCategory.POWERLIFTING, state.visibleRecords.single().category)
    }

    @Test
    fun editRecord_prefillsFormUpdatesExistingRowAndCompletedSummary() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                RaceRecordEntity(
                    id = 7,
                    title = "İstanbul Maratonu",
                    category = "Koşu",
                    dateEpochMillis = ConditioningDate.parseToEpochMillis("2026-11-01")!!,
                    location = "İstanbul",
                    resultText = null,
                    notes = "hazırlık",
                    isCompleted = false,
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val record = vm.uiState.value.records.single()

        vm.openEditForm(record)
        var state = vm.uiState.value
        assertTrue(state.isEditorOpen)
        assertEquals(7L, state.editingId)
        assertEquals("İstanbul Maratonu", state.form.title)
        assertEquals(RaceCategory.RUNNING, state.form.category)
        assertEquals("01.11.2026", state.form.dateText)
        assertEquals("İstanbul", state.form.location)
        assertEquals("hazırlık", state.form.notes)
        assertFalse(state.form.isCompleted)

        vm.onTitleChange("İstanbul Maratonu 42K")
        vm.onCategoryChange(RaceCategory.RUNNING)
        vm.onDateChange("02.11.2026")
        vm.onResultChange("3:45:10")
        vm.onCompletedChange(true)
        vm.saveForm()
        advanceUntilIdle()

        state = vm.uiState.value
        assertEquals("Yarış kaydı güncellendi.", state.statusMessage)
        assertFalse(state.isEditorOpen)
        assertEquals(1, backend.updated.size)
        assertEquals(7L, backend.updated.single().id)
        assertEquals("İstanbul Maratonu 42K", backend.updated.single().title)
        assertEquals("Koşu", backend.updated.single().category)
        assertEquals(ConditioningDate.parseToEpochMillis("2026-11-02"), backend.updated.single().dateEpochMillis)
        assertEquals("3:45:10", backend.updated.single().resultText)
        assertTrue(backend.updated.single().isCompleted)
        assertEquals(1, backend.notifyCount)
        assertEquals(1, state.summary.completed)
        assertEquals(0, state.summary.upcoming)
        assertEquals("İstanbul Maratonu 42K", state.visibleRecords.single().title)
    }

    @Test
    fun deleteRequiresConfirmationAndUpdatesListAndDrawer() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                RaceRecordEntity(
                    id = 1,
                    title = "CrossFit Open",
                    category = "CrossFit",
                    dateEpochMillis = ConditioningDate.parseToEpochMillis("2026-07-01")!!,
                    isCompleted = true,
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val target = vm.uiState.value.records.single()

        vm.requestDelete(target)
        assertEquals(target, vm.uiState.value.pendingDelete)
        vm.cancelDelete()
        assertNull(vm.uiState.value.pendingDelete)
        advanceUntilIdle()
        assertTrue(backend.deleted.isEmpty())
        assertEquals(1, vm.uiState.value.records.size)

        vm.requestDelete(target)
        vm.confirmDelete()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertNull(state.pendingDelete)
        assertEquals("Yarış kaydı silindi.", state.statusMessage)
        assertEquals(1, backend.deleted.size)
        assertEquals(1, backend.notifyCount)
        assertTrue(state.records.isEmpty())
        assertEquals(0, state.summary.total)
    }

    @Test
    fun filterShowsAllUpcomingOrCompletedWhileSummaryStaysGlobal() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                RaceRecordEntity(1, "Tamamlanan", "Powerlifting", 100L, isCompleted = true),
                RaceRecordEntity(2, "Yaklaşan A", "Koşu", 300L, isCompleted = false),
                RaceRecordEntity(3, "Yaklaşan B", "Triatlon", 200L, isCompleted = false),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.summary.total)
        assertEquals(2, vm.uiState.value.summary.upcoming)
        assertEquals(1, vm.uiState.value.summary.completed)
        assertEquals(listOf(2L, 3L, 1L), vm.uiState.value.visibleRecords.map { it.id })

        vm.selectFilter(RaceFilter.UPCOMING)
        assertEquals(listOf(2L, 3L), vm.uiState.value.visibleRecords.map { it.id })
        assertEquals(3, vm.uiState.value.summary.total)

        vm.selectFilter(RaceFilter.COMPLETED)
        assertEquals(listOf(1L), vm.uiState.value.visibleRecords.map { it.id })

        vm.selectFilter(RaceFilter.ALL)
        assertEquals(3, vm.uiState.value.visibleRecords.size)
    }

    @Test
    fun writeFailures_surfaceTurkishErrorsWithoutLosingEditorOrCrashing() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                RaceRecordEntity(1, "Eski", "Diğer", 100L, isCompleted = true),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()

        backend.failInsert = IllegalStateException("disk dolu")
        vm.openCreateForm()
        vm.onTitleChange("Yeni")
        vm.onDateChange("15.06.2026")
        vm.saveForm()
        advanceUntilIdle()
        var state = vm.uiState.value
        assertFalse(state.isSaving)
        assertTrue(state.isEditorOpen)
        assertEquals("disk dolu", state.formError)
        assertNull(state.statusMessage)

        vm.closeEditor()
        backend.failDelete = IllegalStateException("silinemedi")
        vm.requestDelete(state.records.single())
        vm.confirmDelete()
        advanceUntilIdle()
        state = vm.uiState.value
        assertNull(state.pendingDelete)
        assertEquals("silinemedi", state.errorMessage)
        assertEquals(1, state.records.size)
        assertEquals(0, backend.notifyCount)
    }

    @Test
    fun loadFailure_setsErrorAndStopsLoading() = runTest(dispatcher) {
        val failingFlow = flow<List<RaceRecordEntity>> {
            throw IllegalStateException("db okunamadı")
        }
        val vm = RacesViewModel(
            observeRecords = failingFlow,
            clock = { now },
        )
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals("db okunamadı", state.errorMessage)
        assertTrue(state.records.isEmpty())
    }
}

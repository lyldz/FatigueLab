package com.fatiguelab.app.ui.screens.hiit

import com.fatiguelab.app.data.local.HiitSessionEntity
import com.fatiguelab.app.domain.conditioning.ConditioningDate
import com.fatiguelab.app.domain.conditioning.HiitProtocol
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
class HiitViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 86_400_000L
    private val now = ConditioningDate.parseToEpochMillis("2026-06-15")!! + 12 * 3_600_000L

    private class FakeBackend {
        val sessions = MutableStateFlow<List<HiitSessionEntity>>(emptyList())
        var nextId = 1L
        val inserted = mutableListOf<HiitSessionEntity>()
        val updated = mutableListOf<HiitSessionEntity>()
        val deleted = mutableListOf<HiitSessionEntity>()
        var notifyCount = 0
        var failInsert: Throwable? = null
        var failUpdate: Throwable? = null
        var failDelete: Throwable? = null

        fun insert(entity: HiitSessionEntity): Long {
            failInsert?.let { throw it }
            val assigned = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            inserted += assigned
            sessions.value = sessions.value.filterNot { it.id == assigned.id } + assigned
            return assigned.id
        }

        fun update(entity: HiitSessionEntity) {
            failUpdate?.let { throw it }
            updated += entity
            sessions.value = sessions.value.map { if (it.id == entity.id) entity else it }
        }

        fun delete(entity: HiitSessionEntity) {
            failDelete?.let { throw it }
            deleted += entity
            sessions.value = sessions.value.filterNot { it.id == entity.id }
        }

        fun seed(vararg entities: HiitSessionEntity) {
            sessions.value = entities.toList()
            nextId = (entities.maxOfOrNull { it.id } ?: 0L) + 1L
        }
    }

    private fun viewModel(backend: FakeBackend) = HiitViewModel(
        observeSessions = backend.sessions,
        insertSession = { backend.insert(it) },
        updateSession = { backend.update(it) },
        deleteSession = { backend.delete(it) },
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
    fun emptyDatabase_exposesEmptyListAndZeroWeeklySummary() = runTest(dispatcher) {
        val backend = FakeBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.sessions.isEmpty())
        assertEquals(0, state.summary.sessionCount)
        assertEquals(0.0, state.summary.totalMinutes, 0.0)
        assertNull(state.summary.averageRpe)
        assertTrue(state.summary.chart.isEmpty())
        assertNull(state.errorMessage)
    }

    @Test
    fun weeklySummary_aggregatesLastSevenDaysOnlyAndOrdersChartChronologically() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                HiitSessionEntity(
                    id = 1,
                    title = "Pencere dışı",
                    protocol = "EMOM",
                    dateEpochMillis = now - 8 * day,
                    durationSeconds = 3600,
                    rounds = 10,
                    workSeconds = 30,
                    restSeconds = 30,
                    rpe = 5,
                ),
                HiitSessionEntity(
                    id = 2,
                    title = "20 dk",
                    protocol = "Tabata",
                    dateEpochMillis = now - 2 * day,
                    durationSeconds = 1200,
                    rounds = 8,
                    workSeconds = 20,
                    restSeconds = 10,
                    rpe = 8,
                ),
                HiitSessionEntity(
                    id = 3,
                    title = "30 dk",
                    protocol = "AMRAP",
                    dateEpochMillis = now - 5 * day,
                    durationSeconds = 1800,
                    rounds = 5,
                    workSeconds = 45,
                    restSeconds = 15,
                    rpe = 10,
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(3, state.sessions.size)
        assertEquals("20 dk", state.sessions.first().title)
        assertEquals(2, state.summary.sessionCount)
        assertEquals(50.0, state.summary.totalMinutes, 1e-6)
        assertEquals(9.0, state.summary.averageRpe!!, 1e-6)
        assertEquals(listOf(3L, 2L), state.summary.chart.map { it.sessionId })
        assertEquals(listOf(30.0, 20.0), state.summary.chart.map { it.durationMinutes })
        assertEquals(listOf(10.0, 8.0), state.summary.chart.map { it.rpe })
        assertEquals(ConditioningDate.parseToEpochMillis("2026-06-09"), state.summary.weekStartEpochMillis)
    }

    @Test
    fun onlyOutOfWeekSessions_stillListSessionsButWeeklySummaryEmpty() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                HiitSessionEntity(
                    id = 1,
                    title = "Geçen ay",
                    protocol = "İnterval",
                    dateEpochMillis = now - 40 * day,
                    durationSeconds = 900,
                    rounds = 6,
                    workSeconds = 30,
                    restSeconds = 30,
                    rpe = 7,
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(1, state.sessions.size)
        assertEquals(0, state.summary.sessionCount)
        assertEquals(0.0, state.summary.totalMinutes, 0.0)
        assertNull(state.summary.averageRpe)
        assertTrue(state.summary.chart.isEmpty())
    }

    @Test
    fun addValidation_rejectsInvalidDurationRoundsRpeTitleAndDate() = runTest(dispatcher) {
        val backend = FakeBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()
        vm.openCreateForm()
        assertEquals("15.06.2026", vm.uiState.value.form.dateText)
        vm.onProtocolChange(HiitProtocol.TABATA)
        vm.onRoundsChange("8")
        vm.onDurationChange("20")
        vm.onWorkSecondsChange("20")
        vm.onRestSecondsChange("10")
        vm.onRpeChange("9")

        vm.onTitleChange(" ")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("başlı", ignoreCase = true))
        assertTrue(backend.inserted.isEmpty())

        vm.onTitleChange("Tabata")
        vm.onDateChange("31.02.2026")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("tarih", ignoreCase = true))

        vm.onDateChange("15.06.2026")
        vm.onDurationChange("0")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("Süre", ignoreCase = false))

        vm.onDurationChange("20")
        vm.onRoundsChange("0")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("Tur", ignoreCase = false))

        vm.onRoundsChange("8")
        vm.onWorkSecondsChange("-5")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("Çalışma", ignoreCase = false))

        vm.onWorkSecondsChange("20")
        vm.onRpeChange("11")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("RPE", ignoreCase = false))

        vm.onRpeChange("abc")
        vm.saveForm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.formError!!.contains("RPE", ignoreCase = false))
        assertTrue(backend.inserted.isEmpty())
        assertEquals(0, backend.notifyCount)
        assertTrue(vm.uiState.value.isEditorOpen)
    }

    @Test
    fun addValidSession_persistsProtocolSecondsRpeAndNotifiesDrawer() = runTest(dispatcher) {
        val backend = FakeBackend()
        val vm = viewModel(backend)
        advanceUntilIdle()

        vm.openCreateForm()
        vm.onTitleChange("  Tabata Sprint ")
        vm.onProtocolChange(HiitProtocol.TABATA)
        vm.onDateChange("15.06.2026")
        vm.onDurationChange("20")
        vm.onRoundsChange("8")
        vm.onWorkSecondsChange("20")
        vm.onRestSecondsChange("10")
        vm.onRpeChange("9")
        vm.onNotesChange(" iyi ")
        vm.saveForm()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.formError)
        assertEquals("HIIT oturumu eklendi.", state.statusMessage)
        assertFalse(state.isEditorOpen)
        assertEquals(1, backend.inserted.size)
        assertEquals(1, backend.notifyCount)

        val saved = backend.sessions.value.single()
        assertEquals("Tabata Sprint", saved.title)
        assertEquals("Tabata", saved.protocol)
        assertEquals(ConditioningDate.parseToEpochMillis("2026-06-15"), saved.dateEpochMillis)
        assertEquals(1200, saved.durationSeconds)
        assertEquals(8, saved.rounds)
        assertEquals(20, saved.workSeconds)
        assertEquals(10, saved.restSeconds)
        assertEquals(9, saved.rpe)
        assertEquals("iyi", saved.notes)

        assertEquals(1, state.sessions.size)
        assertEquals(1, state.summary.sessionCount)
        assertEquals(20.0, state.summary.totalMinutes, 1e-6)
        assertEquals(9.0, state.summary.averageRpe!!, 1e-6)
    }

    @Test
    fun editSession_prefillsFieldsAllowsBlankRpeAndUpdatesRow() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                HiitSessionEntity(
                    id = 5,
                    title = "Kısa EMOM",
                    protocol = "EMOM",
                    dateEpochMillis = ConditioningDate.parseToEpochMillis("2026-06-15")!!,
                    durationSeconds = 90,
                    rounds = 3,
                    workSeconds = 30,
                    restSeconds = 0,
                    rpe = 7,
                    notes = "not",
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val session = vm.uiState.value.sessions.single()
        vm.openEditForm(session)
        var state = vm.uiState.value
        assertTrue(state.isEditorOpen)
        assertEquals(5L, state.editingId)
        assertEquals("Kısa EMOM", state.form.title)
        assertEquals(HiitProtocol.EMOM, state.form.protocol)
        assertEquals("15.06.2026", state.form.dateText)
        assertEquals("1,5", state.form.durationMinutesText)
        assertEquals("3", state.form.roundsText)
        assertEquals("30", state.form.workSecondsText)
        assertEquals("0", state.form.restSecondsText)
        assertEquals("7", state.form.rpeText)
        assertEquals("not", state.form.notes)

        vm.onDurationChange("30")
        vm.onRpeChange("")
        vm.onProtocolChange(HiitProtocol.INTERVAL)
        vm.saveForm()
        advanceUntilIdle()

        state = vm.uiState.value
        assertEquals("HIIT oturumu güncellendi.", state.statusMessage)
        assertFalse(state.isEditorOpen)
        assertEquals(1, backend.updated.size)
        assertEquals(5L, backend.updated.single().id)
        assertEquals(1800, backend.updated.single().durationSeconds)
        assertNull(backend.updated.single().rpe)
        assertEquals("İnterval", backend.updated.single().protocol)
        assertEquals(1, backend.notifyCount)
        assertEquals(30.0, state.summary.totalMinutes, 1e-6)
        assertNull(state.summary.averageRpe)
    }

    @Test
    fun deleteRequiresConfirmationAndUpdatesSummaryAndDrawer() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                HiitSessionEntity(
                    id = 1,
                    title = "Silinecek",
                    protocol = "Diğer",
                    dateEpochMillis = now,
                    durationSeconds = 600,
                    rounds = 2,
                    workSeconds = 30,
                    restSeconds = 30,
                    rpe = null,
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()
        val target = vm.uiState.value.sessions.single()

        vm.requestDelete(target)
        assertEquals(target, vm.uiState.value.pendingDelete)
        vm.cancelDelete()
        assertNull(vm.uiState.value.pendingDelete)
        advanceUntilIdle()
        assertTrue(backend.deleted.isEmpty())
        assertEquals(1, vm.uiState.value.sessions.size)

        vm.requestDelete(target)
        vm.confirmDelete()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertNull(state.pendingDelete)
        assertEquals("HIIT oturumu silindi.", state.statusMessage)
        assertEquals(1, backend.deleted.size)
        assertEquals(1, backend.notifyCount)
        assertTrue(state.sessions.isEmpty())
        assertEquals(0, state.summary.sessionCount)
        assertNull(state.summary.averageRpe)
    }

    @Test
    fun writeFailures_surfaceTurkishErrorsWithoutCrashing() = runTest(dispatcher) {
        val backend = FakeBackend().apply {
            seed(
                HiitSessionEntity(
                    id = 1,
                    title = "Eski",
                    protocol = "Diğer",
                    dateEpochMillis = now,
                    durationSeconds = 600,
                    rounds = 2,
                    workSeconds = 30,
                    restSeconds = 30,
                    rpe = 8,
                ),
            )
        }
        val vm = viewModel(backend)
        advanceUntilIdle()

        backend.failInsert = IllegalStateException("disk dolu")
        vm.openCreateForm()
        vm.onTitleChange("Yeni")
        vm.onDateChange("15.06.2026")
        vm.onDurationChange("10")
        vm.onRoundsChange("5")
        vm.saveForm()
        advanceUntilIdle()
        var state = vm.uiState.value
        assertFalse(state.isSaving)
        assertTrue(state.isEditorOpen)
        assertEquals("disk dolu", state.formError)

        vm.closeEditor()
        backend.failDelete = IllegalStateException("silinemedi")
        vm.requestDelete(state.sessions.single())
        vm.confirmDelete()
        advanceUntilIdle()
        state = vm.uiState.value
        assertNull(state.pendingDelete)
        assertEquals("silinemedi", state.errorMessage)
        assertEquals(1, state.sessions.size)
        assertEquals(0, backend.notifyCount)
    }

    @Test
    fun loadFailure_setsErrorAndStopsLoading() = runTest(dispatcher) {
        val failingFlow = flow<List<HiitSessionEntity>> {
            throw IllegalStateException("hiit tablosu okunamadı")
        }
        val vm = HiitViewModel(
            observeSessions = failingFlow,
            clock = { now },
        )
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals("hiit tablosu okunamadı", state.errorMessage)
        assertTrue(state.sessions.isEmpty())
        assertNotNull(state.summary)
    }
}

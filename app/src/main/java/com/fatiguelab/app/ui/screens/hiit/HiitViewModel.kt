package com.fatiguelab.app.ui.screens.hiit

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.local.HiitSessionEntity
import com.fatiguelab.app.domain.conditioning.ConditioningDate
import com.fatiguelab.app.domain.conditioning.HiitFormInput
import com.fatiguelab.app.domain.conditioning.HiitFormValidator
import com.fatiguelab.app.domain.conditioning.HiitProtocol
import com.fatiguelab.app.domain.conditioning.HiitSession
import com.fatiguelab.app.domain.conditioning.HiitValidation
import com.fatiguelab.app.domain.conditioning.HiitWeeklyCalculator
import com.fatiguelab.app.domain.conditioning.HiitWeeklySummary
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** HIIT ekranının tek, immutable UI durumu. */
data class HiitUiState(
    val isLoading: Boolean = true,
    val sessions: List<HiitSession> = emptyList(),
    val summary: HiitWeeklySummary = HiitWeeklySummary(
        weekStartEpochMillis = 0L,
        sessionCount = 0,
        totalMinutes = 0.0,
        averageRpe = null,
        chart = emptyList(),
    ),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isEditorOpen: Boolean = false,
    val editingId: Long? = null,
    val form: HiitFormInput = HiitFormInput(),
    val formError: String? = null,
    val isSaving: Boolean = false,
    val pendingDelete: HiitSession? = null,
)

/**
 * HIIT ekranının durum tutucusu.
 *
 * Token/süre/RPE kayıtları ayrı `hiit_sessions` tablosunda tutulur; kuvvet
 * oturumlarına, PR hesaplarına ve Liftosaur program adlarına dokunulmaz.
 * Haftalık özet (oturum, toplam dk, ortalama CR-10) ve grafik serisi her veri
 * değişiminde yeniden hesaplanır.
 */
class HiitViewModel(
    private val observeSessions: Flow<List<HiitSessionEntity>> = emptyFlow(),
    private val insertSession: suspend (HiitSessionEntity) -> Long = { 0L },
    private val updateSession: suspend (HiitSessionEntity) -> Unit = {},
    private val deleteSession: suspend (HiitSessionEntity) -> Unit = {},
    private val notifyDataChanged: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HiitUiState())
    val uiState: StateFlow<HiitUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            observeSessions
                .catch { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "HIIT oturumları yüklenemedi.",
                        )
                    }
                }
                .collect { entities ->
                    val sessions = entities
                        .map { it.toDomain() }
                        .sortedWith(
                            compareByDescending<HiitSession> { it.dateEpochMillis }.thenByDescending { it.id },
                        )
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            sessions = sessions,
                            summary = HiitWeeklyCalculator.build(sessions, clock()),
                            errorMessage = null,
                        )
                    }
                }
        }
    }

    fun openCreateForm() {
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                editingId = null,
                form = HiitFormInput(
                    dateText = ConditioningDate.formatInput(ConditioningDate.todayEpochMillis(clock())),
                    roundsText = "1",
                    workSecondsText = "30",
                    restSecondsText = "30",
                ),
                formError = null,
                statusMessage = null,
                pendingDelete = null,
            )
        }
    }

    fun openEditForm(session: HiitSession) {
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                editingId = session.id,
                form = HiitFormInput(
                    title = session.title,
                    protocol = session.protocol,
                    dateText = ConditioningDate.formatInput(session.dateEpochMillis),
                    durationMinutesText = formatMinutesInput(session.durationSeconds),
                    roundsText = session.rounds.toString(),
                    workSecondsText = session.workSeconds.toString(),
                    restSecondsText = session.restSeconds.toString(),
                    rpeText = session.rpe?.toString().orEmpty(),
                    notes = session.notes.orEmpty(),
                ),
                formError = null,
                statusMessage = null,
                pendingDelete = null,
            )
        }
    }

    fun closeEditor() {
        if (_uiState.value.isSaving) return
        _uiState.update {
            it.copy(
                isEditorOpen = false,
                editingId = null,
                form = HiitFormInput(),
                formError = null,
            )
        }
    }

    fun onTitleChange(value: String) = updateForm { it.copy(title = value) }

    fun onProtocolChange(value: HiitProtocol) = updateForm { it.copy(protocol = value) }

    fun onDateChange(value: String) = updateForm { it.copy(dateText = value) }

    fun onDurationChange(value: String) = updateForm { it.copy(durationMinutesText = value) }

    fun onRoundsChange(value: String) = updateForm { it.copy(roundsText = value) }

    fun onWorkSecondsChange(value: String) = updateForm { it.copy(workSecondsText = value) }

    fun onRestSecondsChange(value: String) = updateForm { it.copy(restSecondsText = value) }

    fun onRpeChange(value: String) = updateForm { it.copy(rpeText = value) }

    fun onNotesChange(value: String) = updateForm { it.copy(notes = value) }

    fun saveForm() {
        val state = _uiState.value
        if (state.isSaving) return
        when (val validation = HiitFormValidator.validate(state.form)) {
            is HiitValidation.Invalid -> {
                _uiState.update { it.copy(formError = validation.messageTr) }
            }

            is HiitValidation.Valid -> {
                viewModelScope.launch {
                    _uiState.update {
                        it.copy(
                            isSaving = true,
                            formError = null,
                            errorMessage = null,
                            statusMessage = null,
                        )
                    }
                    val editingId = state.editingId
                    val form = validation.form
                    runCatching {
                        if (editingId == null) {
                            insertSession(
                                HiitSessionEntity(
                                    title = form.title,
                                    protocol = form.protocol.labelTr,
                                    dateEpochMillis = form.dateEpochMillis,
                                    durationSeconds = form.durationSeconds,
                                    rounds = form.rounds,
                                    workSeconds = form.workSeconds,
                                    restSeconds = form.restSeconds,
                                    rpe = form.rpe,
                                    notes = form.notes,
                                ),
                            )
                        } else {
                            updateSession(
                                HiitSessionEntity(
                                    id = editingId,
                                    title = form.title,
                                    protocol = form.protocol.labelTr,
                                    dateEpochMillis = form.dateEpochMillis,
                                    durationSeconds = form.durationSeconds,
                                    rounds = form.rounds,
                                    workSeconds = form.workSeconds,
                                    restSeconds = form.restSeconds,
                                    rpe = form.rpe,
                                    notes = form.notes,
                                ),
                            )
                        }
                        notifyDataChanged()
                    }.onSuccess {
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                isEditorOpen = false,
                                editingId = null,
                                form = HiitFormInput(),
                                formError = null,
                                statusMessage = if (editingId == null) {
                                    "HIIT oturumu eklendi."
                                } else {
                                    "HIIT oturumu güncellendi."
                                },
                            )
                        }
                    }.onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                formError = error.message ?: "HIIT oturumu kaydedilemedi.",
                            )
                        }
                    }
                }
            }
        }
    }

    fun requestDelete(session: HiitSession) {
        _uiState.update { it.copy(pendingDelete = session, statusMessage = null) }
    }

    fun cancelDelete() {
        _uiState.update { it.copy(pendingDelete = null) }
    }

    fun confirmDelete() {
        val target = _uiState.value.pendingDelete ?: return
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSaving = true, errorMessage = null, statusMessage = null)
            }
            runCatching {
                deleteSession(
                    HiitSessionEntity(
                        id = target.id,
                        title = target.title,
                        protocol = target.protocol.labelTr,
                        dateEpochMillis = target.dateEpochMillis,
                        durationSeconds = target.durationSeconds,
                        rounds = target.rounds,
                        workSeconds = target.workSeconds,
                        restSeconds = target.restSeconds,
                        rpe = target.rpe,
                        notes = target.notes,
                    ),
                )
                notifyDataChanged()
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        pendingDelete = null,
                        statusMessage = "HIIT oturumu silindi.",
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        pendingDelete = null,
                        errorMessage = error.message ?: "HIIT oturumu silinemedi.",
                    )
                }
            }
        }
    }

    private fun updateForm(transform: (HiitFormInput) -> HiitFormInput) {
        _uiState.update {
            it.copy(form = transform(it.form), formError = null)
        }
    }

    private fun formatMinutesInput(durationSeconds: Int): String {
        val minutes = durationSeconds.coerceAtLeast(0) / 60.0
        return if (minutes % 1.0 == 0.0) {
            minutes.toInt().toString()
        } else {
            String.format(Locale.ROOT, "%.2f", minutes).trimEnd('0').trimEnd('.').replace('.', ',')
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    val dao = container.database.hiitSessionDao()
                    return HiitViewModel(
                        observeSessions = dao.observeAll(),
                        insertSession = { dao.insert(it) },
                        updateSession = { dao.update(it) },
                        deleteSession = { dao.delete(it) },
                        notifyDataChanged = { container.notifyDataChanged() },
                        clock = System::currentTimeMillis,
                    ) as T
                }
            }
        }
    }
}

private fun HiitSessionEntity.toDomain(): HiitSession = HiitSession(
    id = id,
    title = title,
    protocol = HiitProtocol.fromStorage(protocol),
    dateEpochMillis = dateEpochMillis,
    durationSeconds = durationSeconds,
    rounds = rounds,
    workSeconds = workSeconds,
    restSeconds = restSeconds,
    rpe = rpe,
    notes = notes,
)

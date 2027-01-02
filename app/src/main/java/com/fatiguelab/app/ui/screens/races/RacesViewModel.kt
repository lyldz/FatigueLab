package com.fatiguelab.app.ui.screens.races

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.local.RaceRecordEntity
import com.fatiguelab.app.domain.conditioning.ConditioningDate
import com.fatiguelab.app.domain.conditioning.RaceCategory
import com.fatiguelab.app.domain.conditioning.RaceFilter
import com.fatiguelab.app.domain.conditioning.RaceFormInput
import com.fatiguelab.app.domain.conditioning.RaceFormValidator
import com.fatiguelab.app.domain.conditioning.RaceRecord
import com.fatiguelab.app.domain.conditioning.RaceValidation
import com.fatiguelab.app.domain.conditioning.RacesPresenter
import com.fatiguelab.app.domain.conditioning.RacesSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Races ekranının tek, immutable UI durumu. */
data class RacesUiState(
    val isLoading: Boolean = true,
    val records: List<RaceRecord> = emptyList(),
    val filter: RaceFilter = RaceFilter.ALL,
    val summary: RacesSummary = RacesSummary(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isEditorOpen: Boolean = false,
    val editingId: Long? = null,
    val form: RaceFormInput = RaceFormInput(),
    val formError: String? = null,
    val isSaving: Boolean = false,
    val pendingDelete: RaceRecord? = null,
) {
    /** Filtre uygulanmış, tarihe göre yeniden→eskiye sıralı görünür liste. */
    val visibleRecords: List<RaceRecord>
        get() = RacesPresenter.applyFilter(records, filter)
}

/**
 * Yarışlar & Müsabakalar ekranının durum tutucusu.
 *
 * Room `observeAll()` akışı listeyi otomatik günceller; ekleme/güncelleme/
 * silme işlemleri `notifyDataChanged` ile Drawer modül bayraklarının anında
 * yenilenmesini tetikler.
 */
class RacesViewModel(
    private val observeRecords: Flow<List<RaceRecordEntity>> = emptyFlow(),
    private val insertRecord: suspend (RaceRecordEntity) -> Long = { 0L },
    private val updateRecord: suspend (RaceRecordEntity) -> Unit = {},
    private val deleteRecord: suspend (RaceRecordEntity) -> Unit = {},
    private val notifyDataChanged: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RacesUiState())
    val uiState: StateFlow<RacesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            observeRecords
                .catch { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Yarış kayıtları yüklenemedi.",
                        )
                    }
                }
                .collect { entities ->
                    val records = entities.map { it.toDomain() }
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            records = records,
                            summary = RacesPresenter.summarize(records),
                            errorMessage = null,
                        )
                    }
                }
        }
    }

    fun selectFilter(filter: RaceFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun openCreateForm() {
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                editingId = null,
                form = RaceFormInput(
                    dateText = ConditioningDate.formatInput(ConditioningDate.todayEpochMillis(clock())),
                ),
                formError = null,
                statusMessage = null,
                pendingDelete = null,
            )
        }
    }

    fun openEditForm(record: RaceRecord) {
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                editingId = record.id,
                form = RaceFormInput(
                    title = record.title,
                    category = record.category,
                    dateText = ConditioningDate.formatInput(record.dateEpochMillis),
                    location = record.location.orEmpty(),
                    resultText = record.resultText.orEmpty(),
                    notes = record.notes.orEmpty(),
                    isCompleted = record.isCompleted,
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
                form = RaceFormInput(),
                formError = null,
            )
        }
    }

    fun onTitleChange(value: String) = updateForm { it.copy(title = value) }

    fun onCategoryChange(value: RaceCategory) = updateForm { it.copy(category = value) }

    fun onDateChange(value: String) = updateForm { it.copy(dateText = value) }

    fun onLocationChange(value: String) = updateForm { it.copy(location = value) }

    fun onResultChange(value: String) = updateForm { it.copy(resultText = value) }

    fun onNotesChange(value: String) = updateForm { it.copy(notes = value) }

    fun onCompletedChange(value: Boolean) = updateForm { it.copy(isCompleted = value) }

    fun saveForm() {
        val state = _uiState.value
        if (state.isSaving) return
        when (val validation = RaceFormValidator.validate(state.form)) {
            is RaceValidation.Invalid -> {
                _uiState.update { it.copy(formError = validation.messageTr) }
            }

            is RaceValidation.Valid -> {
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
                            insertRecord(
                                RaceRecordEntity(
                                    title = form.title,
                                    category = form.category.labelTr,
                                    dateEpochMillis = form.dateEpochMillis,
                                    location = form.location,
                                    resultText = form.resultText,
                                    notes = form.notes,
                                    isCompleted = form.isCompleted,
                                ),
                            )
                        } else {
                            updateRecord(
                                RaceRecordEntity(
                                    id = editingId,
                                    title = form.title,
                                    category = form.category.labelTr,
                                    dateEpochMillis = form.dateEpochMillis,
                                    location = form.location,
                                    resultText = form.resultText,
                                    notes = form.notes,
                                    isCompleted = form.isCompleted,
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
                                form = RaceFormInput(),
                                formError = null,
                                statusMessage = if (editingId == null) {
                                    "Yarış kaydı eklendi."
                                } else {
                                    "Yarış kaydı güncellendi."
                                },
                            )
                        }
                    }.onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                formError = error.message ?: "Yarış kaydı kaydedilemedi.",
                            )
                        }
                    }
                }
            }
        }
    }

    fun requestDelete(record: RaceRecord) {
        _uiState.update { it.copy(pendingDelete = record, statusMessage = null) }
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
                deleteRecord(
                    RaceRecordEntity(
                        id = target.id,
                        title = target.title,
                        category = target.category.labelTr,
                        dateEpochMillis = target.dateEpochMillis,
                        location = target.location,
                        resultText = target.resultText,
                        notes = target.notes,
                        isCompleted = target.isCompleted,
                    ),
                )
                notifyDataChanged()
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        pendingDelete = null,
                        statusMessage = "Yarış kaydı silindi.",
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        pendingDelete = null,
                        errorMessage = error.message ?: "Yarış kaydı silinemedi.",
                    )
                }
            }
        }
    }

    private fun updateForm(transform: (RaceFormInput) -> RaceFormInput) {
        _uiState.update {
            it.copy(form = transform(it.form), formError = null)
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    val dao = container.database.raceRecordDao()
                    return RacesViewModel(
                        observeRecords = dao.observeAll(),
                        insertRecord = { dao.insert(it) },
                        updateRecord = { dao.update(it) },
                        deleteRecord = { dao.delete(it) },
                        notifyDataChanged = { container.notifyDataChanged() },
                        clock = System::currentTimeMillis,
                    ) as T
                }
            }
        }
    }
}

private fun RaceRecordEntity.toDomain(): RaceRecord = RaceRecord(
    id = id,
    title = title,
    category = RaceCategory.fromStorage(category),
    dateEpochMillis = dateEpochMillis,
    location = location,
    resultText = resultText,
    notes = notes,
    isCompleted = isCompleted,
)

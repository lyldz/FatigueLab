package com.fatiguelab.app.ui.screens.personalrecords

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.strength.PersonalRecordItem
import com.fatiguelab.app.domain.strength.PersonalRecordPresenter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Kişisel Rekorlar ekranına yüklenen veri. */
data class PersonalRecordsLoadInput(
    val sessions: List<TrainingSessionInput>,
    val catalog: List<Exercise> = emptyList(),
    val aliases: List<ExerciseAlias> = emptyList(),
)

/** Kişisel Rekorlar ekranının tek, immutable UI durumu. */
data class PersonalRecordsUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val query: String = "",
    val muscleFilter: String? = null,
    val allItems: List<PersonalRecordItem> = emptyList(),
    val items: List<PersonalRecordItem> = emptyList(),
    val expandedExerciseKey: String? = null,
) {
    val totalCount: Int get() = allItems.size
}

/**
 * Kişisel Rekorlar ekranının durum tutucusu: arama/kas filtresi, genişletme
 * durumu ve 52 haftalık trend listesi.
 */
class PersonalRecordsViewModel(
    private val loadInput: suspend () -> PersonalRecordsLoadInput,
    private val clock: () -> Long = System::currentTimeMillis,
    private val presenter: PersonalRecordPresenter = PersonalRecordPresenter(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonalRecordsUiState())
    val uiState: StateFlow<PersonalRecordsUiState> = _uiState.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        applyFilter()
    }

    fun onMuscleFilterChange(muscleGroup: String?) {
        val normalized = muscleGroup?.takeIf { it.isNotBlank() }
        _uiState.update { it.copy(muscleFilter = normalized) }
        applyFilter()
    }

    fun toggleExpanded(exerciseKey: String) {
        _uiState.update { current ->
            current.copy(
                expandedExerciseKey = if (current.expandedExerciseKey == exerciseKey) {
                    null
                } else {
                    exerciseKey
                },
            )
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadInput() }
                .onSuccess { input ->
                    val data = presenter.build(
                        sessions = input.sessions,
                        nowEpochMillis = clock(),
                        catalog = input.catalog,
                        aliases = input.aliases,
                    )
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            allItems = data.items,
                            items = presenter.filter(
                                items = data.items,
                                query = current.query,
                                muscleGroup = current.muscleFilter,
                            ),
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Kişisel rekorlar yüklenemedi.",
                        )
                    }
                }
        }
    }

    private fun applyFilter() {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                items = presenter.filter(
                    items = state.allItems,
                    query = state.query,
                    muscleGroup = state.muscleFilter,
                ),
            )
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return PersonalRecordsViewModel(
                        loadInput = {
                            PersonalRecordsLoadInput(
                                sessions = container.loadRawSessions(),
                                catalog = container.catalog,
                                aliases = container.exerciseAliasStore.load(),
                            )
                        },
                        clock = System::currentTimeMillis,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

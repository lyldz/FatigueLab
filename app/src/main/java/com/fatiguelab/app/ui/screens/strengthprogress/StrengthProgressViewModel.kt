package com.fatiguelab.app.ui.screens.strengthprogress

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.strength.ExerciseSelectorItem
import com.fatiguelab.app.domain.strength.StrengthMetric
import com.fatiguelab.app.domain.strength.StrengthProgressEngine
import com.fatiguelab.app.domain.strength.StrengthProgressSeries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Kuvvet Gelişimi ekranına yüklenen veri. */
data class StrengthProgressLoadInput(
    val sessions: List<TrainingSessionInput>,
    val catalog: List<Exercise> = emptyList(),
)

/** Kuvvet Gelişimi ekranının tek, immutable UI durumu. */
data class StrengthProgressUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val query: String = "",
    val selector: List<ExerciseSelectorItem> = emptyList(),
    val filteredSelector: List<ExerciseSelectorItem> = emptyList(),
    val selectedExerciseKey: String? = null,
    val selectedMetric: StrengthMetric = StrengthMetric.E1RM,
    val series: StrengthProgressSeries? = null,
) {
    val selectedExercise: ExerciseSelectorItem?
        get() = selector.firstOrNull { it.exerciseKey == selectedExerciseKey }
}

/**
 * Kuvvet Gelişimi ekranının durum tutucusu: aranabilir hareket seçici
 * (veri olanlar üstte), 5 metrik sekmesi ve seçili serinin özetleri.
 */
class StrengthProgressViewModel(
    private val loadInput: suspend () -> StrengthProgressLoadInput,
    private val engine: StrengthProgressEngine = StrengthProgressEngine(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(StrengthProgressUiState())
    val uiState: StateFlow<StrengthProgressUiState> = _uiState.asStateFlow()

    private var cachedSessions: List<TrainingSessionInput> = emptyList()

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { state ->
            state.copy(
                query = query,
                filteredSelector = engine.filterSelector(state.selector, query),
            )
        }
    }

    fun selectExercise(exerciseKey: String) {
        val state = _uiState.value
        val item = state.selector.firstOrNull { it.exerciseKey == exerciseKey } ?: return
        _uiState.update { current ->
            current.copy(
                selectedExerciseKey = item.exerciseKey,
                series = engine.series(cachedSessions, item.nameEn, current.selectedMetric),
            )
        }
    }

    fun selectMetric(metric: StrengthMetric) {
        val state = _uiState.value
        val selected = state.selectedExercise
        _uiState.update { current ->
            current.copy(
                selectedMetric = metric,
                series = if (selected != null) {
                    engine.series(cachedSessions, selected.nameEn, metric)
                } else {
                    null
                },
            )
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadInput() }
                .onSuccess { input ->
                    cachedSessions = input.sessions
                    val selector = engine.buildSelector(input.sessions, input.catalog)
                    val currentState = _uiState.value
                    val selected = selector.firstOrNull { it.exerciseKey == currentState.selectedExerciseKey }
                        ?: selector.firstOrNull { it.hasData }
                        ?: selector.firstOrNull()
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            selector = selector,
                            filteredSelector = engine.filterSelector(selector, state.query),
                            selectedExerciseKey = selected?.exerciseKey,
                            series = selected?.let {
                                engine.series(input.sessions, it.nameEn, state.selectedMetric)
                            },
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Kuvvet gelişimi verisi yüklenemedi.",
                        )
                    }
                }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return StrengthProgressViewModel(
                        loadInput = {
                            StrengthProgressLoadInput(
                                sessions = container.loadAnalysisSessions(),
                                catalog = container.catalog,
                            )
                        },
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

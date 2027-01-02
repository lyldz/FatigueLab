package com.fatiguelab.app.ui.screens.workouts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.SessionDataSet
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.analytics.WorkoutDateFilter
import com.fatiguelab.app.domain.analytics.WorkoutEngine
import com.fatiguelab.app.domain.analytics.WorkoutFilter
import com.fatiguelab.app.domain.analytics.WorkoutSessionDetail
import com.fatiguelab.app.domain.analytics.WorkoutSessionSummary
import com.fatiguelab.app.domain.model.Exercise
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tüm Antrenmanlar ekranına yüklenen veri. */
data class WorkoutsLoadInput(
    val dataSet: SessionDataSet,
    val catalog: List<Exercise> = emptyList(),
    val aliases: List<ExerciseAlias> = emptyList(),
)

/** Tüm Antrenmanlar + oturum detayı UI durumu. */
data class WorkoutsUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val query: String = "",
    val dateFilter: WorkoutDateFilter = WorkoutDateFilter.ALL,
    val muscleFilter: String? = null,
    val sessions: List<WorkoutSessionSummary> = emptyList(),
    val selectedSessionId: Long? = null,
    val detail: WorkoutSessionDetail? = null,
)

/**
 * Tüm Antrenmanlar ekranının durum tutucusu: arama, tarih ve kas filtreleri
 * uygulanmış oturum listesi ile seçili oturumun detayını yönetir.
 */
class WorkoutsViewModel(
    private val loadInput: suspend () -> WorkoutsLoadInput,
    private val clock: () -> Long = System::currentTimeMillis,
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkoutsUiState())
    val uiState: StateFlow<WorkoutsUiState> = _uiState.asStateFlow()

    private var cachedInput: WorkoutsLoadInput? = null
    private var engine: WorkoutEngine? = null

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        applyFilters()
    }

    fun onDateFilterChange(filter: WorkoutDateFilter) {
        _uiState.update { it.copy(dateFilter = filter) }
        applyFilters()
    }

    fun onMuscleFilterChange(muscleGroup: String?) {
        val normalized = muscleGroup?.takeIf { it.isNotBlank() }
        _uiState.update { it.copy(muscleFilter = normalized) }
        applyFilters()
    }

    fun openSession(sessionId: Long) {
        val input = cachedInput ?: return
        val currentEngine = engine ?: return
        val session = input.dataSet.sessions.firstOrNull { it.id == sessionId } ?: return
        val detail = currentEngine.sessionDetail(
            session = session,
            sessions = input.dataSet.sessions,
            setsBySession = input.dataSet.setsBySession,
        )
        _uiState.update { it.copy(selectedSessionId = sessionId, detail = detail) }
    }

    fun closeSession() {
        _uiState.update { it.copy(selectedSessionId = null, detail = null) }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadInput() }
                .onSuccess { input ->
                    cachedInput = input
                    engine = WorkoutEngine(
                        catalog = input.catalog,
                        aliases = input.aliases,
                    )
                    _uiState.update { it.copy(isLoading = false, errorMessage = null) }
                    applyFilters()
                    val selected = _uiState.value.selectedSessionId
                    if (selected != null) openSession(selected)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Antrenmanlar yüklenemedi.",
                        )
                    }
                }
        }
    }

    private fun applyFilters() {
        val input = cachedInput ?: return
        val currentEngine = engine ?: return
        val state = _uiState.value
        val sessions = currentEngine.listSessions(
            sessions = input.dataSet.sessions,
            setsBySession = input.dataSet.setsBySession,
            filter = WorkoutFilter(
                query = state.query,
                dateFilter = state.dateFilter,
                muscleGroup = state.muscleFilter,
            ),
            nowEpochMillis = clock(),
        )
        _uiState.update { it.copy(sessions = sessions) }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return WorkoutsViewModel(
                        loadInput = {
                            WorkoutsLoadInput(
                                dataSet = container.loadSessionDataSet(),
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

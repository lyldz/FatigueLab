package com.fatiguelab.app.ui.screens.trainingload

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.analytics.TrainingLoadEngine
import com.fatiguelab.app.domain.analytics.TrainingLoadSummary
import com.fatiguelab.app.domain.analytics.TrainingLoadWindow
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Antrenman Yükü ekranının UI durumu. */
data class TrainingLoadUiState(
    val isLoading: Boolean = true,
    val selectedWindow: TrainingLoadWindow = TrainingLoadWindow.DAYS_28,
    val summary: TrainingLoadSummary? = null,
    val errorMessage: String? = null,
)

/**
 * Foster CR-10 günlük/haftalık yük ekranının durum tutucusu.
 */
class TrainingLoadViewModel(
    private val loadSessions: suspend () -> List<TrainingSessionInput>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val engine: TrainingLoadEngine = TrainingLoadEngine(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(TrainingLoadUiState())
    val uiState: StateFlow<TrainingLoadUiState> = _uiState.asStateFlow()

    private var cachedSessions: List<TrainingSessionInput>? = null

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    fun selectWindow(window: TrainingLoadWindow) {
        _uiState.update { it.copy(selectedWindow = window) }
        cachedSessions?.let { sessions ->
            _uiState.update { it.copy(summary = buildSummary(sessions, window), errorMessage = null) }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadSessions() }
                .onSuccess { sessions ->
                    cachedSessions = sessions
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            summary = buildSummary(sessions, current.selectedWindow),
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Antrenman yükü hesaplanamadı.",
                        )
                    }
                }
        }
    }

    private fun buildSummary(
        sessions: List<TrainingSessionInput>,
        window: TrainingLoadWindow,
    ): TrainingLoadSummary = engine.build(
        sessions = sessions,
        nowEpochMillis = clock(),
        window = window,
    )

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return TrainingLoadViewModel(
                        loadSessions = { container.loadAnalysisSessions() },
                        clock = System::currentTimeMillis,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

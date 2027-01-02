package com.fatiguelab.app.ui.screens.overview

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.domain.analytics.OverviewEngine
import com.fatiguelab.app.domain.analytics.OverviewSummary
import com.fatiguelab.app.domain.analytics.OverviewWindow
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Genel Bakış ekranına yüklenen ham veri. */
data class OverviewLoadInput(
    val sessions: List<TrainingSessionInput>,
    val recoverySpeedMultiplier: Float = 1f,
    val lastSyncEpochMillis: Long = 0L,
    val isDemoMode: Boolean = false,
)

/** Genel Bakış ekranının tek, immutable UI durumu. */
data class OverviewUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val selectedWindow: OverviewWindow = OverviewWindow.DAYS_28,
    val summary: OverviewSummary? = null,
    val lastSyncEpochMillis: Long = 0L,
    val isDemoMode: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

/**
 * Genel Bakış ekranının durum tutucusu. Veri yükleyici, yenileme işlemi ve
 * saat enjekte edilebilir; JVM testlerinde Android bağımlılığı olmadan çalışır.
 */
class OverviewViewModel(
    private val loadInput: suspend () -> OverviewLoadInput,
    private val refreshSource: suspend () -> String? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
    private val engine: OverviewEngine = OverviewEngine(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(OverviewUiState())
    val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

    private var cachedInput: OverviewLoadInput? = null

    init {
        load(initial = true)
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { load(initial = false) }
        }
    }

    /** 7 / 28 / 84 gün penceresini değiştirir; önbellekteki veriden anında hesaplar. */
    fun selectWindow(window: OverviewWindow) {
        if (_uiState.value.selectedWindow == window && _uiState.value.summary != null) return
        _uiState.update { it.copy(selectedWindow = window, infoMessage = null) }
        val input = cachedInput
        if (input != null) {
            _uiState.update {
                it.copy(summary = buildSummary(input, window), errorMessage = null)
            }
        } else {
            load(initial = true)
        }
    }

    /** Elle yenileme: kaynaktan senkronizasyon dener, ardından yerel veriyi yeniden yükler. */
    fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null, infoMessage = null) }
            val syncError = runCatching { refreshSource() }.getOrElse { error ->
                error.message ?: "Veriler yenilenemedi."
            }
            runCatching { loadInput() }
                .onSuccess { input ->
                    cachedInput = input
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            summary = buildSummary(input, current.selectedWindow),
                            lastSyncEpochMillis = input.lastSyncEpochMillis,
                            isDemoMode = input.isDemoMode,
                            errorMessage = syncError,
                            infoMessage = if (syncError == null) {
                                "Veriler güncellendi."
                            } else {
                                null
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = syncError ?: error.message ?: "Veriler yüklenemedi.",
                        )
                    }
                }
        }
    }

    private fun load(initial: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                if (initial) it.copy(isLoading = true, errorMessage = null) else it.copy(isRefreshing = true)
            }
            runCatching { loadInput() }
                .onSuccess { input ->
                    cachedInput = input
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            summary = buildSummary(input, current.selectedWindow),
                            lastSyncEpochMillis = input.lastSyncEpochMillis,
                            isDemoMode = input.isDemoMode,
                            errorMessage = null,
                            infoMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = error.message ?: "Veriler yüklenemedi.",
                        )
                    }
                }
        }
    }

    private fun buildSummary(
        input: OverviewLoadInput,
        window: OverviewWindow,
    ): OverviewSummary = engine.build(
        sessions = input.sessions,
        nowEpochMillis = clock(),
        window = window,
        recoverySpeedMultiplier = input.recoverySpeedMultiplier,
    )

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return OverviewViewModel(
                        loadInput = {
                            val preferences = container.appPreferencesStore.current()
                            OverviewLoadInput(
                                sessions = container.loadAnalysisSessions(),
                                recoverySpeedMultiplier = preferences.recoverySpeedMultiplier,
                                lastSyncEpochMillis = preferences.lastSyncEpochMillis,
                                isDemoMode = preferences.demoModeEnabled,
                            )
                        },
                        refreshSource = {
                            when (val result = container.currentRepository().sync()) {
                                is SyncResult.Success -> {
                                    runCatching { container.refreshFatigueSnapshotLocally() }
                                    null
                                }
                                is SyncResult.Failure -> result.message
                            }
                        },
                        clock = System::currentTimeMillis,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

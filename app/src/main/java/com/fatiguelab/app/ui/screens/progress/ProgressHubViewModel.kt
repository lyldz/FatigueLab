package com.fatiguelab.app.ui.screens.progress

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.strength.ProgressHubPresenter
import com.fatiguelab.app.domain.strength.ProgressHubSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Gelişim sekmesine yüklenen veri. */
data class ProgressHubLoadInput(
    val sessions: List<TrainingSessionInput>,
    val preferences: AppPreferences = AppPreferences(),
    val catalog: List<Exercise> = emptyList(),
)

/** Gelişim sekmesinin tek, immutable UI durumu. */
data class ProgressHubUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val summary: ProgressHubSummary? = null,
    val errorMessage: String? = null,
)

/**
 * Gelişim sekmesinin canlı özet merkezi: 4 kuvvet ekranı + Dönem vs Dönem /
 * Antrenman Yükü kısayolları için güncel özetleri yükler.
 */
class ProgressHubViewModel(
    private val loadInput: suspend () -> ProgressHubLoadInput,
    private val clock: () -> Long = System::currentTimeMillis,
    private val standardsEngine: StrengthStandardsEngine? = null,
    private val presenter: ProgressHubPresenter = ProgressHubPresenter(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProgressHubUiState())
    val uiState: StateFlow<ProgressHubUiState> = _uiState.asStateFlow()

    init {
        load(initial = true)
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { load(initial = false) }
        }
    }

    fun refresh() {
        load(initial = false)
    }

    private fun load(initial: Boolean) {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.update {
                if (initial) {
                    it.copy(isLoading = true, errorMessage = null)
                } else {
                    it.copy(isRefreshing = true, errorMessage = null)
                }
            }
            runCatching { loadInput() }
                .onSuccess { input ->
                    val summary = presenter.build(
                        sessions = input.sessions,
                        nowEpochMillis = clock(),
                        catalog = input.catalog,
                        mev = input.preferences.mev,
                        mrv = input.preferences.mrv,
                        sex = input.preferences.profileSex,
                        age = input.preferences.profileAge,
                        bodyWeightKg = input.preferences.profileBodyWeightKg,
                        standardsEngine = standardsEngine,
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            summary = summary,
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = error.message ?: "Gelişim özeti yüklenemedi.",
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
                    return ProgressHubViewModel(
                        loadInput = {
                            ProgressHubLoadInput(
                                sessions = container.loadAnalysisSessions(),
                                preferences = container.appPreferencesStore.current(),
                                catalog = container.catalog,
                            )
                        },
                        clock = System::currentTimeMillis,
                        standardsEngine = container.strengthStandardsEngine,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

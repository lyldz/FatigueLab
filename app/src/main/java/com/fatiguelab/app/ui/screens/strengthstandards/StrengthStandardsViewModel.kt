package com.fatiguelab.app.ui.screens.strengthstandards

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.strength.StrengthStandardsData
import com.fatiguelab.app.domain.strength.StrengthStandardsPresenter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Kuvvet Standartları ekranına yüklenen veri. */
data class StrengthStandardsLoadInput(
    val sessions: List<TrainingSessionInput>,
    val sex: Sex?,
    val age: Int?,
    val bodyWeightKg: Double?,
)

/** Kuvvet Standartları ekranının tek, immutable UI durumu. */
data class StrengthStandardsUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val data: StrengthStandardsData? = null,
)

/**
 * Kuvvet Standartları ekranının durum tutucusu.
 *
 * Profil (`AppPreferencesStore`) eksikse [StrengthStandardsData.profileCheck]
 * eksik alanları taşır; ekran Ayarlar'a yönlendiren kartı gösterir.
 */
class StrengthStandardsViewModel(
    private val loadInput: suspend () -> StrengthStandardsLoadInput,
    private val clock: () -> Long = System::currentTimeMillis,
    private val engine: StrengthStandardsEngine,
    private val presenter: StrengthStandardsPresenter = StrengthStandardsPresenter(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(StrengthStandardsUiState())
    val uiState: StateFlow<StrengthStandardsUiState> = _uiState.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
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
                        sex = input.sex,
                        age = input.age,
                        bodyWeightKg = input.bodyWeightKg,
                        engine = engine,
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            data = data,
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Kuvvet standartları yüklenemedi.",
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
                    return StrengthStandardsViewModel(
                        loadInput = {
                            val preferences = container.appPreferencesStore.current()
                            StrengthStandardsLoadInput(
                                sessions = container.loadAnalysisSessions(),
                                sex = preferences.profileSex,
                                age = preferences.profileAge,
                                bodyWeightKg = preferences.profileBodyWeightKg,
                            )
                        },
                        clock = System::currentTimeMillis,
                        engine = container.strengthStandardsEngine,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

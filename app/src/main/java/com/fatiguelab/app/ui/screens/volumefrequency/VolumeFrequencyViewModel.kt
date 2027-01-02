package com.fatiguelab.app.ui.screens.volumefrequency

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.strength.VolumeFrequencyPresenter
import com.fatiguelab.app.domain.strength.VolumeFrequencySummary
import com.fatiguelab.app.domain.strength.VolumeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Hacim & Frekans ekranına yüklenen veri. */
data class VolumeFrequencyLoadInput(
    val sessions: List<TrainingSessionInput>,
    val mev: Int,
    val mrv: Int,
)

/** Hacim & Frekans ekranının tek, immutable UI durumu. */
data class VolumeFrequencyUiState(
    val isLoading: Boolean = true,
    val selectedWindow: VolumeWindow = VolumeWindow.DAYS_28,
    val summary: VolumeFrequencySummary? = null,
    val errorMessage: String? = null,
)

/**
 * Hacim & Frekans ekranının durum tutucusu.
 *
 * Pencere değişimi önbellekteki oturumlardan anında yeniden hesaplar; MEV/MRV
 * değerleri yükleme sırasında kullanıcı tercihlerinden gelir.
 */
class VolumeFrequencyViewModel(
    private val loadInput: suspend () -> VolumeFrequencyLoadInput,
    private val clock: () -> Long = System::currentTimeMillis,
    private val presenter: VolumeFrequencyPresenter = VolumeFrequencyPresenter(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(VolumeFrequencyUiState())
    val uiState: StateFlow<VolumeFrequencyUiState> = _uiState.asStateFlow()

    private var cachedInput: VolumeFrequencyLoadInput? = null

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    fun selectWindow(window: VolumeWindow) {
        if (_uiState.value.selectedWindow == window && _uiState.value.summary != null) return
        _uiState.update { it.copy(selectedWindow = window) }
        val input = cachedInput
        if (input != null) {
            _uiState.update { current ->
                current.copy(
                    summary = buildSummary(input, window),
                    errorMessage = null,
                )
            }
        } else {
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadInput() }
                .onSuccess { input ->
                    cachedInput = input
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            summary = buildSummary(input, current.selectedWindow),
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Hacim ve frekans verisi yüklenemedi.",
                        )
                    }
                }
        }
    }

    private fun buildSummary(
        input: VolumeFrequencyLoadInput,
        window: VolumeWindow,
    ): VolumeFrequencySummary = presenter.build(
        sessions = input.sessions,
        nowEpochMillis = clock(),
        window = window,
        mev = input.mev,
        mrv = input.mrv,
    )

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return VolumeFrequencyViewModel(
                        loadInput = {
                            val preferences = container.appPreferencesStore.current()
                            VolumeFrequencyLoadInput(
                                sessions = container.loadAnalysisSessions(),
                                mev = preferences.mev,
                                mrv = preferences.mrv,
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

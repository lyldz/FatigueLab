package com.fatiguelab.app.ui.screens.periodcompare

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.analytics.PeriodCompareEngine
import com.fatiguelab.app.domain.analytics.PeriodQuickSelect
import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.PeriodComparison
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Dönem vs Dönem ekranının UI durumu. */
data class PeriodCompareUiState(
    val isLoading: Boolean = true,
    val selectedQuick: PeriodQuickSelect? = PeriodQuickSelect.DAYS_28,
    val comparison: PeriodComparison? = null,
    val errorMessage: String? = null,
)

/**
 * Dönem vs Dönem ekranının durum tutucusu. Hızlı 7/14/28/84 gün seçicileri
 * yanında `compareCustom` ile iki özel tarih aralığı da karşılaştırılabilir.
 */
class PeriodCompareViewModel(
    private val loadSessions: suspend () -> List<TrainingSessionInput>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val engine: PeriodCompareEngine = PeriodCompareEngine(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(PeriodCompareUiState())
    val uiState: StateFlow<PeriodCompareUiState> = _uiState.asStateFlow()

    private var cachedSessions: List<TrainingSessionInput>? = null

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    fun selectQuick(select: PeriodQuickSelect) {
        _uiState.update { it.copy(selectedQuick = select) }
        val sessions = cachedSessions
        if (sessions != null) {
            _uiState.update {
                it.copy(
                    comparison = engine.compareQuick(sessions, clock(), select.days),
                    errorMessage = null,
                )
            }
        } else {
            refresh()
        }
    }

    /** İki özel tarih aralığını karşılaştırır; hızlı seçim vurgusu kalkar. */
    fun compareCustom(current: DateRange, previous: DateRange) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, selectedQuick = null, errorMessage = null) }
            val sessions = cachedSessions ?: runCatching { loadSessions() }
                .onSuccess { cachedSessions = it }
                .getOrNull()
            if (sessions == null) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Dönem verileri yüklenemedi.")
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    comparison = engine.compareRanges(sessions, current, previous),
                )
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadSessions() }
                .onSuccess { sessions ->
                    cachedSessions = sessions
                    val quick = _uiState.value.selectedQuick ?: PeriodQuickSelect.DAYS_28
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            selectedQuick = quick,
                            comparison = engine.compareQuick(sessions, clock(), quick.days),
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Dönem verileri yüklenemedi.",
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
                    return PeriodCompareViewModel(
                        loadSessions = { container.loadAnalysisSessions() },
                        clock = System::currentTimeMillis,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

package com.fatiguelab.app.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.domain.aliases.AliasLinkResult
import com.fatiguelab.app.domain.aliases.AliasSuggestion
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.aliases.ExerciseAliases
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Takma ad ekranına yüklenen veri. */
data class ExerciseAliasesLoadInput(
    val names: List<String>,
    val aliases: List<ExerciseAlias>,
)

/** Egzersiz Takma Adları ekranının UI durumu. */
data class ExerciseAliasesUiState(
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val names: List<String> = emptyList(),
    val aliases: List<ExerciseAlias> = emptyList(),
    val suggestions: List<AliasSuggestion> = emptyList(),
    val selectedAlias: String? = null,
    val selectedCanonical: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * Egzersiz Takma Ad Eşleştirme ekranının durum tutucusu.
 *
 * Antrenmanlardaki özgün Liftosaur adları hiçbir zaman değiştirilmez; yalnızca
 * analiz için takma ad bağlantıları eklenir/geri alınır ve kalıcılaştırılır.
 */
class ExerciseAliasesViewModel(
    private val loadInput: suspend () -> ExerciseAliasesLoadInput,
    private val addAlias: suspend (String, String) -> AliasLinkResult,
    private val undoAlias: suspend (String) -> List<ExerciseAlias>,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExerciseAliasesUiState())
    val uiState: StateFlow<ExerciseAliasesUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun selectAlias(name: String?) {
        _uiState.update {
            it.copy(
                selectedAlias = name,
                selectedCanonical = it.selectedCanonical?.takeIf { canonical -> canonical != name },
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    fun selectCanonical(name: String?) {
        _uiState.update {
            it.copy(
                selectedCanonical = name,
                selectedAlias = it.selectedAlias?.takeIf { alias -> alias != name },
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    /** Seçili takma ad ve hedef adı doğrulayıp bağlar. */
    fun linkSelected() {
        val state = _uiState.value
        val alias = state.selectedAlias
        val canonical = state.selectedCanonical
        if (alias == null || canonical == null) {
            _uiState.update {
                it.copy(errorMessage = "Bağlamak için bir takma ad ve bir hedef ad seçin.")
            }
            return
        }
        link(alias, canonical)
    }

    /** Belirli iki adı bağlar (benzerlik önerisinden doğrudan çağrılabilir). */
    fun link(aliasName: String, canonicalName: String) {
        if (_uiState.value.isBusy) return
        val error = ExerciseAliases.validateLink(aliasName, canonicalName, _uiState.value.aliases)
        if (error != null) {
            _uiState.update { it.copy(errorMessage = error.messageTr, statusMessage = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            runCatching { addAlias(aliasName, canonicalName) }
                .onSuccess { result ->
                    when (result) {
                        is AliasLinkResult.Success -> {
                            _uiState.update { current ->
                                current.copy(
                                    isBusy = false,
                                    aliases = result.aliases,
                                    suggestions = ExerciseAliases.suggestAliases(
                                        choices = current.names,
                                        existing = result.aliases,
                                    ),
                                    selectedAlias = null,
                                    selectedCanonical = null,
                                    statusMessage = "Bağlantı kaydedildi; antrenman kayıtlarındaki özgün adlar değişmedi.",
                                )
                            }
                        }

                        is AliasLinkResult.Failure -> {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    errorMessage = result.error.messageTr,
                                )
                            }
                        }
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = error.message ?: "Takma ad kaydedilemedi.",
                        )
                    }
                }
        }
    }

    /** Kaynak adın bağlantısını geri alır (undo). */
    fun undo(aliasName: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            runCatching { undoAlias(aliasName) }
                .onSuccess { aliases ->
                    _uiState.update { current ->
                        current.copy(
                            isBusy = false,
                            aliases = aliases,
                            suggestions = ExerciseAliases.suggestAliases(
                                choices = current.names,
                                existing = aliases,
                            ),
                            selectedAlias = current.selectedAlias?.takeIf { selected ->
                                aliases.none { it.aliasName == selected }
                            },
                            statusMessage = "Bağlantı geri alındı.",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = error.message ?: "Bağlantı geri alınamadı.",
                        )
                    }
                }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { loadInput() }
                .onSuccess { input ->
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            names = input.names,
                            aliases = input.aliases,
                            suggestions = ExerciseAliases.suggestAliases(
                                choices = input.names,
                                existing = input.aliases,
                            ),
                            selectedAlias = current.selectedAlias?.takeIf { it in input.names },
                            selectedCanonical = current.selectedCanonical?.takeIf { it in input.names },
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Egzersiz adları yüklenemedi.",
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
                    return ExerciseAliasesViewModel(
                        loadInput = {
                            val data = container.loadSessionDataSet()
                            val names = data.setsBySession.values
                                .asSequence()
                                .flatten()
                                .map { it.exerciseName.trim() }
                                .filter { it.isNotEmpty() }
                                .distinctBy { ExerciseAliases.identity(it) }
                                .sortedBy { it.lowercase() }
                                .toList()
                            ExerciseAliasesLoadInput(
                                names = names,
                                aliases = container.exerciseAliasStore.load(),
                            )
                        },
                        addAlias = { alias, canonical ->
                            container.exerciseAliasStore.addAlias(alias, canonical)
                        },
                        undoAlias = { alias ->
                            container.exerciseAliasStore.undoAlias(alias)
                        },
                    ) as T
                }
            }
        }
    }
}

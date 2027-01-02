package com.fatiguelab.app.ui.screens.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.importer.LiftosaurImportResult
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.domain.settings.ApiKeyValidation
import com.fatiguelab.app.domain.settings.LiftosaurApiKeyValidator
import com.fatiguelab.app.worker.FatigueWorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** İlk açılış karşılama ekranının UI durumu. */
data class OnboardingUiState(
    val apiKey: String = "",
    val isSubmitting: Boolean = false,
    val isImporting: Boolean = false,
    val apiKeyError: String? = null,
    val errorMessage: String? = null,
    val completed: Boolean = false,
)

/**
 * İlk açılışta veri kaynağı seçimini yönetir: Liftosaur API anahtarı
 * (`lftsk_`, [com.fatiguelab.app.data.security.SecureTokenStore] ile Keystore
 * şifreli) veya Demo Modu. Her iki seçim de işi bitince
 * `FatigueWorkScheduler.scheduleForCurrentMode` çağrılır.
 */
class OnboardingViewModel(
    private val activateApiKey: suspend (apiKey: String) -> Unit,
    private val activateDemoMode: suspend () -> Unit,
    private val scheduleWork: suspend () -> Unit = {},
    private val syncAfterApiConnect: suspend () -> String? = { null },
    private val importJson: suspend (String) -> LiftosaurImportResult = {
        LiftosaurImportResult.Failure("Liftosaur JSON içe aktarma yapılandırılmamış.")
    },
    private val afterJsonImport: suspend () -> Unit = {},
) : ViewModel() {
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun onApiKeyChange(value: String) {
        _uiState.update { it.copy(apiKey = value, apiKeyError = null, errorMessage = null) }
    }

    fun connectWithApiKey() {
        if (_uiState.value.isSubmitting) return
        val validation = LiftosaurApiKeyValidator.validate(_uiState.value.apiKey)
        if (validation is ApiKeyValidation.Invalid) {
            _uiState.update { it.copy(apiKeyError = validation.messageTr, errorMessage = null) }
            return
        }
        val key = (validation as ApiKeyValidation.Valid).trimmedKey
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, apiKeyError = null, errorMessage = null) }
            runCatching {
                activateApiKey(key)
                // Anahtar kaydı sonrası ilk senkron; ağ hatası onboarding'i
                // kilitlemez, kullanıcı Genel Bakış'tan yenileyebilir.
                runCatching { syncAfterApiConnect() }
                scheduleWork()
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false, apiKey = "", completed = true) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = error.message ?: "Liftosaur bağlantısı kurulamadı.",
                    )
                }
            }
        }
    }

    fun startDemoMode() {
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, apiKeyError = null, errorMessage = null)
            }
            runCatching {
                activateDemoMode()
                scheduleWork()
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false, completed = true) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = error.message ?: "Demo Modu başlatılamadı.",
                    )
                }
            }
        }
    }

    /**
     * API anahtarı olmayan kullanıcılar için çevrimdışı Liftosaur JSON içe
     * aktarma. Başarıda yerel mod (ağsız WorkManager işi) etkinleştirilir ve
     * onboarding tamamlanır; hatalı dosyada veritabanı korunur, onboarding
     * tamamlanmaz ve Türkçe hata gösterilir.
     */
    fun importLiftosaurJson(content: String) {
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    isImporting = true,
                    apiKeyError = null,
                    errorMessage = null,
                )
            }
            runCatching {
                when (val result = importJson(content)) {
                    is LiftosaurImportResult.Success -> afterJsonImport()
                    is LiftosaurImportResult.Failure -> throw IllegalStateException(result.message)
                }
                scheduleWork()
            }.onSuccess {
                _uiState.update {
                    it.copy(isSubmitting = false, isImporting = false, completed = true)
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        isImporting = false,
                        errorMessage = error.message ?: "Liftosaur JSON dosyası içe aktarılamadı.",
                    )
                }
            }
        }
    }

    /** SAF dosya okuma hatasını kullanıcıya gösterir. */
    fun onImportFileError(message: String) {
        _uiState.update {
            it.copy(
                isSubmitting = false,
                isImporting = false,
                errorMessage = message,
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
                    return OnboardingViewModel(
                        activateApiKey = { apiKey ->
                            container.tokenStore.saveToken(apiKey)
                            container.appPreferencesStore.setDemoModeEnabled(false)
                        },
                        activateDemoMode = {
                            val result = container.mockRepository.seedDemoData()
                            if (result is SyncResult.Failure) {
                                throw IllegalStateException(result.message)
                            }
                            container.appPreferencesStore.setOnboardingCompleted(true)
                            runCatching { container.refreshFatigueSnapshotLocally() }
                            container.notifyDataChanged()
                        },
                        scheduleWork = {
                            FatigueWorkScheduler.scheduleForCurrentMode(
                                context = appContext,
                                appPreferencesStore = container.appPreferencesStore,
                                periodic = true,
                            )
                        },
                        syncAfterApiConnect = {
                            val syncError = runCatching {
                                when (val result = container.currentRepository().sync()) {
                                    is SyncResult.Success -> null
                                    is SyncResult.Failure -> result.message
                                }
                            }.getOrElse { error -> error.message }
                            runCatching { container.refreshFatigueSnapshotLocally() }
                            container.notifyDataChanged()
                            // Onboarding kapısı tercihlere bağlıdır; senkron denemesinden
                            // sonra tamamlanır ki Genel Bakış boş Room ile açılmasın.
                            // Ağ hatası kurulumu kilitlemez.
                            container.appPreferencesStore.setOnboardingCompleted(true)
                            syncError
                        },
                        importJson = { content -> container.jsonImporter.importText(content) },
                        afterJsonImport = {
                            container.appPreferencesStore.setDemoModeEnabled(true)
                            container.appPreferencesStore.setOnboardingCompleted(true)
                            runCatching { container.refreshFatigueSnapshotLocally() }
                            container.notifyDataChanged()
                        },
                    ) as T
                }
            }
        }
    }
}

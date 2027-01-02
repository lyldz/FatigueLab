package com.fatiguelab.app.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.importer.LiftosaurImportResult
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.navigation.ModuleVisibility
import com.fatiguelab.app.domain.navigation.ModuleVisibilityPreferences
import com.fatiguelab.app.domain.settings.ApiKeyValidation
import com.fatiguelab.app.domain.settings.LiftosaurApiKeyValidator
import com.fatiguelab.app.domain.settings.ProfileInput
import com.fatiguelab.app.domain.settings.ProfileValidation
import com.fatiguelab.app.domain.settings.ProfileValidator
import com.fatiguelab.app.domain.settings.ThresholdValidation
import com.fatiguelab.app.domain.settings.TrainingThresholds
import com.fatiguelab.app.worker.FatigueWorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Ayarlar ekranının başlangıç yüklemesi. */
data class SettingsLoadState(
    val preferences: AppPreferences,
    val tokenPresent: Boolean,
)

/** Ayarlar ekranının tek, immutable UI durumu. */
data class SettingsUiState(
    val isLoading: Boolean = true,
    val preferences: AppPreferences = AppPreferences(),
    val tokenPresent: Boolean = false,
    val apiKeyInput: String = "",
    val apiKeyError: String? = null,
    val profileSex: Sex? = null,
    val profileAge: String = "",
    val profileWeightKg: String = "",
    val mevText: String = TrainingThresholds.DEFAULT_MEV.toString(),
    val mrvText: String = TrainingThresholds.DEFAULT_MRV.toString(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isBusy: Boolean = false,
    val isSyncing: Boolean = false,
    val isImporting: Boolean = false,
) {
    val isDemoMode: Boolean get() = preferences.demoModeEnabled
    val dataSourceLabel: String get() = if (preferences.demoModeEnabled) "Demo Modu" else "Liftosaur API"
}

/**
 * JSON içe aktarma başarı özetinin kaynak modu netliğini üreten saf yardımcı.
 *
 * İçe aktarma veritabanına her zaman yerel yazar; kullanıcının kayıtlı API
 * anahtarı silinmez. Aktif kaynak Liftosaur API ise kullanıcıya çevrimdışı
 * yerel mod (Demo Modu) seçeneği açıkça hatırlatılır.
 */
internal object SettingsImportSummary {
    fun compose(
        baseMessage: String,
        demoModeEnabled: Boolean,
        tokenPresent: Boolean,
    ): String = when {
        demoModeEnabled ->
            "$baseMessage • Aktif kaynak: Demo Modu (yerel/çevrimdışı)."

        tokenPresent ->
            "$baseMessage • Aktif kaynak: Liftosaur API. İçe aktarılan veriler yerel olarak kaydedildi; " +
                "çevrimdışı kullanmak için Demo Modu'na geçin. Kayıtlı API anahtarınız silinmez."

        else ->
            "$baseMessage • Aktif kaynak: Liftosaur API (kayıtlı anahtar yok). İçe aktarılan veriler " +
                "yerel olarak kaydedildi; çevrimdışı kullanmak için Demo Modu'na geçin."
    }
}

/**
 * Ayarlar ekranının durum tutucusu:
 * - Veri kaynağı (Demo ↔ Liftosaur API) geçişinde `scheduleForCurrentMode`
 *   yeniden çağrılır.
 * - Profil (cinsiyet, yaş, vücut ağırlığı), MEV/MRV (güvenli sınır doğrulamalı)
 *   ve modül görünürlüğü tercihleri doğrulanıp kalıcılaştırılır.
 * - API anahtarı `lftsk_` biçim doğrulamasından geçer; açık metin state'te
 *   tutulmaz (başarılı kayıttan sonra input temizlenir).
 */
class SettingsViewModel(
    private val loadState: suspend () -> SettingsLoadState,
    private val saveApiKey: suspend (String) -> Unit,
    private val useDemoMode: suspend () -> Unit,
    private val setProfile: suspend (ProfileInput) -> Unit,
    private val setThresholds: suspend (Int, Int) -> Unit,
    private val setModuleVisibility: suspend (ModuleVisibilityPreferences) -> Unit,
    private val performSync: suspend () -> String? = { null },
    private val scheduleWork: suspend () -> Unit = {},
    private val importJson: suspend (String) -> LiftosaurImportResult = {
        LiftosaurImportResult.Failure("Liftosaur JSON içe aktarma yapılandırılmamış.")
    },
    private val afterImport: suspend (LiftosaurImportResult.Success) -> Unit = {},
    private val notifyDataChanged: () -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        reload(syncFields = true)
    }

    fun onApiKeyChange(value: String) {
        _uiState.update { it.copy(apiKeyInput = value, apiKeyError = null, errorMessage = null) }
    }

    fun onProfileSexChange(sex: Sex) {
        _uiState.update { it.copy(profileSex = sex, errorMessage = null, statusMessage = null) }
    }

    fun onProfileAgeChange(value: String) {
        _uiState.update { it.copy(profileAge = value, errorMessage = null, statusMessage = null) }
    }

    fun onProfileWeightChange(value: String) {
        _uiState.update { it.copy(profileWeightKg = value, errorMessage = null, statusMessage = null) }
    }

    fun onMevChange(value: String) {
        _uiState.update { it.copy(mevText = value, errorMessage = null, statusMessage = null) }
    }

    fun onMrvChange(value: String) {
        _uiState.update { it.copy(mrvText = value, errorMessage = null, statusMessage = null) }
    }

    /** Liftosaur API anahtarını doğrular, şifreli kaydeder ve yeni modu zamanlar. */
    fun connectWithApiKey() {
        if (_uiState.value.isBusy) return
        val validation = LiftosaurApiKeyValidator.validate(_uiState.value.apiKeyInput)
        if (validation is ApiKeyValidation.Invalid) {
            _uiState.update { it.copy(apiKeyError = validation.messageTr, errorMessage = null) }
            return
        }
        val key = (validation as ApiKeyValidation.Valid).trimmedKey
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, apiKeyError = null, errorMessage = null, statusMessage = null)
            }
            runCatching {
                saveApiKey(key)
                scheduleWork()
                performSync()
            }.onSuccess { syncError ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        apiKeyInput = "",
                        statusMessage = if (syncError == null) {
                            "Liftosaur API anahtarı güvenle kaydedildi ve veriler senkronize edildi."
                        } else {
                            "API anahtarı kaydedildi; ancak senkronizasyon başarısız oldu."
                        },
                        errorMessage = syncError,
                    )
                }
                reload(syncFields = false)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = error.message ?: "API anahtarı kaydedilemedi.",
                    )
                }
            }
        }
    }

    /** Demo Modu'na geçer, örnek veriyi yükler ve işi yerel moda göre yeniden zamanlar. */
    fun startDemoMode() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, apiKeyError = null, errorMessage = null, statusMessage = null)
            }
            runCatching {
                useDemoMode()
                scheduleWork()
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Demo Modu etkinleştirildi ve örnek antrenman verileri yüklendi.",
                    )
                }
                reload(syncFields = false)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = error.message ?: "Demo Modu etkinleştirilemedi.",
                    )
                }
            }
        }
    }

    /** Profil alanlarını doğrular ve kalıcılaştırır. */
    fun saveProfile() {
        if (_uiState.value.isBusy) return
        val state = _uiState.value
        when (val validation = ProfileValidator.validate(state.profileSex, state.profileAge, state.profileWeightKg)) {
            is ProfileValidation.Invalid -> {
                _uiState.update {
                    it.copy(errorMessage = validation.messageTr, statusMessage = null)
                }
            }

            is ProfileValidation.Valid -> {
                viewModelScope.launch {
                    _uiState.update {
                        it.copy(isBusy = true, errorMessage = null, statusMessage = null)
                    }
                    runCatching { setProfile(validation.profile) }
                        .onSuccess {
                            notifyDataChanged()
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    statusMessage = "Profil kaydedildi.",
                                )
                            }
                            reload(syncFields = true)
                        }
                        .onFailure { error ->
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    errorMessage = error.message ?: "Profil kaydedilemedi.",
                                )
                            }
                        }
                }
            }
        }
    }

    /** MEV/MRV eşiklerini güvenli sınırlara göre doğrular ve kaydeder. */
    fun saveThresholds() {
        if (_uiState.value.isBusy) return
        val state = _uiState.value
        when (val validation = TrainingThresholds.validate(state.mevText, state.mrvText)) {
            is ThresholdValidation.Invalid -> {
                _uiState.update {
                    it.copy(errorMessage = validation.messageTr, statusMessage = null)
                }
            }

            is ThresholdValidation.Valid -> {
                viewModelScope.launch {
                    _uiState.update {
                        it.copy(isBusy = true, errorMessage = null, statusMessage = null)
                    }
                    runCatching {
                        setThresholds(validation.thresholds.mev, validation.thresholds.mrv)
                    }.onSuccess {
                        notifyDataChanged()
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusMessage = "MEV/MRV eşikleri kaydedildi.",
                            )
                        }
                        reload(syncFields = true)
                    }.onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                errorMessage = error.message ?: "Eşikler kaydedilemedi.",
                            )
                        }
                    }
                }
            }
        }
    }

    fun resetThresholds() {
        _uiState.update {
            it.copy(
                mevText = TrainingThresholds.DEFAULT_MEV.toString(),
                mrvText = TrainingThresholds.DEFAULT_MRV.toString(),
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun setRacesVisibility(visibility: ModuleVisibility) {
        updateModuleVisibility { it.copy(races = visibility) }
    }

    fun setHiitVisibility(visibility: ModuleVisibility) {
        updateModuleVisibility { it.copy(hiit = visibility) }
    }

    fun syncNow() {
        if (_uiState.value.isSyncing) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSyncing = true, errorMessage = null, statusMessage = null)
            }
            runCatching { performSync() }
                .onSuccess { syncError ->
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            errorMessage = syncError,
                            statusMessage = if (syncError == null) "Senkronizasyon tamamlandı." else null,
                        )
                    }
                    reload(syncFields = false)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            errorMessage = error.message ?: "Senkronizasyon başarısız.",
                        )
                    }
                }
        }
    }

    /**
     * SAF ile seçilen Liftosaur JSON metnini içe aktarır. Başarılı içe aktarmada
     * Türkçe özet (`X yeni antrenman eklendi, Y mükerrer atlandı`) gösterilir,
     * yorgunluk önbelleği/modül bayrakları tazelenir; hatalı dosyada mevcut
     * veritabanı korunur ve hata mesajı gösterilir.
     */
    fun importLiftosaurJson(content: String) {
        if (_uiState.value.isBusy || _uiState.value.isImporting) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    apiKeyError = null,
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            val result = runCatching { importJson(content) }.getOrElse { error ->
                LiftosaurImportResult.Failure(error.message ?: "Liftosaur JSON içe aktarılamadı.")
            }
            when (result) {
                is LiftosaurImportResult.Success -> {
                    runCatching { afterImport(result) }
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            statusMessage = SettingsImportSummary.compose(
                                baseMessage = result.message,
                                demoModeEnabled = it.preferences.demoModeEnabled,
                                tokenPresent = it.tokenPresent,
                            ),
                        )
                    }
                    reload(syncFields = false)
                }

                is LiftosaurImportResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    /** Dosya okuma (SAF) hatasını kullanıcıya gösterir. */
    fun onImportFileError(message: String) {
        _uiState.update {
            it.copy(
                isImporting = false,
                errorMessage = message,
                statusMessage = null,
            )
        }
    }

    private fun updateModuleVisibility(
        transform: (ModuleVisibilityPreferences) -> ModuleVisibilityPreferences,
    ) {
        val current = _uiState.value.preferences.moduleVisibility
        val next = transform(current)
        // Anında UI geri bildirimi; kalıcı yazım arka planda tamamlanır.
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    racesVisibility = next.races,
                    hiitVisibility = next.hiit,
                ),
                errorMessage = null,
                statusMessage = null,
            )
        }
        viewModelScope.launch {
            runCatching { setModuleVisibility(next) }
                .onSuccess { notifyDataChanged() }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            errorMessage = error.message ?: "Modül görünürlüğü kaydedilemedi.",
                        )
                    }
                    reload(syncFields = false)
                }
        }
    }

    private fun reload(syncFields: Boolean) {
        viewModelScope.launch {
            runCatching { loadState() }
                .onSuccess { loaded ->
                    _uiState.update { current ->
                        val prefs = loaded.preferences
                        current.copy(
                            isLoading = false,
                            preferences = prefs,
                            tokenPresent = loaded.tokenPresent,
                            profileSex = if (syncFields) {
                                prefs.profileSex ?: current.profileSex
                            } else {
                                current.profileSex
                            },
                            profileAge = if (syncFields) {
                                prefs.profileAge?.toString().orEmpty()
                            } else {
                                current.profileAge
                            },
                            profileWeightKg = if (syncFields) {
                                prefs.profileBodyWeightKg
                                    ?.let(ProfileValidator::formatBodyWeight)
                                    .orEmpty()
                            } else {
                                current.profileWeightKg
                            },
                            mevText = if (syncFields) prefs.mev.toString() else current.mevText,
                            mrvText = if (syncFields) prefs.mrv.toString() else current.mrvText,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Ayarlar yüklenemedi.",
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
                    return SettingsViewModel(
                        loadState = {
                            SettingsLoadState(
                                preferences = container.appPreferencesStore.current(),
                                tokenPresent = container.tokenStore.hasToken(),
                            )
                        },
                        saveApiKey = { apiKey ->
                            container.tokenStore.saveToken(apiKey)
                            container.appPreferencesStore.setDemoModeEnabled(false)
                            container.appPreferencesStore.setOnboardingCompleted(true)
                        },
                        useDemoMode = {
                            val result = container.mockRepository.seedDemoData()
                            if (result is SyncResult.Failure) {
                                throw IllegalStateException(result.message)
                            }
                            container.appPreferencesStore.setOnboardingCompleted(true)
                            runCatching { container.refreshFatigueSnapshotLocally() }
                            container.notifyDataChanged()
                        },
                        setProfile = { profile ->
                            container.appPreferencesStore.setProfile(
                                sex = profile.sex,
                                age = profile.age,
                                bodyWeightKg = profile.bodyWeightKg,
                            )
                        },
                        setThresholds = { mev, mrv ->
                            container.appPreferencesStore.setThresholds(mev, mrv)
                        },
                        setModuleVisibility = { visibility ->
                            container.appPreferencesStore.setModuleVisibility(
                                races = visibility.races,
                                hiit = visibility.hiit,
                            )
                        },
                        performSync = {
                            when (val result = container.currentRepository().sync()) {
                                is SyncResult.Success -> {
                                    runCatching { container.refreshFatigueSnapshotLocally() }
                                    null
                                }
                                is SyncResult.Failure -> result.message
                            }
                        },
                        scheduleWork = {
                            FatigueWorkScheduler.scheduleForCurrentMode(
                                context = appContext,
                                appPreferencesStore = container.appPreferencesStore,
                                periodic = true,
                            )
                        },
                        importJson = { content ->
                            container.jsonImporter.importText(content)
                        },
                        afterImport = {
                            runCatching { container.refreshFatigueSnapshotLocally() }
                            container.notifyDataChanged()
                            FatigueWorkScheduler.scheduleForCurrentMode(
                                context = appContext,
                                appPreferencesStore = container.appPreferencesStore,
                                periodic = true,
                            )
                        },
                        notifyDataChanged = { container.notifyDataChanged() },
                    ) as T
                }
            }
        }
    }
}

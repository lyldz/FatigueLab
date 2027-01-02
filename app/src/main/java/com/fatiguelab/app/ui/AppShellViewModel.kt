package com.fatiguelab.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.navigation.DrawerContent
import com.fatiguelab.app.domain.navigation.ModuleRecordFlags
import com.fatiguelab.app.domain.navigation.buildDrawerContent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Uygulama kabuğunun (onboarding kapısı + Drawer) tek UI durumu. */
data class AppShellUiState(
    val isLoading: Boolean = true,
    val preferences: AppPreferences = AppPreferences(),
    val moduleRecords: ModuleRecordFlags = ModuleRecordFlags.NONE,
    val tokenPresent: Boolean = false,
) {
    val needsOnboarding: Boolean get() = !isLoading && !preferences.onboardingCompleted

    val drawerContent: DrawerContent
        get() = buildDrawerContent(
            preferences = preferences.moduleVisibility,
            records = moduleRecords,
        )
}

/**
 * Tercihleri (onboarding, modül görünürlüğü) ve Aşama 7 kayıt ipuçlarını
 * gözlemleyen kabuk ViewModel'i. Tercih değişiklikleri (ör. Ayarlar'da HIIT
 * görünürlüğü) Drawer'ı anında yeniden hesaplar.
 */
class AppShellViewModel(
    preferencesFlow: Flow<AppPreferences>,
    private val loadModuleRecords: suspend () -> ModuleRecordFlags = { ModuleRecordFlags.NONE },
    private val hasToken: suspend () -> Boolean = { false },
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(AppShellUiState())
    val uiState: StateFlow<AppShellUiState> = _uiState.asStateFlow()

    private var records: ModuleRecordFlags = ModuleRecordFlags.NONE
    private var recordsLoaded = false

    init {
        viewModelScope.launch {
            preferencesFlow.collect { preferences ->
                if (!recordsLoaded) {
                    records = runCatching { loadModuleRecords() }.getOrDefault(ModuleRecordFlags.NONE)
                    recordsLoaded = true
                }
                val token = runCatching { hasToken() }.getOrDefault(false)
                _uiState.value = AppShellUiState(
                    isLoading = false,
                    preferences = preferences,
                    moduleRecords = records,
                    tokenPresent = token,
                )
            }
        }
        viewModelScope.launch {
            // İlk (mevcut) sürüm değerini atla; sonraki her değişiklikte
            // modül bayraklarını (yarış/HIIT kayıt sayıları) yeniden yükle.
            dataRevisionFlow.drop(1).collect {
                records = runCatching { loadModuleRecords() }.getOrDefault(ModuleRecordFlags.NONE)
                recordsLoaded = true
                _uiState.update { it.copy(moduleRecords = records) }
            }
        }
    }

    /** Aşama 7 kayıt ipuçlarını yeniden tarar (ör. yeni senkronizasyondan sonra). */
    fun refreshModuleRecords() {
        viewModelScope.launch {
            records = runCatching { loadModuleRecords() }.getOrDefault(ModuleRecordFlags.NONE)
            recordsLoaded = true
            _uiState.value = _uiState.value.copy(moduleRecords = records)
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return AppShellViewModel(
                        preferencesFlow = container.appPreferencesStore.preferencesFlow,
                        loadModuleRecords = { container.loadModuleRecordFlags() },
                        hasToken = { container.tokenStore.hasToken() },
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }
    }
}

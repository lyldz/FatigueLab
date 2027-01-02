package com.fatiguelab.app.data.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Uygulama tercihlerinin anlık görüntüsü. */
data class AppPreferences(
    val onboardingCompleted: Boolean = false,
    val demoModeEnabled: Boolean = false,
    val recoverySpeedMultiplier: Float = AppPreferencesStore.DEFAULT_RECOVERY_SPEED_MULTIPLIER,
    val lastSyncEpochMillis: Long = 0L,
)

/**
 * Uygulama tercihlerini DataStore Preferences'ta tutar:
 * `onboardingCompleted`, `demoModeEnabled`, `recoverySpeedMultiplier` (0.8–1.2,
 * varsayılan 1.0), `lastSyncEpochMillis`.
 */
class AppPreferencesStore(
    private val preferences: DataStore<Preferences>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val preferencesFlow: Flow<AppPreferences> = preferences.data
        .map { prefs -> prefs.toAppPreferences() }
        .distinctUntilChanged()

    val onboardingCompleted: Flow<Boolean> =
        preferencesFlow.map { it.onboardingCompleted }.distinctUntilChanged()

    val demoModeEnabled: Flow<Boolean> =
        preferencesFlow.map { it.demoModeEnabled }.distinctUntilChanged()

    val recoverySpeedMultiplier: Flow<Float> =
        preferencesFlow.map { it.recoverySpeedMultiplier }.distinctUntilChanged()

    val lastSyncEpochMillis: Flow<Long> =
        preferencesFlow.map { it.lastSyncEpochMillis }.distinctUntilChanged()

    suspend fun current(): AppPreferences = preferences.data.first().toAppPreferences()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        preferences.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setDemoModeEnabled(enabled: Boolean) {
        preferences.edit { it[KEY_DEMO_MODE_ENABLED] = enabled }
    }

    /** Değeri 0.8–1.2 aralığına kırpar; NaN/∞ durumunda varsayılan 1.0 kullanılır. */
    suspend fun setRecoverySpeedMultiplier(multiplier: Float) {
        preferences.edit { it[KEY_RECOVERY_SPEED_MULTIPLIER] = clampMultiplier(multiplier) }
    }

    suspend fun setLastSyncEpochMillis(epochMillis: Long) {
        preferences.edit { it[KEY_LAST_SYNC_EPOCH_MILLIS] = epochMillis.coerceAtLeast(0L) }
    }

    private fun Preferences.toAppPreferences(): AppPreferences = AppPreferences(
        onboardingCompleted = this[KEY_ONBOARDING_COMPLETED] ?: false,
        demoModeEnabled = this[KEY_DEMO_MODE_ENABLED] ?: false,
        recoverySpeedMultiplier = clampMultiplier(
            this[KEY_RECOVERY_SPEED_MULTIPLIER] ?: DEFAULT_RECOVERY_SPEED_MULTIPLIER,
        ),
        lastSyncEpochMillis = (this[KEY_LAST_SYNC_EPOCH_MILLIS] ?: 0L).coerceAtLeast(0L),
    )

    companion object {
        const val PREF_NAME = "fatiguelab_preferences"
        const val MIN_RECOVERY_SPEED_MULTIPLIER = 0.8f
        const val MAX_RECOVERY_SPEED_MULTIPLIER = 1.2f
        const val DEFAULT_RECOVERY_SPEED_MULTIPLIER = 1.0f

        val KEY_ONBOARDING_COMPLETED: Preferences.Key<Boolean> =
            booleanPreferencesKey("onboarding_completed")
        val KEY_DEMO_MODE_ENABLED: Preferences.Key<Boolean> =
            booleanPreferencesKey("demo_mode_enabled")
        val KEY_RECOVERY_SPEED_MULTIPLIER: Preferences.Key<Float> =
            floatPreferencesKey("recovery_speed_multiplier")
        val KEY_LAST_SYNC_EPOCH_MILLIS: Preferences.Key<Long> =
            longPreferencesKey("last_sync_epoch_millis")

        fun clampMultiplier(value: Float): Float {
            if (value.isNaN() || value.isInfinite()) return DEFAULT_RECOVERY_SPEED_MULTIPLIER
            return value.coerceIn(MIN_RECOVERY_SPEED_MULTIPLIER, MAX_RECOVERY_SPEED_MULTIPLIER)
        }
    }
}

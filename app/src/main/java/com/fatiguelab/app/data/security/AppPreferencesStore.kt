package com.fatiguelab.app.data.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.navigation.ModuleVisibility
import com.fatiguelab.app.domain.navigation.ModuleVisibilityPreferences
import com.fatiguelab.app.domain.settings.ProfileValidator
import com.fatiguelab.app.domain.settings.TrainingThresholds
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
    val profileSex: Sex? = null,
    val profileAge: Int? = null,
    val profileBodyWeightKg: Double? = null,
    val mev: Int = TrainingThresholds.DEFAULT_MEV,
    val mrv: Int = TrainingThresholds.DEFAULT_MRV,
    val racesVisibility: ModuleVisibility = ModuleVisibility.AUTO,
    val hiitVisibility: ModuleVisibility = ModuleVisibility.AUTO,
) {
    /** Yan menü modül görünürlüğü tercihleri. */
    val moduleVisibility: ModuleVisibilityPreferences
        get() = ModuleVisibilityPreferences(
            races = racesVisibility,
            hiit = hiitVisibility,
        )

    val hasProfile: Boolean
        get() = profileSex != null && profileAge != null && profileBodyWeightKg != null
}

/**
 * Uygulama tercihlerini DataStore Preferences'ta tutar:
 * `onboardingCompleted`, `demoModeEnabled`, `recoverySpeedMultiplier` (0.8–1.2,
 * varsayılan 1.0), `lastSyncEpochMillis`; Aşama 5 ile profil (cinsiyet, yaş,
 * vücut ağırlığı), MEV/MRV eşikleri (varsayılan 10/20) ve modül görünürlüğü
 * (`Yarışlar & Müsabakalar`, `HIIT`; varsayılan `AUTO`).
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

    val moduleVisibility: Flow<ModuleVisibilityPreferences> =
        preferencesFlow.map { it.moduleVisibility }.distinctUntilChanged()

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

    /** Profili tek atomik yazımda günceller; `null` alanlar temizlenir. */
    suspend fun setProfile(
        sex: Sex?,
        age: Int?,
        bodyWeightKg: Double?,
    ) {
        preferences.edit { prefs ->
            if (sex == null) {
                prefs.remove(KEY_PROFILE_SEX)
            } else {
                prefs[KEY_PROFILE_SEX] = sex.key
            }
            if (age == null) {
                prefs.remove(KEY_PROFILE_AGE)
            } else {
                prefs[KEY_PROFILE_AGE] = ProfileValidator.clampAge(age)
            }
            if (bodyWeightKg == null || !bodyWeightKg.isFinite()) {
                prefs.remove(KEY_PROFILE_BODY_WEIGHT_KG)
            } else {
                prefs[KEY_PROFILE_BODY_WEIGHT_KG] =
                    ProfileValidator.clampBodyWeight(bodyWeightKg).toFloat()
            }
        }
    }

    suspend fun setProfileSex(sex: Sex?) {
        preferences.edit { prefs ->
            if (sex == null) prefs.remove(KEY_PROFILE_SEX) else prefs[KEY_PROFILE_SEX] = sex.key
        }
    }

    suspend fun setProfileAge(age: Int?) {
        preferences.edit { prefs ->
            if (age == null) {
                prefs.remove(KEY_PROFILE_AGE)
            } else {
                prefs[KEY_PROFILE_AGE] = ProfileValidator.clampAge(age)
            }
        }
    }

    suspend fun setProfileBodyWeightKg(bodyWeightKg: Double?) {
        preferences.edit { prefs ->
            if (bodyWeightKg == null || !bodyWeightKg.isFinite()) {
                prefs.remove(KEY_PROFILE_BODY_WEIGHT_KG)
            } else {
                prefs[KEY_PROFILE_BODY_WEIGHT_KG] =
                    ProfileValidator.clampBodyWeight(bodyWeightKg).toFloat()
            }
        }
    }

    /** MEV/MRV eşiklerini güvenli sınırlara kırparak yazar (10/20 varsayılan). */
    suspend fun setThresholds(mev: Int, mrv: Int) {
        val safe = TrainingThresholds.sanitize(mev, mrv)
        preferences.edit { prefs ->
            prefs[KEY_MEV] = safe.mev
            prefs[KEY_MRV] = safe.mrv
        }
    }

    suspend fun setModuleVisibility(
        races: ModuleVisibility,
        hiit: ModuleVisibility,
    ) {
        preferences.edit { prefs ->
            prefs[KEY_RACES_VISIBILITY] = races.name
            prefs[KEY_HIIT_VISIBILITY] = hiit.name
        }
    }

    suspend fun setRacesVisibility(visibility: ModuleVisibility) {
        preferences.edit { prefs -> prefs[KEY_RACES_VISIBILITY] = visibility.name }
    }

    suspend fun setHiitVisibility(visibility: ModuleVisibility) {
        preferences.edit { prefs -> prefs[KEY_HIIT_VISIBILITY] = visibility.name }
    }

    private fun Preferences.toAppPreferences(): AppPreferences = AppPreferences(
        onboardingCompleted = this[KEY_ONBOARDING_COMPLETED] ?: false,
        demoModeEnabled = this[KEY_DEMO_MODE_ENABLED] ?: false,
        recoverySpeedMultiplier = clampMultiplier(
            this[KEY_RECOVERY_SPEED_MULTIPLIER] ?: DEFAULT_RECOVERY_SPEED_MULTIPLIER,
        ),
        lastSyncEpochMillis = (this[KEY_LAST_SYNC_EPOCH_MILLIS] ?: 0L).coerceAtLeast(0L),
        profileSex = Sex.fromString(this[KEY_PROFILE_SEX]),
        profileAge = this[KEY_PROFILE_AGE]?.let(ProfileValidator::clampAge),
        profileBodyWeightKg = this[KEY_PROFILE_BODY_WEIGHT_KG]
            ?.takeIf { it.isFinite() && it > 0f }
            ?.toDouble()
            ?.let(ProfileValidator::clampBodyWeight),
        mev = thresholdsFrom(this).mev,
        mrv = thresholdsFrom(this).mrv,
        racesVisibility = ModuleVisibility.fromStorage(this[KEY_RACES_VISIBILITY]),
        hiitVisibility = ModuleVisibility.fromStorage(this[KEY_HIIT_VISIBILITY]),
    )

    private fun thresholdsFrom(prefs: Preferences) = TrainingThresholds.sanitize(
        mev = prefs[KEY_MEV] ?: TrainingThresholds.DEFAULT_MEV,
        mrv = prefs[KEY_MRV] ?: TrainingThresholds.DEFAULT_MRV,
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
        val KEY_PROFILE_SEX: Preferences.Key<String> =
            stringPreferencesKey("profile_sex")
        val KEY_PROFILE_AGE: Preferences.Key<Int> =
            intPreferencesKey("profile_age")
        val KEY_PROFILE_BODY_WEIGHT_KG: Preferences.Key<Float> =
            floatPreferencesKey("profile_body_weight_kg")
        val KEY_MEV: Preferences.Key<Int> =
            intPreferencesKey("weekly_mev")
        val KEY_MRV: Preferences.Key<Int> =
            intPreferencesKey("weekly_mrv")
        val KEY_RACES_VISIBILITY: Preferences.Key<String> =
            stringPreferencesKey("module_races_visibility")
        val KEY_HIIT_VISIBILITY: Preferences.Key<String> =
            stringPreferencesKey("module_hiit_visibility")

        fun clampMultiplier(value: Float): Float {
            if (value.isNaN() || value.isInfinite()) return DEFAULT_RECOVERY_SPEED_MULTIPLIER
            return value.coerceIn(MIN_RECOVERY_SPEED_MULTIPLIER, MAX_RECOVERY_SPEED_MULTIPLIER)
        }
    }
}

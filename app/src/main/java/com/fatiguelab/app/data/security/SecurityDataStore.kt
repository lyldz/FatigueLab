package com.fatiguelab.app.data.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.fatiguelab.app.data.aliases.ExerciseAliasStore
import com.fatiguelab.app.data.cache.DataStoreFatigueSnapshotCache
import com.fatiguelab.app.data.cache.FatigueSnapshotCache

/**
 * Uygulama genelinde tek bir DataStore Preferences kullanılır; hem güvenli
 * token alanları hem de uygulama tercihleri aynı dosyada tutulur.
 */
val Context.fatigueLabDataStore: DataStore<Preferences> by preferencesDataStore(
    name = AppPreferencesStore.PREF_NAME,
)

/** Üretim bağlaması için güvenli depo oluşturucuları. */
object SecurityFactory {
    fun createTokenStore(
        context: Context,
        cipher: TokenCipher = AndroidKeystoreTokenCipher(),
    ): SecureTokenStore = SecureTokenStore(
        preferences = context.applicationContext.fatigueLabDataStore,
        cipher = cipher,
    )

    fun createAppPreferencesStore(context: Context): AppPreferencesStore =
        AppPreferencesStore(context.applicationContext.fatigueLabDataStore)

    fun createFatigueSnapshotCache(context: Context): FatigueSnapshotCache =
        DataStoreFatigueSnapshotCache(context.applicationContext.fatigueLabDataStore)

    fun createExerciseAliasStore(context: Context): ExerciseAliasStore =
        ExerciseAliasStore(context.applicationContext.fatigueLabDataStore)
}

package com.fatiguelab.app.data.aliases

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.fatiguelab.app.domain.aliases.AliasLinkResult
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.aliases.ExerciseAliases
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class ExerciseAliasEnvelope(
    val version: Int = 1,
    val aliases: List<ExerciseAlias> = emptyList(),
)

/**
 * Egzersiz takma ad bağlantılarının yerel kalıcı deposu.
 *
 * DataStore Preferences içinde JSON zarfı olarak saklanır; bozuk/eksik veri
 * güvenli biçimde boş listeye düşer. Antrenman kayıtlarındaki özgün Liftosaur
 * adları asla değiştirilmez; yalnızca bu eşleme tablosu tutulur.
 */
class ExerciseAliasStore(
    private val preferences: DataStore<Preferences>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val aliasesFlow: Flow<List<ExerciseAlias>> = preferences.data
        .map { prefs -> decode(prefs[KEY_ALIASES]) }
        .distinctUntilChanged()

    suspend fun load(): List<ExerciseAlias> {
        val raw = preferences.data.first()[KEY_ALIASES]
        return decode(raw)
    }

    suspend fun save(aliases: List<ExerciseAlias>) {
        val encoded = withContext(dispatcher) {
            json.encodeToString(
                ExerciseAliasEnvelope.serializer(),
                ExerciseAliasEnvelope(aliases = aliases),
            )
        }
        preferences.edit { prefs -> prefs[KEY_ALIASES] = encoded }
    }

    /** Doğrulayıp yeni bağlantıyı kaydeder; hata durumunda disk değişmez. */
    suspend fun addAlias(
        aliasName: String,
        canonicalName: String,
    ): AliasLinkResult {
        val current = load()
        val result = ExerciseAliases.linkAlias(current, aliasName, canonicalName)
        if (result is AliasLinkResult.Success) {
            save(result.aliases)
        }
        return result
    }

    /** Kaynak adın bağlantısını geri alır ve güncel listeyi döndürür. */
    suspend fun undoAlias(aliasName: String): List<ExerciseAlias> {
        val current = load()
        val next = ExerciseAliases.undoAlias(current, aliasName)
        if (next != current) save(next)
        return next
    }

    suspend fun clear() {
        preferences.edit { prefs -> prefs.remove(KEY_ALIASES) }
    }

    private fun decode(raw: String?): List<ExerciseAlias> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ExerciseAliasEnvelope.serializer(), raw)
                .aliases
                .filter { it.aliasName.isNotBlank() && it.canonicalName.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    companion object {
        val KEY_ALIASES: Preferences.Key<String> =
            stringPreferencesKey("exercise_aliases_json")
    }
}

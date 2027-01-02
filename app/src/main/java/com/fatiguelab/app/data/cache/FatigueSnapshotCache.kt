package com.fatiguelab.app.data.cache

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import com.fatiguelab.app.domain.engine.MuscleFatigue
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** İşçinin hesapladığı son yorgunluk anlık görüntüsünü saklayan soyutlama. */
interface FatigueSnapshotCache {
    suspend fun save(snapshot: FatigueSnapshot, savedAtEpochMillis: Long)

    suspend fun load(): FatigueSnapshot?

    suspend fun lastSavedAtEpochMillis(): Long?

    suspend fun clear()
}

/**
 * [FatigueSnapshot]'ı mevcut `fatiguelab_preferences` DataStore'unda JSON olarak
 * saklar (`fatigue_snapshot_json`, `fatigue_snapshot_updated_at` anahtarları;
 * şifreli token alanlarına dokunmaz). Bozuk/eksik JSON'da güvenli `null` döner.
 */
class DataStoreFatigueSnapshotCache(
    private val preferences: DataStore<Preferences>,
) : FatigueSnapshotCache {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun save(snapshot: FatigueSnapshot, savedAtEpochMillis: Long) {
        val dto = CachedFatigueSnapshotDto(
            computedAtEpochMillis = snapshot.computedAtEpochMillis,
            recoverySpeedMultiplier = snapshot.recoverySpeedMultiplier,
            muscles = snapshot.muscles.values.map { muscle ->
                CachedMuscleFatigueDto(
                    muscleGroup = muscle.muscleGroup,
                    fatigue = muscle.fatigue,
                    fatiguePercent = muscle.fatiguePercent,
                    activeStimulus = muscle.activeStimulus,
                    lastTrainedEpochMillis = muscle.lastTrainedEpochMillis,
                    hoursSinceLastSet = muscle.hoursSinceLastSet,
                    estimatedRecoveryHours = muscle.estimatedRecoveryHours,
                    recovered = muscle.recovered,
                )
            },
        )
        val encoded = json.encodeToString(CachedFatigueSnapshotDto.serializer(), dto)
        preferences.edit { prefs ->
            prefs[KEY_SNAPSHOT_JSON] = encoded
            prefs[KEY_SAVED_AT] = savedAtEpochMillis.coerceAtLeast(0L)
        }
    }

    override suspend fun load(): FatigueSnapshot? {
        val prefs = preferences.data.first()
        val raw = prefs[KEY_SNAPSHOT_JSON]?.takeIf { it.isNotBlank() } ?: return null
        val dto = runCatching {
            json.decodeFromString(CachedFatigueSnapshotDto.serializer(), raw)
        }.getOrNull() ?: return null
        val muscles = LinkedHashMap<String, MuscleFatigue>()
        for (muscle in dto.muscles) {
            muscles[muscle.muscleGroup] = MuscleFatigue(
                muscleGroup = muscle.muscleGroup,
                fatigue = muscle.fatigue.coerceIn(0f, 1f),
                fatiguePercent = muscle.fatiguePercent.coerceIn(0f, 100f),
                activeStimulus = muscle.activeStimulus.coerceAtLeast(0.0),
                lastTrainedEpochMillis = muscle.lastTrainedEpochMillis,
                hoursSinceLastSet = muscle.hoursSinceLastSet,
                estimatedRecoveryHours = muscle.estimatedRecoveryHours.coerceAtLeast(0.0),
                recovered = muscle.recovered,
            )
        }
        return FatigueSnapshot(
            computedAtEpochMillis = dto.computedAtEpochMillis,
            recoverySpeedMultiplier = dto.recoverySpeedMultiplier,
            muscles = muscles,
        )
    }

    override suspend fun lastSavedAtEpochMillis(): Long? {
        val prefs = preferences.data.first()
        return prefs[KEY_SAVED_AT]
    }

    override suspend fun clear() {
        preferences.edit { prefs ->
            prefs.remove(KEY_SNAPSHOT_JSON)
            prefs.remove(KEY_SAVED_AT)
        }
    }

    companion object {
        val KEY_SNAPSHOT_JSON: Preferences.Key<String> =
            stringPreferencesKey("fatigue_snapshot_json")

        val KEY_SAVED_AT: Preferences.Key<Long> =
            longPreferencesKey("fatigue_snapshot_updated_at")
    }
}

@Serializable
private data class CachedFatigueSnapshotDto(
    val computedAtEpochMillis: Long,
    val recoverySpeedMultiplier: Float,
    val muscles: List<CachedMuscleFatigueDto>,
)

@Serializable
private data class CachedMuscleFatigueDto(
    val muscleGroup: String,
    val fatigue: Float,
    val fatiguePercent: Float,
    val activeStimulus: Double,
    val lastTrainedEpochMillis: Long? = null,
    val hoursSinceLastSet: Double? = null,
    val estimatedRecoveryHours: Double,
    val recovered: Boolean,
)

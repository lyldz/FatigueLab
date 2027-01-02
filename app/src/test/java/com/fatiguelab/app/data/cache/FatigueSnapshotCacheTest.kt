package com.fatiguelab.app.data.cache

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import com.fatiguelab.app.domain.engine.MuscleFatigue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FatigueSnapshotCacheTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var cache: DataStoreFatigueSnapshotCache

    @Before
    fun setUp() {
        val tempDir = temporaryFolder.newFolder("fatigue-cache")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempDir, "cache.preferences_pb") },
        )
        cache = DataStoreFatigueSnapshotCache(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun sampleSnapshot() = FatigueSnapshot(
        computedAtEpochMillis = 1_800_000_000_000L,
        recoverySpeedMultiplier = 1.1f,
        muscles = linkedMapOf(
            "Chest" to MuscleFatigue(
                muscleGroup = "Chest",
                fatigue = 0.34f,
                fatiguePercent = 34f,
                activeStimulus = 0.42,
                lastTrainedEpochMillis = 1_799_999_000_000L,
                hoursSinceLastSet = 0.25,
                estimatedRecoveryHours = 43.8,
                recovered = false,
            ),
            "Legs" to MuscleFatigue(
                muscleGroup = "Legs",
                fatigue = 0f,
                fatiguePercent = 0f,
                activeStimulus = 0.0,
                lastTrainedEpochMillis = null,
                hoursSinceLastSet = null,
                estimatedRecoveryHours = 0.0,
                recovered = true,
            ),
        ),
    )

    @Test
    fun saveAndLoad_roundTripsAllFields() = runBlocking {
        assertNull(cache.load())
        assertNull(cache.lastSavedAtEpochMillis())

        val snapshot = sampleSnapshot()
        cache.save(snapshot, 1_800_000_100_000L)

        val loaded = cache.load()!!
        assertEquals(snapshot.computedAtEpochMillis, loaded.computedAtEpochMillis)
        assertEquals(snapshot.recoverySpeedMultiplier, loaded.recoverySpeedMultiplier, 1e-6f)
        assertEquals(listOf("Chest", "Legs"), loaded.muscles.keys.toList())
        val chest = loaded.muscles.getValue("Chest")
        assertEquals("Chest", chest.muscleGroup)
        assertEquals(0.34f, chest.fatigue, 1e-6f)
        assertEquals(34f, chest.fatiguePercent, 1e-4f)
        assertEquals(0.42, chest.activeStimulus, 1e-9)
        assertEquals(1_799_999_000_000L, chest.lastTrainedEpochMillis)
        assertEquals(0.25, chest.hoursSinceLastSet!!, 1e-9)
        assertEquals(43.8, chest.estimatedRecoveryHours, 1e-9)
        assertFalse(chest.recovered)
        val legs = loaded.muscles.getValue("Legs")
        assertNull(legs.lastTrainedEpochMillis)
        assertNull(legs.hoursSinceLastSet)
        assertTrue(legs.recovered)
        assertEquals(1_800_000_100_000L, cache.lastSavedAtEpochMillis())
    }

    @Test
    fun saveOverwritesPreviousSnapshotAndUpdatesTimestamp() = runBlocking {
        cache.save(sampleSnapshot(), 100L)
        val updated = sampleSnapshot().copy(
            computedAtEpochMillis = 2_000L,
            recoverySpeedMultiplier = 0.8f,
            muscles = mapOf(
                "Chest" to MuscleFatigue(
                    muscleGroup = "Chest",
                    fatigue = 0.1f,
                    fatiguePercent = 10f,
                    activeStimulus = 0.105,
                    lastTrainedEpochMillis = 1_900L,
                    hoursSinceLastSet = 2.0,
                    estimatedRecoveryHours = 0.0,
                    recovered = true,
                ),
            ),
        )
        cache.save(updated, 2_100L)

        val loaded = cache.load()!!
        assertEquals(2_000L, loaded.computedAtEpochMillis)
        assertEquals(0.8f, loaded.recoverySpeedMultiplier, 1e-6f)
        assertEquals(listOf("Chest"), loaded.muscles.keys.toList())
        assertEquals(2_100L, cache.lastSavedAtEpochMillis())
    }

    @Test
    fun corruptJsonReturnsNullOrClearRemovesData() = runBlocking {
        dataStore.edit { prefs ->
            prefs[DataStoreFatigueSnapshotCache.KEY_SNAPSHOT_JSON] = "{bozuk json"
            prefs[DataStoreFatigueSnapshotCache.KEY_SAVED_AT] = 500L
        }
        assertNull(cache.load())
        assertEquals(500L, cache.lastSavedAtEpochMillis())

        cache.save(sampleSnapshot(), 600L)
        cache.clear()
        assertNull(cache.load())
        assertNull(cache.lastSavedAtEpochMillis())
    }

    @Test
    fun negativeTimestampIsClampedToZeroAndNotReportedAsSaved() = runBlocking {
        cache.save(sampleSnapshot(), -42L)
        assertEquals(0L, cache.lastSavedAtEpochMillis())
    }
}

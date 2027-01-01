package com.fatiguelab.app.data.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppPreferencesStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var tempDir: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: AppPreferencesStore

    @Before
    fun setUp() {
        tempDir = temporaryFolder.newFolder("prefs")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempDir, "app.preferences_pb") },
        )
        store = AppPreferencesStore(dataStore, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun defaults_matchRequiredValues() = runBlocking {
        val current = store.current()

        assertFalse(current.onboardingCompleted)
        assertFalse(current.demoModeEnabled)
        assertEquals(1.0f, current.recoverySpeedMultiplier, 0.0001f)
        assertEquals(0L, current.lastSyncEpochMillis)
        assertEquals(current, store.preferencesFlow.first())
    }

    @Test
    fun setters_persistAndEmitThroughFlows() = runBlocking {
        store.setOnboardingCompleted(true)
        store.setDemoModeEnabled(true)
        store.setRecoverySpeedMultiplier(1.15f)
        store.setLastSyncEpochMillis(1_800_000_000_000L)

        val snapshot = store.current()
        assertTrue(snapshot.onboardingCompleted)
        assertTrue(snapshot.demoModeEnabled)
        assertEquals(1.15f, snapshot.recoverySpeedMultiplier, 0.0001f)
        assertEquals(1_800_000_000_000L, snapshot.lastSyncEpochMillis)

        assertTrue(store.onboardingCompleted.first())
        assertTrue(store.demoModeEnabled.first())
        assertEquals(1.15f, store.recoverySpeedMultiplier.first(), 0.0001f)
        assertEquals(1_800_000_000_000L, store.lastSyncEpochMillis.first())
    }

    @Test
    fun recoverySpeedMultiplier_isClampedToRange() = runBlocking {
        store.setRecoverySpeedMultiplier(0.5f)
        assertEquals(0.8f, store.current().recoverySpeedMultiplier, 0.0001f)

        store.setRecoverySpeedMultiplier(2.0f)
        assertEquals(1.2f, store.current().recoverySpeedMultiplier, 0.0001f)

        store.setRecoverySpeedMultiplier(Float.NaN)
        assertEquals(1.0f, store.current().recoverySpeedMultiplier, 0.0001f)

        store.setRecoverySpeedMultiplier(0.8f)
        assertEquals(0.8f, store.current().recoverySpeedMultiplier, 0.0001f)

        store.setRecoverySpeedMultiplier(1.2f)
        assertEquals(1.2f, store.current().recoverySpeedMultiplier, 0.0001f)
    }

    @Test
    fun lastSyncEpochMillis_negativeValueIsClampedToZero() = runBlocking {
        store.setLastSyncEpochMillis(-42L)
        assertEquals(0L, store.current().lastSyncEpochMillis)
    }
}

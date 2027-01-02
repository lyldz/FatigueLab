package com.fatiguelab.app.data.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.navigation.ModuleVisibility
import com.fatiguelab.app.domain.navigation.ModuleVisibilityPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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

class AppPreferencesStage5Test {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var tempDir: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: AppPreferencesStore

    @Before
    fun setUp() {
        tempDir = temporaryFolder.newFolder("prefs-stage5")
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
    fun defaults_includeStage5ProfileThresholdsAndVisibility() = runBlocking {
        val current = store.current()
        assertNull(current.profileSex)
        assertNull(current.profileAge)
        assertNull(current.profileBodyWeightKg)
        assertFalse(current.hasProfile)
        assertEquals(10, current.mev)
        assertEquals(20, current.mrv)
        assertEquals(ModuleVisibility.AUTO, current.racesVisibility)
        assertEquals(ModuleVisibility.AUTO, current.hiitVisibility)
        assertEquals(
            ModuleVisibilityPreferences(ModuleVisibility.AUTO, ModuleVisibility.AUTO),
            current.moduleVisibility,
        )
    }

    @Test
    fun setProfile_persistsAndClampsValuesAndNullClears() = runBlocking {
        store.setProfile(sex = Sex.FEMALE, age = 34, bodyWeightKg = 61.5)
        val loaded = store.current()
        assertEquals(Sex.FEMALE, loaded.profileSex)
        assertEquals(34, loaded.profileAge)
        assertEquals(61.5, loaded.profileBodyWeightKg!!, 1e-4)
        assertTrue(loaded.hasProfile)

        store.setProfile(sex = Sex.MALE, age = 500, bodyWeightKg = 900.0)
        val clamped = store.current()
        assertEquals(Sex.MALE, clamped.profileSex)
        assertEquals(100, clamped.profileAge)
        assertEquals(300.0, clamped.profileBodyWeightKg!!, 1e-4)

        store.setProfile(sex = null, age = null, bodyWeightKg = Double.NaN)
        val cleared = store.current()
        assertNull(cleared.profileSex)
        assertNull(cleared.profileAge)
        assertNull(cleared.profileBodyWeightKg)
        assertFalse(cleared.hasProfile)

        store.setProfileSex(Sex.FEMALE)
        store.setProfileAge(5)
        store.setProfileBodyWeightKg(10.0)
        val individual = store.current()
        assertEquals(Sex.FEMALE, individual.profileSex)
        assertEquals(13, individual.profileAge)
        assertEquals(30.0, individual.profileBodyWeightKg!!, 1e-4)
    }

    @Test
    fun setThresholds_persistsSanitizedValuesAndFlowEmits() = runBlocking {
        store.setThresholds(12, 22)
        assertEquals(12, store.current().mev)
        assertEquals(22, store.current().mrv)

        store.setThresholds(20, 15)
        assertEquals(20, store.current().mev)
        assertEquals(21, store.current().mrv)

        store.setThresholds(0, 1)
        assertEquals(1, store.current().mev)
        assertEquals(2, store.current().mrv)

        store.setThresholds(99, 99)
        assertEquals(40, store.current().mev)
        assertEquals(60, store.current().mrv)

        store.setThresholds(10, 20)
        val flowValue = store.preferencesFlow.first()
        assertEquals(10, flowValue.mev)
        assertEquals(20, flowValue.mrv)
    }

    @Test
    fun moduleVisibility_persistsAndCorruptStoredValuesFallbackToAuto() = runBlocking {
        store.setModuleVisibility(ModuleVisibility.SHOW, ModuleVisibility.HIDE)
        var current = store.current()
        assertEquals(ModuleVisibility.SHOW, current.racesVisibility)
        assertEquals(ModuleVisibility.HIDE, current.hiitVisibility)
        assertEquals(
            ModuleVisibilityPreferences(ModuleVisibility.SHOW, ModuleVisibility.HIDE),
            store.moduleVisibility.first(),
        )

        store.setRacesVisibility(ModuleVisibility.HIDE)
        store.setHiitVisibility(ModuleVisibility.AUTO)
        current = store.current()
        assertEquals(ModuleVisibility.HIDE, current.racesVisibility)
        assertEquals(ModuleVisibility.AUTO, current.hiitVisibility)

        dataStore.edit {
            it[AppPreferencesStore.KEY_RACES_VISIBILITY] = "GECERSIZ"
            it[AppPreferencesStore.KEY_HIIT_VISIBILITY] = "GECERSIZ"
        }
        current = store.current()
        assertEquals(ModuleVisibility.AUTO, current.racesVisibility)
        assertEquals(ModuleVisibility.AUTO, current.hiitVisibility)
    }

    @Test
    fun corruptStoredProfileAndThresholds_areSanitizedOnRead() = runBlocking {
        dataStore.edit {
            it[AppPreferencesStore.KEY_PROFILE_SEX] = "unknown"
            it[AppPreferencesStore.KEY_PROFILE_AGE] = 999
            it[AppPreferencesStore.KEY_PROFILE_BODY_WEIGHT_KG] = -5f
            it[AppPreferencesStore.KEY_MEV] = 100
            it[AppPreferencesStore.KEY_MRV] = 1
        }
        val current = store.current()
        assertNull(current.profileSex)
        assertEquals(100, current.profileAge)
        assertNull(current.profileBodyWeightKg)
        assertEquals(40, current.mev)
        assertEquals(41, current.mrv)
    }
}

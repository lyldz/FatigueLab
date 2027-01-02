package com.fatiguelab.app.data.aliases

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.fatiguelab.app.domain.aliases.AliasLinkError
import com.fatiguelab.app.domain.aliases.AliasLinkResult
import com.fatiguelab.app.domain.aliases.ExerciseAlias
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

class ExerciseAliasStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var tempDir: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: ExerciseAliasStore

    @Before
    fun setUp() {
        tempDir = temporaryFolder.newFolder("aliases")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempDir, "aliases.preferences_pb") },
        )
        store = ExerciseAliasStore(dataStore, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun addAlias_persistsAcrossStoreInstancesAndPreservesOriginalText() = runBlocking {
        val result = store.addAlias("Pull-Up", "Pull Up")
        assertTrue(result is AliasLinkResult.Success)
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), store.load())
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), store.aliasesFlow.first())

        val reopened = ExerciseAliasStore(dataStore, Dispatchers.Unconfined)
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), reopened.load())
        assertTrue(dataStore.data.first()[ExerciseAliasStore.KEY_ALIASES]!!.contains("Pull-Up"))
    }

    @Test
    fun addAlias_rejectsInvalidLinkWithoutChangingStoredLinks() = runBlocking {
        store.addAlias("Pull-Up", "Pull Up")
        val duplicate = store.addAlias("Pull-Up", "Other")
        assertTrue(duplicate is AliasLinkResult.Failure)
        assertEquals(AliasLinkError.ALIAS_ALREADY_LINKED, (duplicate as AliasLinkResult.Failure).error)
        val same = store.addAlias("Café", "Cafe\u0301")
        assertTrue(same is AliasLinkResult.Failure)
        assertEquals(AliasLinkError.SAME_NAME, (same as AliasLinkResult.Failure).error)
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), store.load())
    }

    @Test
    fun undoAlias_removesLinkPersistentlyAndKeepsOtherLinks() = runBlocking {
        store.addAlias("Pull-Up", "Pull Up")
        store.addAlias("Bench-Press", "Bench Press")

        val remaining = store.undoAlias("Pull-Up")
        assertEquals(listOf(ExerciseAlias("Bench-Press", "Bench Press")), remaining)
        assertEquals(remaining, store.load())

        // NFC eşdeğeri adla geri alma da eşleşmeli.
        store.addAlias("Café", "Bench Press")
        val afterNfcUndo = store.undoAlias("Cafe\u0301")
        assertEquals(listOf(ExerciseAlias("Bench-Press", "Bench Press")), afterNfcUndo)

        val unchanged = store.undoAlias("yok")
        assertEquals(listOf(ExerciseAlias("Bench-Press", "Bench Press")), unchanged)
    }

    @Test
    fun corruptStoredJson_fallsBackToEmptyListAndClearRemovesValue() = runBlocking {
        store.save(listOf(ExerciseAlias("A", "B")))
        assertEquals(listOf(ExerciseAlias("A", "B")), store.load())

        dataStore.edit { it[ExerciseAliasStore.KEY_ALIASES] = "{bozuk-json" }
        assertEquals(emptyList<ExerciseAlias>(), store.load())
        assertEquals(emptyList<ExerciseAlias>(), store.aliasesFlow.first())

        store.clear()
        assertEquals(emptyList<ExerciseAlias>(), store.load())
        assertFalse(dataStore.data.first()[ExerciseAliasStore.KEY_ALIASES] != null)
    }
}

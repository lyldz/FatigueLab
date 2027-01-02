package com.fatiguelab.app.widget

import com.fatiguelab.app.data.cache.FatigueSnapshotStore
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import com.fatiguelab.app.domain.engine.MuscleFatigue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WidgetFatigueSnapshotPublisherTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun snapshot() = FatigueSnapshot(
        computedAtEpochMillis = 1_800_000_000_000L,
        recoverySpeedMultiplier = 1f,
        muscles = mapOf(
            "Chest" to MuscleFatigue(
                muscleGroup = "Chest",
                fatigue = 0.4f,
                fatiguePercent = 40f,
                activeStimulus = 0.5,
                lastTrainedEpochMillis = null,
                hoursSinceLastSet = null,
                estimatedRecoveryHours = 0.0,
                recovered = false,
            ),
        ),
    )

    @Test
    fun publish_savesWidgetSnapshotAndInvokesWidgetUpdate() = runBlocking {
        val store = FatigueSnapshotStore(File(temporaryFolder.root, "widget.json"))
        var updates = 0
        val publisher = WidgetFatigueSnapshotPublisher(
            store = store,
            updateWidget = { updates++ },
        )

        publisher.publish(snapshot(), 1_800_000_111_000L)

        assertEquals(1, updates)
        val loaded = store.load()!!
        assertEquals(1_800_000_111_000L, loaded.updatedAtEpochMillis)
        assertEquals(40f, loaded.muscles.single().fatiguePercent, 0f)
        assertEquals("Chest", loaded.muscles.single().muscleGroup)
    }

    @Test
    fun publish_widgetUpdateFailureIsSwallowedAfterSaving() = runBlocking {
        val store = FatigueSnapshotStore(File(temporaryFolder.root, "widget.json"))
        val publisher = WidgetFatigueSnapshotPublisher(
            store = store,
            updateWidget = { throw IllegalStateException("launcher alıcısı yok") },
        )

        // İstisna dışarı sızmamalı; özet yine de dosyaya yazılmış olmalı.
        publisher.publish(snapshot(), 99L)
        assertTrue(store.load() != null)
        assertEquals(99L, store.load()!!.updatedAtEpochMillis)
    }

    @Test
    fun publish_cancellationIsPropagated() {
        val store = FatigueSnapshotStore(File(temporaryFolder.root, "widget.json"))
        val publisher = WidgetFatigueSnapshotPublisher(
            store = store,
            updateWidget = { throw CancellationException("iptal") },
        )
        assertThrows(CancellationException::class.java) {
            runBlocking { publisher.publish(snapshot(), 1L) }
        }
    }
}

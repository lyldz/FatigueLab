package com.fatiguelab.app.data.cache

import com.fatiguelab.app.domain.engine.FatigueSnapshot
import com.fatiguelab.app.domain.engine.MuscleFatigue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FatigueWidgetSnapshotTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun snapshotFixture() = FatigueSnapshot(
        computedAtEpochMillis = 1_800_000_000_000L,
        recoverySpeedMultiplier = 1f,
        muscles = linkedMapOf(
            "Chest" to MuscleFatigue(
                muscleGroup = "Chest",
                fatigue = 0.34f,
                fatiguePercent = 34.295f,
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
            "Core" to MuscleFatigue(
                muscleGroup = "Core",
                fatigue = 0.7f,
                fatiguePercent = 70f,
                activeStimulus = 1.2,
                lastTrainedEpochMillis = null,
                hoursSinceLastSet = null,
                estimatedRecoveryHours = 20.0,
                recovered = false,
            ),
        ),
    )

    @Test
    fun encodeDecode_roundTripsAllWidgetFields() {
        val snapshot = FatigueWidgetSnapshot(
            updatedAtEpochMillis = 1_800_000_120_000L,
            muscles = listOf(
                FatigueWidgetMuscle("Chest", 34.5f),
                FatigueWidgetMuscle("Legs", 0f),
                FatigueWidgetMuscle("Core", 100f),
            ),
        )
        val encoded = FatigueWidgetSnapshotCodec.encode(snapshot)
        val decoded = FatigueWidgetSnapshotCodec.decode(encoded)
        assertEquals(snapshot, decoded)
    }

    @Test
    fun decode_corruptOrBlank_returnsNull() {
        assertNull(FatigueWidgetSnapshotCodec.decode(null))
        assertNull(FatigueWidgetSnapshotCodec.decode(""))
        assertNull(FatigueWidgetSnapshotCodec.decode("   "))
        assertNull(FatigueWidgetSnapshotCodec.decode("{bozuk json"))
        assertNull(FatigueWidgetSnapshotCodec.decode("[]"))
        assertNull(FatigueWidgetSnapshotCodec.decode("""{"muscles":"yanlis"}"""))
    }

    @Test
    fun decode_clampsPercentagesAndDropsEmptyGroups() {
        val raw = """
            {
              "updatedAtEpochMillis": -50,
              "muscles": [
                {"muscleGroup": " Chest ", "fatiguePercent": 180.0},
                {"muscleGroup": "Legs", "fatiguePercent": -12.0},
                {"muscleGroup": "   ", "fatiguePercent": 40.0}
              ]
            }
        """.trimIndent()
        val decoded = FatigueWidgetSnapshotCodec.decode(raw)!!
        assertEquals(0L, decoded.updatedAtEpochMillis)
        assertEquals(
            listOf(
                FatigueWidgetMuscle("Chest", 100f),
                FatigueWidgetMuscle("Legs", 0f),
            ),
            decoded.muscles,
        )
    }

    @Test
    fun decode_unknownFieldsAreIgnored() {
        val raw = """
            {
              "updatedAtEpochMillis": 1234,
              "schemaVersion": 9,
              "muscles": [
                {"muscleGroup": "Back", "fatiguePercent": 12.5, "extra": true}
              ]
            }
        """.trimIndent()
        val decoded = FatigueWidgetSnapshotCodec.decode(raw)!!
        assertEquals(1234L, decoded.updatedAtEpochMillis)
        assertEquals(listOf(FatigueWidgetMuscle("Back", 12.5f)), decoded.muscles)
    }

    @Test
    fun fromFatigueSnapshot_mapsMusclesAndClamps() {
        val widget = FatigueWidgetSnapshot.from(snapshotFixture(), 1_800_000_500_000L)
        assertEquals(1_800_000_500_000L, widget.updatedAtEpochMillis)
        assertEquals(
            listOf(
                FatigueWidgetMuscle("Chest", 34.295f),
                FatigueWidgetMuscle("Legs", 0f),
                FatigueWidgetMuscle("Core", 70f),
            ),
            widget.muscles,
        )
    }

    @Test
    fun fromFatigueSnapshot_negativeTimestampIsClampedToZero() {
        val widget = FatigueWidgetSnapshot.from(snapshotFixture(), -100L)
        assertEquals(0L, widget.updatedAtEpochMillis)
    }

    @Test
    fun sanitizePercent_handlesNanAndOutOfRange() {
        assertEquals(0f, FatigueWidgetSnapshot.sanitizePercent(Float.NaN), 0f)
        assertEquals(0f, FatigueWidgetSnapshot.sanitizePercent(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(100f, FatigueWidgetSnapshot.sanitizePercent(Float.POSITIVE_INFINITY), 0f)
        assertEquals(50f, FatigueWidgetSnapshot.sanitizePercent(50f), 0f)
    }

    @Test
    fun fileStore_saveLoadClear_roundTrip() {
        val file = File(temporaryFolder.root, "nested/fatigue_widget_snapshot.json")
        val store = FatigueSnapshotStore(file)
        assertNull(store.load())
        assertTrue(store.save(snapshotFixture(), 1_800_000_900_000L))

        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals(1_800_000_900_000L, loaded!!.updatedAtEpochMillis)
        assertEquals(3, loaded.muscles.size)
        assertTrue(file.exists())

        store.clear()
        assertNull(store.load())
        assertFalse(file.exists())
    }

    @Test
    fun fileStore_corruptFileReturnsNull() {
        val file = File(temporaryFolder.root, FatigueSnapshotStore.FILE_NAME)
        file.writeText("{bozuk")
        val store = FatigueSnapshotStore(file)
        assertNull(store.load())

        // Bozuk dosya yeni geçerli yazımla düzeltilebilir.
        assertTrue(store.save(snapshotFixture(), 42L))
        assertEquals(42L, store.load()!!.updatedAtEpochMillis)
    }

    @Test
    fun fileStore_unwritablePathReturnsFalseWithoutThrowing() {
        // Üst yol normal bir dosya olduğunda altına yazılamaz; kaydetme güvenle false döner.
        val blocker = File(temporaryFolder.root, "blocker").apply { writeText("x") }
        val store = FatigueSnapshotStore(File(blocker, "nested/snapshot.json"))
        assertFalse(store.save(snapshotFixture(), 42L))
        assertNull(store.load())
    }
}

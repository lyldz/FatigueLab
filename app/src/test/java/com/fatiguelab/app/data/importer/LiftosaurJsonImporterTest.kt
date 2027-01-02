package com.fatiguelab.app.data.importer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.HiitSessionEntity
import com.fatiguelab.app.data.local.ProgramStateEntity
import com.fatiguelab.app.data.local.RaceRecordEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.repository.ExerciseMapper
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.model.ProgramPosition
import com.fatiguelab.app.domain.model.WeightMath
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiftosaurJsonImporterTest {

    private lateinit var context: Context
    private lateinit var database: FatigueLabDatabase
    private lateinit var importer: LiftosaurJsonImporter

    private val sampleJson = """
        {
          "settings": { "units": "kg" },
          "history": [
            {
              "id": "lift-100",
              "date": "2026-05-01T10:00:00Z",
              "programName": "5/3/1",
              "dayName": "Squat Day",
              "week": 5,
              "dayInWeek": 2,
              "entries": [
                {
                  "exercise": { "id": "squat", "name": "Squat" },
                  "sets": [
                    { "reps": 5, "completedReps": 5, "weight": { "value": 100, "unit": "kg" }, "rpe": 8 },
                    { "reps": 5, "weight": { "value": 110, "unit": "kg" } }
                  ],
                  "warmupSets": [
                    { "reps": 10, "weight": { "value": 60, "unit": "kg" } }
                  ]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = FatigueLabDatabase.inMemory(context)
        importer = LiftosaurJsonImporter(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun importValidJson_insertsSessionAndWorkingSetsWithKgConversionAndSummary() = runBlocking {
        val program = ProgramStateEntity(
            activeProgramName = "5/3/1",
            phase = 1,
            week = 1,
            day = 1,
            rawLabel = "Faz 1 • Hafta 1 • Gün 1 — Orijinal Program",
            lastSyncEpochMillis = 123L,
            isDemoData = false,
        )
        database.programStateDao().upsert(program)

        val result = importer.importText(sampleJson)
        assertTrue(result is LiftosaurImportResult.Success)
        val success = result as LiftosaurImportResult.Success
        assertEquals(1, success.addedSessions)
        assertEquals(0, success.skippedDuplicates)
        assertEquals(2, success.addedSets)
        assertEquals("1 yeni antrenman eklendi, 0 mükerrer atlandı", success.message)

        val sessions = database.workoutSessionDao().getAll()
        assertEquals(1, sessions.size)
        val session = sessions.single()
        val expectedDate = Instant.parse("2026-05-01T10:00:00Z").toEpochMilli()
        assertEquals("lift-100", session.remoteId)
        assertEquals(expectedDate, session.dateEpochMillis)
        assertEquals(ProgramPosition.phaseForWeek(5), session.phase)
        assertEquals(5, session.week)
        assertEquals(2, session.day)
        assertEquals("Squat Day", session.dayName)
        assertEquals("Faz 2 • Hafta 5 • Gün 2 — Squat Day", session.label)
        assertEquals(1050.0, session.totalTonnageKg, 1e-6)
        assertFalse(session.isDemoData)
        assertNull(session.notes)

        val sets = database.completedSetDao().getForSession(session.id)
        assertEquals(2, sets.size)
        assertTrue("Isınma setleri kalıcı oturum setlerine yazılmamalı", sets.none { it.reps == 10 })
        assertEquals(listOf(0, 1), sets.map { it.setOrder })
        assertEquals(listOf("Squat", "Squat"), sets.map { it.exerciseName })
        assertEquals(listOf(100.0, 110.0), sets.map { it.weightKg })
        assertEquals(listOf(5, 5), sets.map { it.reps })
        assertEquals(8.0, sets[0].rpe!!, 1e-6)
        assertNull(sets[1].rpe)
        assertEquals(WeightMath.estimateOneRepMaxKg(100.0, 5), sets[0].estimated1RmKg)
        assertEquals(WeightMath.estimateOneRepMaxKg(110.0, 5), sets[1].estimated1RmKg)
        assertEquals(expectedDate, sets[0].timestampEpochMillis)
        assertEquals(expectedDate + 1000L, sets[1].timestampEpochMillis)
        assertNull("Mapper verilmediğinde openGymId null kalır", sets[0].openGymId)

        // Program adı / program_state içe aktarma ile değişmez.
        assertEquals(program, database.programStateDao().get())
        // HIIT ve yarış tabloları bu içe aktarmadan etkilenmez.
        assertEquals(0, database.hiitSessionDao().count())
        assertEquals(0, database.raceRecordDao().count())
    }

    @Test
    fun recordsAliasAndCustomExerciseMetadata_mapToOpenGymWithoutRenamingExercises() = runBlocking {
        val legPress = Exercise(
            id = "0043",
            nameEn = "leg press",
            nameTr = "bacak pres",
            bodyPart = "legs",
            equipment = "machine",
            category = "strength",
            primaryMuscles = listOf("quads"),
            secondaryMuscles = listOf("glutes"),
            instructionsTr = emptyList(),
        )
        val bench = Exercise(
            id = "0025",
            nameEn = "barbell bench press",
            nameTr = "halter bench press",
            bodyPart = "chest",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("chest"),
            secondaryMuscles = listOf("triceps"),
            instructionsTr = emptyList(),
        )
        val mappedImporter = LiftosaurJsonImporter(
            database = database,
            exerciseMapper = ExerciseMapper(catalog = listOf(legPress, bench)),
        )
        val json = """
            {
              "storage": {
                "records": [
                  {
                    "id": "custom-1",
                    "date": "2026-05-02T09:00:00Z",
                    "entries": [
                      {
                        "exercise": { "id": "customSled", "vtype": "custom_exercise" },
                        "sets": [ { "reps": 10, "weight": { "value": 20, "unit": "kg" } } ]
                      },
                      {
                        "exercise": { "id": "bench", "name": "barbell bench press" },
                        "sets": [ { "reps": 5, "weight": { "value": 80, "unit": "kg" } } ]
                      }
                    ]
                  }
                ],
                "settings": {
                  "units": "kg",
                  "exercises": {
                    "customSled": {
                      "name": "Sled Push",
                      "meta": { "targetMuscles": ["Quadriceps"], "synergistMuscles": [] }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val result = mappedImporter.importText(json)
        assertTrue(result is LiftosaurImportResult.Success)
        val sets = database.completedSetDao().getForSession(database.workoutSessionDao().getAll().single().id)
        assertEquals(listOf("Sled Push", "barbell bench press"), sets.map { it.exerciseName })
        assertEquals("0043", sets[0].openGymId)
        assertEquals("0025", sets[1].openGymId)
        // Liftosaur program/egzersiz adları olduğu gibi korunur.
        assertEquals("barbell bench press", sets[1].exerciseName)
    }

    @Test
    fun duplicateIdsWithinSameFileAndExistingDatabase_areSkipped() = runBlocking {
        val duplicateInFile = """
            {
              "history": [
                {
                  "id": "dup-1",
                  "date": "2026-05-03T10:00:00Z",
                  "entries": [
                    { "exercise": { "id": "squat", "name": "Squat" }, "sets": [ { "reps": 5, "weight": { "value": 100, "unit": "kg" } } ] }
                  ]
                },
                {
                  "id": "dup-1",
                  "date": "2026-05-04T10:00:00Z",
                  "entries": [
                    { "exercise": { "id": "squat", "name": "Squat" }, "sets": [ { "reps": 5, "weight": { "value": 120, "unit": "kg" } } ] }
                  ]
                }
              ]
            }
        """.trimIndent()

        val first = importer.importText(duplicateInFile)
        assertTrue(first is LiftosaurImportResult.Success)
        first as LiftosaurImportResult.Success
        assertEquals(1, first.addedSessions)
        assertEquals(1, first.skippedDuplicates)
        assertEquals("1 yeni antrenman eklendi, 1 mükerrer atlandı", first.message)
        assertEquals(1, database.workoutSessionDao().count())
        assertEquals("dup-1", database.workoutSessionDao().getAll().single().remoteId)
        assertEquals(
            "İlk kayıt kazanır",
            Instant.parse("2026-05-03T10:00:00Z").toEpochMilli(),
            database.workoutSessionDao().getAll().single().dateEpochMillis,
        )

        val second = importer.importText(duplicateInFile)
        assertTrue(second is LiftosaurImportResult.Success)
        second as LiftosaurImportResult.Success
        assertEquals(0, second.addedSessions)
        assertEquals(2, second.skippedDuplicates)
        assertEquals("0 yeni antrenman eklendi, 2 mükerrer atlandı", second.message)
        assertEquals(1, database.workoutSessionDao().count())
        assertEquals(1, database.completedSetDao().count())
    }

    @Test
    fun existingRemoteIdInDatabase_isSkippedWithoutOverwritingExistingSets() = runBlocking {
        val existingId = database.workoutSessionDao().insert(
            WorkoutSessionEntity(
                remoteId = "lift-100",
                dateEpochMillis = 111L,
                phase = 1,
                week = 1,
                day = 1,
                dayName = "Mevcut",
                label = "Faz 1 • Hafta 1 • Gün 1 — Mevcut",
                totalTonnageKg = 500.0,
                notes = "korunacak",
                isDemoData = false,
            ),
        )
        database.completedSetDao().insert(
            com.fatiguelab.app.data.local.CompletedSetEntity(
                sessionId = existingId,
                exerciseName = "Mevcut Hareket",
                openGymId = null,
                weightKg = 50.0,
                reps = 10,
                rpe = null,
                estimated1RmKg = null,
                timestampEpochMillis = 111L,
                setOrder = 0,
            ),
        )

        val result = importer.importText(sampleJson)
        assertTrue(result is LiftosaurImportResult.Success)
        result as LiftosaurImportResult.Success
        assertEquals(0, result.addedSessions)
        assertEquals(1, result.skippedDuplicates)
        assertEquals("0 yeni antrenman eklendi, 1 mükerrer atlandı", result.message)
        assertEquals(1, database.workoutSessionDao().count())
        val existing = database.workoutSessionDao().getByRemoteId("lift-100")
        assertNotNull(existing)
        assertEquals(111L, existing!!.dateEpochMillis)
        assertEquals("korunacak", existing.notes)
        assertEquals(1, database.completedSetDao().count())
        assertEquals("Mevcut Hareket", database.completedSetDao().getForSession(existingId).single().exerciseName)
    }

    @Test
    fun corruptEmptyOversizedAndIncompleteJson_leaveExistingDatabaseIntact() = runBlocking {
        val sessionId = database.workoutSessionDao().insert(
            WorkoutSessionEntity(
                remoteId = "mevcut-oturum",
                dateEpochMillis = 555L,
                phase = 1,
                week = 1,
                day = 1,
                dayName = null,
                label = "Faz 1 • Hafta 1 • Gün 1",
                totalTonnageKg = 250.0,
                notes = "dokunulmamalı",
                isDemoData = false,
            ),
        )
        database.completedSetDao().insert(
            com.fatiguelab.app.data.local.CompletedSetEntity(
                sessionId = sessionId,
                exerciseName = "Squat",
                openGymId = null,
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                estimated1RmKg = 116.67,
                timestampEpochMillis = 555L,
                setOrder = 0,
            ),
        )
        database.raceRecordDao().insert(
            RaceRecordEntity(
                title = "Mevcut Yarış",
                category = "Koşu",
                dateEpochMillis = 777L,
                isCompleted = true,
            ),
        )
        database.hiitSessionDao().insert(
            HiitSessionEntity(
                title = "Mevcut HIIT",
                protocol = "Tabata",
                dateEpochMillis = 888L,
                durationSeconds = 600,
                rounds = 4,
                workSeconds = 30,
                restSeconds = 30,
                rpe = 8,
            ),
        )
        val program = ProgramStateEntity(
            activeProgramName = "Korunan Program",
            phase = 2,
            week = 7,
            day = 3,
            rawLabel = "Faz 2 • Hafta 7 • Gün 3 — Korunan Program",
            lastSyncEpochMillis = 999L,
            isDemoData = false,
        )
        database.programStateDao().upsert(program)

        val corrupt = importer.importText("{bozuk-json")
        assertTrue(corrupt is LiftosaurImportResult.Failure)
        assertTrue((corrupt as LiftosaurImportResult.Failure).message.contains("Geçersiz JSON"))

        val empty = importer.importText("   ")
        assertTrue(empty is LiftosaurImportResult.Failure)
        assertTrue((empty as LiftosaurImportResult.Failure).message.contains("boş", ignoreCase = true))

        val noRecords = importer.importText("[]")
        assertTrue(noRecords is LiftosaurImportResult.Failure)
        assertTrue((noRecords as LiftosaurImportResult.Failure).message.contains("antrenman kaydı", ignoreCase = true))

        val incomplete = importer.importText("""{"history":[{"date":"2026-01-01","entries":[]}]}""")
        assertTrue(incomplete is LiftosaurImportResult.Failure)
        assertTrue((incomplete as LiftosaurImportResult.Failure).message.contains("geçerli antrenman", ignoreCase = true))

        val oversized = importer.importText("x".repeat(LiftosaurJsonParser.MAX_JSON_BYTES + 1))
        assertTrue(oversized is LiftosaurImportResult.Failure)
        assertTrue((oversized as LiftosaurImportResult.Failure).message.contains("çok büyük", ignoreCase = true))

        assertEquals(1, database.workoutSessionDao().count())
        assertEquals(1, database.completedSetDao().count())
        assertEquals(1, database.raceRecordDao().count())
        assertEquals(1, database.hiitSessionDao().count())
        assertEquals("dokunulmamalı", database.workoutSessionDao().getById(sessionId)!!.notes)
        assertEquals(program, database.programStateDao().get())
    }

    @Test
    fun importDoesNotTouchStrengthPrDataOrProgramNames() = runBlocking {
        // HIIT/yarlış tablolarına veri eklemek güç oturumlarını değiştirmez.
        database.hiitSessionDao().insert(
            HiitSessionEntity(
                title = "HIIT",
                protocol = "EMOM",
                dateEpochMillis = 1L,
                durationSeconds = 300,
                rounds = 5,
                workSeconds = 30,
                restSeconds = 30,
                rpe = 9,
            ),
        )
        database.raceRecordDao().insert(
            RaceRecordEntity(title = "Yarış", category = "Diğer", dateEpochMillis = 2L),
        )
        assertEquals(0, database.workoutSessionDao().count())
        assertEquals(0, database.completedSetDao().count())
        assertNull(database.programStateDao().get())

        importer.importText(sampleJson)
        assertEquals(1, database.hiitSessionDao().count())
        assertEquals(1, database.raceRecordDao().count())
        assertEquals(1, database.workoutSessionDao().count())
        assertNull(database.programStateDao().get())
    }
}

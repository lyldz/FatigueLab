package com.fatiguelab.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import com.fatiguelab.app.domain.model.ProgramPosition
import com.fatiguelab.app.domain.model.WeightMath
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomDatabaseTest {

    private lateinit var context: Context
    private lateinit var database: FatigueLabDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = FatigueLabDatabase.inMemory(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun sampleExercise(id: String = "0025") = ExerciseEntity(
        id = id,
        nameEn = "barbell bench press",
        nameTr = "halter bench press",
        bodyPart = "chest",
        equipment = "barbell",
        category = "strength",
        primaryMuscles = listOf("chest"),
        secondaryMuscles = listOf("triceps", "front delts"),
        instructionsTr = listOf("Bankta uzanın.", "Halteri indirin."),
        variantOf = null,
    )

    @Test
    fun exerciseDao_crudSearchAndConverters_work() = runBlocking {
        val dao = database.exerciseDao()
        val exercise = sampleExercise()

        dao.upsert(exercise)
        assertEquals(1, dao.count())

        val loaded = dao.getById("0025")
        assertNotNull(loaded)
        assertEquals(exercise, loaded)
        assertEquals(listOf("chest"), loaded!!.primaryMuscles)
        assertEquals(listOf("Bankta uzanın.", "Halteri indirin."), loaded.instructionsTr)

        assertEquals("0025", dao.findByExactName("BARBELL BENCH PRESS")?.id)
        assertEquals("0025", dao.findByExactName("halter bench press")?.id)
        assertNull(dao.findByExactName("yok"))

        dao.upsert(
            sampleExercise("0043").copy(
                nameEn = "barbell full squat",
                nameTr = "halter tam squat",
                primaryMuscles = listOf("quads", "glutes"),
            ),
        )
        assertEquals(2, dao.getAll().size)
        assertEquals(listOf("0025"), dao.search("bench", 10).map { it.id })
        assertEquals(listOf("0025"), dao.observeSearch("bench", 10).first().map { it.id })
        assertEquals(2, dao.observeAll().first().size)
        assertEquals(listOf("0025"), dao.findByPrimaryMuscle("chest").map { it.id })

        dao.deleteById("0025")
        assertNull(dao.getById("0025"))
        dao.deleteAll()
        assertEquals(0, dao.count())
    }

    @Test
    fun stringListConverters_handleNullOrCorruptValues() {
        val converters = StringListConverters()
        val encoded = converters.fromList(listOf("a", "b"))
        assertEquals(listOf("a", "b"), converters.toList(encoded))
        assertEquals(emptyList<String>(), converters.toList("bozuk-json"))
        assertEquals(emptyList<String>(), converters.toList(null))
        assertEquals("[]", converters.fromList(null))
    }

    @Test
    fun programStateDao_upsertObserveUpdateAndDelete() = runBlocking {
        val dao = database.programStateDao()
        assertNull(dao.get())

        val state = ProgramStateEntity(
            activeProgramName = "Alt & Üst Vücut Hipertrofi",
            phase = 2,
            week = 5,
            day = 4,
            rawLabel = "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
            lastSyncEpochMillis = 1000L,
            isDemoData = true,
        )
        dao.upsert(state)
        assertEquals(state, dao.get())
        assertEquals(state, dao.observe().first())

        dao.updateLastSync(ProgramStateEntity.SINGLETON_ID, 2000L)
        assertEquals(2000L, dao.get()!!.lastSyncEpochMillis)

        val updated = dao.get()!!.copy(isDemoData = false, activeProgramName = "Yeni Program")
        dao.upsert(updated)
        assertEquals("Yeni Program", dao.get()!!.activeProgramName)
        assertFalse(dao.get()!!.isDemoData)

        dao.deleteAll()
        assertNull(dao.get())
    }

    @Test
    fun workoutSessionAndSets_cascadeDeleteAndDateQueriesWork() = runBlocking {
        val sessionDao = database.workoutSessionDao()
        val setDao = database.completedSetDao()
        val day = 86_400_000L

        val sessionId = sessionDao.insert(
            WorkoutSessionEntity(
                remoteId = "remote-1",
                dateEpochMillis = 100L,
                phase = 2,
                week = 5,
                day = 4,
                dayName = "Alt & Üst Vücut Hipertrofi",
                label = "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
                totalTonnageKg = 1000.0,
                notes = "not",
                isDemoData = false,
            ),
        )
        assertTrue(sessionId > 0)
        assertEquals(1, sessionDao.count())
        assertEquals("remote-1", sessionDao.getByRemoteId("remote-1")?.remoteId)
        assertEquals(1, sessionDao.observeAll().first().size)

        val sets = listOf(
            CompletedSetEntity(
                sessionId = sessionId,
                exerciseName = "Squat",
                openGymId = "0043",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                estimated1RmKg = WeightMath.estimateOneRepMaxKg(100.0, 5),
                timestampEpochMillis = 1000L,
                setOrder = 0,
            ),
            CompletedSetEntity(
                sessionId = sessionId,
                exerciseName = "Bench Press",
                openGymId = "0025",
                weightKg = 80.0,
                reps = 5,
                rpe = 8.5,
                estimated1RmKg = WeightMath.estimateOneRepMaxKg(80.0, 5),
                timestampEpochMillis = 2000L,
                setOrder = 1,
            ),
        )
        setDao.insertAll(sets)
        assertEquals(2, setDao.count())
        assertEquals(listOf("Squat", "Bench Press"), setDao.getForSession(sessionId).map { it.exerciseName })
        assertEquals(2, setDao.observeForSession(sessionId).first().size)

        val secondSessionId = sessionDao.insert(
            WorkoutSessionEntity(
                remoteId = "remote-2",
                dateEpochMillis = 100L + 5 * day,
                phase = 2,
                week = 5,
                day = 4,
                dayName = null,
                label = "Faz 2 • Hafta 5 • Gün 4",
                totalTonnageKg = 500.0,
                notes = null,
                isDemoData = true,
            ),
        )
        setDao.insert(
            CompletedSetEntity(
                sessionId = secondSessionId,
                exerciseName = "Deadlift",
                openGymId = "0032",
                weightKg = 120.0,
                reps = 5,
                rpe = null,
                estimated1RmKg = null,
                timestampEpochMillis = 100L + 5 * day,
                setOrder = 0,
            ),
        )

        assertEquals(1, sessionDao.observeBetween(0L, 1000L).first().size)
        assertEquals(listOf(sessionId), sessionDao.getBetween(0L, 1000L).map { it.id })
        assertEquals(listOf(secondSessionId), sessionDao.getBetween(100L + 3 * day, 100L + 10 * day).map { it.id })
        assertEquals(1, sessionDao.getRecent(1).size)
        assertEquals(1, sessionDao.getDemoSessions().size)
        assertEquals(setOf("Squat", "Bench Press"), setDao.getBetween(0L, 1000L).map { it.exerciseName }.toSet())
        assertEquals(1, setDao.getByOpenGymId("0032").size)
        assertEquals(1, setDao.getByExerciseName("Squat").size)

        // FK cascade: oturum silinince setleri de silinir.
        sessionDao.deleteById(sessionId)
        assertNull(sessionDao.getById(sessionId))
        assertEquals(0, setDao.getForSession(sessionId).size)
        assertEquals(1, setDao.count())
        assertEquals(1, sessionDao.count())

        // remoteId unique indeks ihlali
        val duplicateError = runCatching {
            sessionDao.insert(
                WorkoutSessionEntity(
                    remoteId = "remote-2",
                    dateEpochMillis = 999L,
                    phase = 1,
                    week = 1,
                    day = 1,
                    dayName = null,
                    label = "x",
                    totalTonnageKg = 0.0,
                    isDemoData = false,
                ),
            )
        }.exceptionOrNull()
        assertNotNull("Kopya remoteId hata vermeli", duplicateError)
        assertTrue(duplicateError is SQLiteConstraintException || duplicateError!!.message.orEmpty().contains("UNIQUE"))

        sessionDao.deleteDemoSessions()
        assertEquals(0, sessionDao.count())
        assertEquals("Cascade ile setler de silinmeli", 0, setDao.count())
    }

    @Test
    fun mappingOverrideDao_crudWorks() = runBlocking {
        val dao = database.exerciseMappingOverrideDao()
        assertEquals(0, dao.count())

        val override = ExerciseMappingOverrideEntity(
            liftosaurName = "custom lift",
            originalLiftosaurName = "Custom Lift",
            openGymId = "0025",
            updatedAtEpochMillis = 500L,
        )
        dao.upsert(override)
        assertEquals(override, dao.getByNormalizedName("custom lift"))
        assertEquals(listOf(override), dao.observeAll().first())

        dao.upsert(override.copy(openGymId = "0043", updatedAtEpochMillis = 900L))
        assertEquals("0043", dao.getByNormalizedName("custom lift")?.openGymId)
        assertEquals(1, dao.count())

        dao.deleteByNormalizedName("custom lift")
        assertNull(dao.getByNormalizedName("custom lift"))
        assertNull(dao.getAll().firstOrNull())
        assertEquals(0, dao.count())
    }

    @Test
    fun catalogSeeder_seedsRealAssetIdempotentlyInTransaction() = runBlocking {
        val dao = database.exerciseDao()
        val seeder = CatalogSeeder.fromContext(context, database)

        assertEquals(0, dao.count())
        val firstInserted = seeder.seedIfNeeded()

        assertTrue("Seed edilen egzersiz sayısı 1000+ olmalı, bulunan: $firstInserted", firstInserted >= 1000)
        assertEquals(firstInserted, dao.count())
        assertTrue(dao.count() >= 1000)

        val bench = dao.getById("0025")
        assertNotNull("0025 id'li egzersiz seed edilmeli", bench)
        assertEquals("barbell bench press", bench!!.nameEn)
        assertEquals("halter bench press", bench.nameTr)
        assertTrue(bench.primaryMuscles.contains("chest"))
        assertTrue(bench.instructionsTr.isNotEmpty())
        assertFalse(bench.instructionsTr.all { it.isBlank() })

        // İkinci çağrı idempotent: 0 eklenir, kopya oluşmaz.
        val secondInserted = seeder.seedIfNeeded()
        assertEquals(0, secondInserted)
        assertEquals(firstInserted, dao.count())

        // Arama ve Flow sorguları seed edilmiş gerçek katalog üzerinde çalışır.
        assertTrue(dao.search("bench press", 20).any { it.id == "0025" })
        assertTrue(dao.observeAll().first().size == firstInserted)
    }

    @Test
    fun catalogParser_canParseAssetDirectlyThroughRobolectricContext() {
        val text = context.assets.open("opengym_exercises.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val exercises = OpenGymCatalogParser.parseExercises(text)

        assertTrue(exercises.size >= 1000)
        assertNotNull(exercises.firstOrNull { it.id == "0001" })
        assertEquals(ProgramPosition.phaseForWeek(5), 2)
    }
}

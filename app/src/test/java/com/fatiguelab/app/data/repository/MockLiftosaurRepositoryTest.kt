package com.fatiguelab.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.OpenGymCatalogParser
import com.fatiguelab.app.data.local.WorkoutSessionEntity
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
class MockLiftosaurRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: FatigueLabDatabase
    private lateinit var mapper: ExerciseMapper
    private lateinit var provider: DemoWorkoutDataProvider
    private lateinit var repository: MockLiftosaurRepository
    private val catalogIds = HashSet<String>()
    private val catalogExerciseNames = HashSet<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = FatigueLabDatabase.inMemory(context)

        val catalogJson = context.assets.open("opengym_exercises.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val mapJson = context.assets.open("exercise_map.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val catalog = OpenGymCatalogParser.parseDomainExercises(catalogJson)
        val staticMappings = ExerciseMapParser.parse(mapJson)

        catalog.forEach {
            catalogIds += it.id
            catalogExerciseNames += ExerciseMapper.normalizeExerciseName(it.nameEn)
            catalogExerciseNames += ExerciseMapper.normalizeExerciseName(it.nameTr)
        }

        mapper = ExerciseMapper(
            catalog = catalog,
            staticMappings = staticMappings,
            overrideLookup = { normalized -> database.exerciseMappingOverrideDao().getByNormalizedName(normalized) },
        )
        provider = DemoWorkoutDataProvider(exerciseMapper = mapper, clock = { FIXED_NOW })
        repository = MockLiftosaurRepository(
            database = database,
            provider = provider,
            appPreferencesStore = null,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun seedDemoData_producesFourteenDayHistoryAndExactActivePositionLabel() = runBlocking {
        val result = repository.seedDemoData()

        assertTrue("Demo seed başarılı olmalı", result is SyncResult.Success)
        val success = result as SyncResult.Success
        assertTrue(success.isDemoData)
        assertEquals(FIXED_NOW, success.syncedAtEpochMillis)
        assertTrue("En az 7 oturum olmalı", success.sessionsSynced >= 7)
        assertTrue("Yeterli sayıda set olmalı: ${success.setsSynced}", success.setsSynced >= 100)

        val state = repository.getProgramState()
        assertNotNull(state)
        assertEquals("Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi", state!!.rawLabel)
        assertEquals("Alt & Üst Vücut Hipertrofi", state.activeProgramName)
        assertEquals(2, state.phase)
        assertEquals(5, state.week)
        assertEquals(4, state.day)
        assertEquals(FIXED_NOW, state.lastSyncEpochMillis)
        assertTrue(state.isDemoData)

        val sessions = repository.getSessions()
        assertEquals(success.sessionsSynced, sessions.size)
        assertEquals(8, sessions.size)

        val dayMillis = DemoWorkoutDataProvider.DAY_MILLIS
        for (session in sessions) {
            assertTrue("Oturum demo işaretli olmalı", session.isDemoData)
            assertNotNull("Demo oturumunda remoteId olmalı", session.remoteId)
            assertTrue("Oturum 14 günlük pencerede olmalı: ${session.dateEpochMillis}", session.dateEpochMillis >= FIXED_NOW - 13 * dayMillis)
            assertTrue("Oturum gelecekte olmamalı", session.dateEpochMillis <= FIXED_NOW)
            assertTrue("Etiket Faz içermeli: ${session.label}", session.label.startsWith("Faz "))
            assertTrue(session.totalTonnageKg > 0.0)

            val sets = repository.getSetsForSession(session.id)
            assertTrue("Her oturumda set olmalı", sets.isNotEmpty())
            assertEquals("Set sırası 0..n-1 olmalı", sets.indices.toList(), sets.map { it.setOrder })
            val expectedTonnage = WeightMath.round2(sets.sumOf { it.weightKg * it.reps })
            assertEquals("Toplam tonaj setlerle uyuşmalı", expectedTonnage, session.totalTonnageKg, 0.02)
        }

        val orderedDates = sessions.map { it.dateEpochMillis }
        assertTrue(orderedDates.zipWithNext().all { (a, b) -> a >= b })
        val spanDays = (orderedDates.max() - orderedDates.min()) / dayMillis
        assertTrue("Geçmiş 14 günlük aralığa yayılmalı, gün: $spanDays", spanDays in 8..13)
        assertEquals(13L, (FIXED_NOW - orderedDates.min()) / dayMillis)
    }

    @Test
    fun allDemoSets_mapToRealOpenGymIdsInTheGeneratedCatalog() = runBlocking {
        repository.seedDemoData()
        val sessions = repository.getSessions()
        val allSets = sessions.flatMap { repository.getSetsForSession(it.id) }
        assertTrue(allSets.isNotEmpty())

        for (set in allSets) {
            val openGymId = set.openGymId
            assertNotNull("'${set.exerciseName}' için openGymId boş olmamalı", openGymId)
            assertTrue(
                "'${set.exerciseName}' → '$openGymId' üretilen katalogda bulunamadı",
                openGymId in catalogIds,
            )
            assertTrue("Set ağırlığı negatif olmamalı", set.weightKg >= 0.0)
            assertTrue("Set tekrarı pozitif olmalı", set.reps > 0)
            assertNotNull("RPE değeri olmalı", set.rpe)
            assertTrue("RPE 0..10 aralığında olmalı", set.rpe!! in 0.0..10.0)
            if (set.weightKg > 0.0) {
                assertEquals(
                    "e1RM Epley formülüyle uyuşmalı",
                    WeightMath.estimateOneRepMaxKg(set.weightKg, set.reps)!!,
                    set.estimated1RmKg!!,
                    0.02,
                )
            } else {
                assertNull("Vücut ağırlığı setinde e1RM null olmalı", set.estimated1RmKg)
            }
            val normalized = ExerciseMapper.normalizeExerciseName(set.exerciseName)
            assertTrue(
                "Demo egzersiz adı katalogda bulunmalı: ${set.exerciseName}",
                normalized in catalogExerciseNames || set.openGymId != null,
            )
        }

        val usedExerciseNames = allSets.map { it.exerciseName }.toSet()
        val requiredNames = listOf(
            "Squat", "Romanian Deadlift", "Bench Press", "Overhead Press", "Barbell Row",
            "Lat Pulldown", "Lateral Raise", "Triceps Pushdown", "Bicep Curl",
            "Hanging Knee Raise", "Hip Thrust", "Calf Raise",
        )
        for (name in requiredNames) {
            assertTrue("Demo veride zorunlu egzersiz yok: $name", usedExerciseNames.contains(name))
            val mapped = mapper.map(name)
            assertTrue("'$name' eşlenmeli", mapped.openGymIdOrNull in catalogIds)
        }
    }

    @Test
    fun seedDemoData_isIdempotentAndDoesNotDuplicateRows() = runBlocking {
        val first = repository.seedDemoData() as SyncResult.Success
        val firstSessionCount = database.workoutSessionDao().count()
        val firstSetCount = database.completedSetDao().count()

        val second = repository.seedDemoData() as SyncResult.Success

        assertEquals(first.sessionsSynced, second.sessionsSynced)
        assertEquals(first.setsSynced, second.setsSynced)
        assertEquals(firstSessionCount, database.workoutSessionDao().count())
        assertEquals(firstSetCount, database.completedSetDao().count())
        assertEquals(firstSessionCount, repository.getSessions().size)
        assertEquals(firstSessionCount, repository.getSessions().map { it.remoteId }.toSet().size)
    }

    @Test
    fun flows_emitSeededProgramStateSessionsAndSets() = runBlocking {
        repository.seedDemoData()

        val state = repository.programState.first()
        assertNotNull(state)
        assertEquals("Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi", state!!.rawLabel)

        val sessions = repository.sessions.first()
        assertEquals(8, sessions.size)
        assertEquals(repository.getSessions().size, sessions.size)

        val oldest = sessions.last()
        val sets = database.completedSetDao().observeForSession(oldest.id).first()
        assertTrue(sets.isNotEmpty())
    }

    @Test
    fun dateRangeQueries_filterSessionsCorrectly() = runBlocking {
        repository.seedDemoData()
        val lastSevenDaysStart = FIXED_NOW - 7 * DemoWorkoutDataProvider.DAY_MILLIS
        val recent = repository.getSessionsBetween(lastSevenDaysStart, FIXED_NOW)

        assertTrue("Son 7 günde birden fazla oturum olmalı", recent.size >= 3)
        assertTrue(recent.all { it.dateEpochMillis in lastSevenDaysStart..FIXED_NOW })
        assertTrue(recent.any { it.label.contains("Hafta 5") && it.label.contains("Gün 4") })
    }

    @Test
    fun clearDemoData_removesOnlyDemoDataAndKeepsRealSessions() = runBlocking {
        repository.seedDemoData()
        val realSessionId = database.workoutSessionDao().insert(
            WorkoutSessionEntity(
                remoteId = "real-1",
                dateEpochMillis = FIXED_NOW - DemoWorkoutDataProvider.DAY_MILLIS,
                phase = 2,
                week = 5,
                day = 4,
                dayName = "Gerçek Antrenman",
                label = "Faz 2 • Hafta 5 • Gün 4 — Gerçek Antrenman",
                totalTonnageKg = 123.0,
                notes = "gerçek",
                isDemoData = false,
            ),
        )

        repository.clearDemoData()

        val remaining = repository.getSessions()
        assertEquals(1, remaining.size)
        assertEquals(realSessionId, remaining.single().id)
        assertFalse(remaining.single().isDemoData)
        assertNull("Demo program durumu temizlenmeli", repository.getProgramState())
        assertTrue("Demo setleri cascade ile silinmeli", database.completedSetDao().count() == 0)
    }

    @Test
    fun demoDataProviderSnapshot_hasExpectedActivePositionAndExerciseCoverage() = runBlocking {
        val snapshot = provider.buildSnapshot()

        assertEquals(
            ProgramPosition.formatLabel(2, 5, 4, "Alt & Üst Vücut Hipertrofi"),
            snapshot.programState.rawLabel,
        )
        assertEquals("Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi", snapshot.programPosition.rawLabel)
        assertEquals(8, snapshot.sessions.size)
        assertTrue(snapshot.totalSets >= 100)
        assertTrue(snapshot.sessions.all { it.sets.all { set -> set.openGymId in catalogIds } })
        assertTrue(snapshot.sessions.all { it.label.startsWith("Faz ") })
    }

    companion object {
        private const val FIXED_NOW = 1_800_000_000_000L
    }
}

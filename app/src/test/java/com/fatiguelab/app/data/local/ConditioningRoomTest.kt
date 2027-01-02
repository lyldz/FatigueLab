package com.fatiguelab.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.fatiguelab.app.data.loadModuleRecordFlags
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConditioningRoomTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        FatigueLabDatabase.resetInstanceForTesting()
    }

    // --- DAO CRUD ---

    @Test
    fun raceRecordDao_crudQueriesAndStoredCategoryLabels() = runBlocking {
        val database = FatigueLabDatabase.inMemory(context)
        try {
            val dao = database.raceRecordDao()
            assertEquals(0, dao.count())
            assertTrue(dao.observeAll().first().isEmpty())

            val firstId = dao.insert(
                RaceRecordEntity(
                    title = "İstanbul Maratonu",
                    category = "Koşu",
                    dateEpochMillis = 200L,
                    location = "İstanbul",
                    resultText = null,
                    notes = "hazırlık",
                    isCompleted = false,
                ),
            )
            val secondId = dao.insert(
                RaceRecordEntity(
                    title = "Bölgesel Powerlifting",
                    category = "Powerlifting",
                    dateEpochMillis = 100L,
                    location = null,
                    resultText = "Toplam 520 kg",
                    notes = null,
                    isCompleted = true,
                ),
            )
            assertTrue(firstId > 0)
            assertTrue(secondId > 0)
            assertEquals(2, dao.count())

            val all = dao.observeAll().first()
            assertEquals(listOf(firstId, secondId), all.map { it.id })
            val loaded = dao.getById(firstId)
            assertNotNull(loaded)
            assertEquals("İstanbul Maratonu", loaded!!.title)
            assertEquals("Koşu", loaded.category)
            assertEquals("İstanbul", loaded.location)
            assertFalse(loaded.isCompleted)
            assertEquals(200L, loaded.dateEpochMillis)
            assertEquals("Toplam 520 kg", dao.getById(secondId)!!.resultText)

            assertEquals(listOf(secondId), dao.getBetween(0L, 150L).map { it.id })
            assertEquals(listOf(secondId), dao.getAll().filter { it.isCompleted }.map { it.id })

            val updated = loaded.copy(
                title = "İstanbul Maratonu 42K",
                category = "Diğer",
                isCompleted = true,
                location = null,
            )
            dao.update(updated)
            assertEquals(updated, dao.getById(firstId))
            assertEquals(2, dao.count())

            dao.delete(updated)
            assertNull(dao.getById(firstId))
            assertEquals(1, dao.count())
            dao.deleteById(secondId)
            assertEquals(0, dao.count())

            dao.insert(RaceRecordEntity(title = "A", category = "CrossFit", dateEpochMillis = 1L))
            dao.deleteAll()
            assertEquals(0, dao.count())
        } finally {
            database.close()
        }
    }

    @Test
    fun hiitSessionDao_crudQueriesNullableRpeAndOrdering() = runBlocking {
        val database = FatigueLabDatabase.inMemory(context)
        try {
            val dao = database.hiitSessionDao()
            assertEquals(0, dao.count())

            val firstId = dao.insert(
                HiitSessionEntity(
                    title = "Tabata Sprint",
                    protocol = "Tabata",
                    dateEpochMillis = 300L,
                    durationSeconds = 1200,
                    rounds = 8,
                    workSeconds = 20,
                    restSeconds = 10,
                    rpe = 9,
                    notes = "iyi",
                ),
            )
            val secondId = dao.insert(
                HiitSessionEntity(
                    title = "AMRAP Kettlebell",
                    protocol = "AMRAP",
                    dateEpochMillis = 100L,
                    durationSeconds = 1800,
                    rounds = 5,
                    workSeconds = 45,
                    restSeconds = 15,
                    rpe = null,
                    notes = null,
                ),
            )
            assertTrue(firstId > 0)
            assertTrue(secondId > 0)
            assertEquals(2, dao.count())
            assertEquals(listOf(firstId, secondId), dao.observeAll().first().map { it.id })

            val first = dao.getById(firstId)
            assertNotNull(first)
            assertEquals("Tabata", first!!.protocol)
            assertEquals(1200, first.durationSeconds)
            assertEquals(8, first.rounds)
            assertEquals(9, first.rpe)
            assertNull(dao.getById(secondId)!!.rpe)
            assertEquals(listOf(secondId), dao.getBetween(0L, 200L).map { it.id })

            val updated = first.copy(protocol = "İnterval", durationSeconds = 900, rpe = null)
            dao.update(updated)
            assertEquals(updated, dao.getById(firstId))
            assertEquals(2, dao.count())

            dao.delete(updated)
            assertNull(dao.getById(firstId))
            assertEquals(1, dao.count())
            dao.deleteById(secondId)
            assertEquals(0, dao.count())

            dao.insert(
                HiitSessionEntity(
                    title = "x",
                    protocol = "Diğer",
                    dateEpochMillis = 1L,
                    durationSeconds = 60,
                    rounds = 1,
                    workSeconds = 0,
                    restSeconds = 0,
                    rpe = null,
                ),
            )
            dao.deleteAll()
            assertEquals(0, dao.count())
        } finally {
            database.close()
        }
    }

    // --- Modül bayrakları ---

    @Test
    fun loadModuleRecordFlags_usesRealTablesAndIgnoresWorkoutSessionTextHints() = runBlocking {
        val database = FatigueLabDatabase.inMemory(context)
        try {
            // Aşama 5 sezgisel taraması kaldırıldı: oturum metnindeki HIIT/yarış
            // kelimeleri artık modülleri göstermemeli.
            database.workoutSessionDao().insert(
                WorkoutSessionEntity(
                    remoteId = "hint-session",
                    dateEpochMillis = 100L,
                    phase = 1,
                    week = 1,
                    day = 1,
                    dayName = "HIIT Yarış Maraton",
                    label = "Faz 1 • Hafta 1 • Gün 1 — HIIT Yarış Maraton CrossFit",
                    totalTonnageKg = 10.0,
                    notes = "hiit yarış triatlon interval",
                    isDemoData = false,
                ),
            )
            assertEquals(com.fatiguelab.app.domain.navigation.ModuleRecordFlags.NONE, loadModuleRecordFlags(database))

            val raceId = database.raceRecordDao().insert(
                RaceRecordEntity(
                    title = "Yarış",
                    category = "Triatlon",
                    dateEpochMillis = 200L,
                    isCompleted = false,
                ),
            )
            var flags = loadModuleRecordFlags(database)
            assertTrue(flags.hasRaces)
            assertFalse(flags.hasHiit)

            val hiitId = database.hiitSessionDao().insert(
                HiitSessionEntity(
                    title = "HIIT",
                    protocol = "EMOM",
                    dateEpochMillis = 300L,
                    durationSeconds = 600,
                    rounds = 5,
                    workSeconds = 30,
                    restSeconds = 30,
                    rpe = 8,
                ),
            )
            flags = loadModuleRecordFlags(database)
            assertTrue(flags.hasRaces)
            assertTrue(flags.hasHiit)

            database.raceRecordDao().deleteById(raceId)
            flags = loadModuleRecordFlags(database)
            assertFalse(flags.hasRaces)
            assertTrue(flags.hasHiit)

            database.hiitSessionDao().deleteById(hiitId)
            flags = loadModuleRecordFlags(database)
            assertFalse(flags.hasRaces)
            assertFalse(flags.hasHiit)
            assertEquals(1, database.workoutSessionDao().count())
        } finally {
            database.close()
        }
    }

    @Test
    fun conditioningTablesAreSeparateFromStrengthSessionsAndProgramState() = runBlocking {
        val database = FatigueLabDatabase.inMemory(context)
        try {
            val program = ProgramStateEntity(
                activeProgramName = "Liftosaur Programı",
                phase = 2,
                week = 5,
                day = 2,
                rawLabel = "Faz 2 • Hafta 5 • Gün 2 — Liftosaur Programı",
                lastSyncEpochMillis = 50L,
                isDemoData = false,
            )
            database.programStateDao().upsert(program)
            database.raceRecordDao().insert(
                RaceRecordEntity(title = "Yarış", category = "CrossFit", dateEpochMillis = 100L),
            )
            database.hiitSessionDao().insert(
                HiitSessionEntity(
                    title = "HIIT",
                    protocol = "Tabata",
                    dateEpochMillis = 200L,
                    durationSeconds = 300,
                    rounds = 4,
                    workSeconds = 20,
                    restSeconds = 10,
                    rpe = 10,
                ),
            )
            assertEquals(0, database.workoutSessionDao().count())
            assertEquals(0, database.completedSetDao().count())
            assertEquals(program, database.programStateDao().get())
        } finally {
            database.close()
        }
    }

    // --- Migration(1, 2) ---

    @Test
    fun migration1To2_preservesV1DataAndCreatesRaceAndHiitTables() = runBlocking {
        val dbName = "migration-test-${System.nanoTime()}.db"
        createVersion1Database(dbName)
        val database = FatigueLabDatabase.build(context, dbName)
        try {
            // İlk sorgu Room'u açar, v1 → v2 göçünü çalıştırır ve v2 şemasını doğrular.
            val sessions = database.workoutSessionDao().getAll()
            assertEquals(2, database.openHelper.readableDatabase.version)
            assertEquals(1, sessions.size)
            val session = sessions.single()
            assertEquals("v1-remote", session.remoteId)
            assertEquals("Faz 2 • Hafta 5 • Gün 4 — V1 Günü", session.label)
            assertEquals(1234.5, session.totalTonnageKg, 1e-6)

            val sets = database.completedSetDao().getForSession(session.id)
            assertEquals(1, sets.size)
            assertEquals("V1 Squat", sets.single().exerciseName)
            assertEquals(100.0, sets.single().weightKg, 1e-6)

            assertEquals("V1 Program", database.programStateDao().get()?.activeProgramName)
            assertEquals(1, database.exerciseApiExerciseCount())
            assertEquals(1, database.exerciseMappingOverrideDao().count())

            // Yeni tablolar göç sonrası tamamen kullanılabilir.
            val raceId = database.raceRecordDao().insert(
                RaceRecordEntity(
                    title = "Göç Sonrası Yarış",
                    category = "Powerlifting",
                    dateEpochMillis = 900L,
                    location = "İzmir",
                    resultText = "Toplam 500 kg",
                    notes = "v2",
                    isCompleted = true,
                ),
            )
            val hiitId = database.hiitSessionDao().insert(
                HiitSessionEntity(
                    title = "Göç Sonrası HIIT",
                    protocol = "İnterval",
                    dateEpochMillis = 950L,
                    durationSeconds = 900,
                    rounds = 6,
                    workSeconds = 40,
                    restSeconds = 20,
                    rpe = null,
                    notes = "v2 hiit",
                ),
            )
            assertTrue(raceId > 0)
            assertTrue(hiitId > 0)
            assertEquals("Göç Sonrası Yarış", database.raceRecordDao().getById(raceId)?.title)
            assertEquals("İnterval", database.hiitSessionDao().getById(hiitId)?.protocol)
            assertNull(database.hiitSessionDao().getById(hiitId)?.rpe)

            // Eski verilere dokunulmadı.
            assertEquals(1, database.workoutSessionDao().count())
            assertEquals(1, database.completedSetDao().count())
            assertTrue(loadModuleRecordFlags(database).hasRaces)
            assertTrue(loadModuleRecordFlags(database).hasHiit)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    private suspend fun FatigueLabDatabase.exerciseApiExerciseCount(): Int = exerciseDao().count()

    private fun createVersion1Database(dbName: String) {
        val file = File(context.getDatabasePath(dbName).absolutePath)
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS room_master_table " +
                    "(id INTEGER PRIMARY KEY,identity_hash TEXT)",
            )
            // v1 şeması: app/schemas/com.fatiguelab.app.data.local.FatigueLabDatabase/1.json
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `exercises` (`id` TEXT NOT NULL, `nameEn` TEXT NOT NULL, " +
                    "`nameTr` TEXT NOT NULL, `bodyPart` TEXT NOT NULL, `equipment` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, `primaryMuscles` TEXT NOT NULL, " +
                    "`secondaryMuscles` TEXT NOT NULL, `instructionsTr` TEXT NOT NULL, " +
                    "`variantOf` TEXT, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercises_nameEn` ON `exercises` (`nameEn`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercises_nameTr` ON `exercises` (`nameTr`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercises_bodyPart` ON `exercises` (`bodyPart`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `program_state` (`id` INTEGER NOT NULL, " +
                    "`activeProgramName` TEXT NOT NULL, `phase` INTEGER NOT NULL, `week` INTEGER NOT NULL, " +
                    "`day` INTEGER NOT NULL, `rawLabel` TEXT NOT NULL, `lastSyncEpochMillis` INTEGER NOT NULL, " +
                    "`isDemoData` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `workout_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`remoteId` TEXT, `dateEpochMillis` INTEGER NOT NULL, `phase` INTEGER NOT NULL, " +
                    "`week` INTEGER NOT NULL, `day` INTEGER NOT NULL, `dayName` TEXT, `label` TEXT NOT NULL, " +
                    "`totalTonnageKg` REAL NOT NULL, `notes` TEXT, `isDemoData` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_remoteId` " +
                    "ON `workout_sessions` (`remoteId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_workout_sessions_dateEpochMillis` " +
                    "ON `workout_sessions` (`dateEpochMillis`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_workout_sessions_isDemoData` " +
                    "ON `workout_sessions` (`isDemoData`)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `completed_sets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`sessionId` INTEGER NOT NULL, `exerciseName` TEXT NOT NULL, `openGymId` TEXT, " +
                    "`weightKg` REAL NOT NULL, `reps` INTEGER NOT NULL, `rpe` REAL, `estimated1RmKg` REAL, " +
                    "`timestampEpochMillis` INTEGER NOT NULL, `setOrder` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_completed_sets_sessionId` ON `completed_sets` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_completed_sets_exerciseName` ON `completed_sets` (`exerciseName`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_completed_sets_openGymId` ON `completed_sets` (`openGymId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_completed_sets_timestampEpochMillis` " +
                    "ON `completed_sets` (`timestampEpochMillis`)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `exercise_mapping_overrides` (`liftosaurName` TEXT NOT NULL, " +
                    "`originalLiftosaurName` TEXT NOT NULL, `openGymId` TEXT NOT NULL, " +
                    "`updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`liftosaurName`))",
            )
            db.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '9d9ce19478a179f416f94c8b3d31db9e')",
            )

            // v1 verileri
            db.execSQL(
                "INSERT INTO `exercises` (`id`,`nameEn`,`nameTr`,`bodyPart`,`equipment`,`category`," +
                    "`primaryMuscles`,`secondaryMuscles`,`instructionsTr`,`variantOf`) VALUES " +
                    "('0025','barbell bench press','halter bench press','chest','barbell','strength'," +
                    "'[\"chest\"]','[\"triceps\"]','[]',NULL)",
            )
            db.execSQL(
                "INSERT INTO `program_state` (`id`,`activeProgramName`,`phase`,`week`,`day`,`rawLabel`," +
                    "`lastSyncEpochMillis`,`isDemoData`) VALUES " +
                    "(1,'V1 Program',2,5,4,'Faz 2 • Hafta 5 • Gün 4 — V1 Program',1000,0)",
            )
            db.execSQL(
                "INSERT INTO `workout_sessions` (`id`,`remoteId`,`dateEpochMillis`,`phase`,`week`,`day`," +
                    "`dayName`,`label`,`totalTonnageKg`,`notes`,`isDemoData`) VALUES " +
                    "(1,'v1-remote',100,2,5,4,'V1 Günü','Faz 2 • Hafta 5 • Gün 4 — V1 Günü',1234.5,'v1 not',0)",
            )
            db.execSQL(
                "INSERT INTO `completed_sets` (`sessionId`,`exerciseName`,`openGymId`,`weightKg`,`reps`," +
                    "`rpe`,`estimated1RmKg`,`timestampEpochMillis`,`setOrder`) VALUES " +
                    "(1,'V1 Squat','0043',100.0,5,8.0,116.67,1000,0)",
            )
            db.execSQL(
                "INSERT INTO `exercise_mapping_overrides` (`liftosaurName`,`originalLiftosaurName`," +
                    "`openGymId`,`updatedAtEpochMillis`) VALUES ('bench','Bench','0025',500)",
            )
            db.version = 1
        } finally {
            db.close()
        }
        val check = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            assertEquals(1, check.version)
            assertFalse(
                check.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='race_records'", null)
                    .use { it.moveToFirst() },
            )
        } finally {
            check.close()
        }
    }
}

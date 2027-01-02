package com.fatiguelab.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ExerciseEntity::class,
        ProgramStateEntity::class,
        WorkoutSessionEntity::class,
        CompletedSetEntity::class,
        ExerciseMappingOverrideEntity::class,
        RaceRecordEntity::class,
        HiitSessionEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(StringListConverters::class)
abstract class FatigueLabDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao

    abstract fun programStateDao(): ProgramStateDao

    abstract fun workoutSessionDao(): WorkoutSessionDao

    abstract fun completedSetDao(): CompletedSetDao

    abstract fun exerciseMappingOverrideDao(): ExerciseMappingOverrideDao

    abstract fun raceRecordDao(): RaceRecordDao

    abstract fun hiitSessionDao(): HiitSessionDao

    companion object {
        const val DATABASE_NAME = "fatiguelab.db"

        /**
         * v1 → v2 güvenli göç: yalnızca yeni `race_records` ve `hiit_sessions`
         * tablolarını/indekslerini ekler, mevcut tablolara ve verilere dokunmaz.
         * `fallbackToDestructiveMigration` kullanılmaz.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `race_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `dateEpochMillis` INTEGER NOT NULL,
                        `location` TEXT,
                        `resultText` TEXT,
                        `notes` TEXT,
                        `isCompleted` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_race_records_dateEpochMillis` " +
                        "ON `race_records` (`dateEpochMillis`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_race_records_isCompleted` " +
                        "ON `race_records` (`isCompleted`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hiit_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `dateEpochMillis` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `rounds` INTEGER NOT NULL,
                        `workSeconds` INTEGER NOT NULL,
                        `restSeconds` INTEGER NOT NULL,
                        `rpe` INTEGER,
                        `notes` TEXT
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_hiit_sessions_dateEpochMillis` " +
                        "ON `hiit_sessions` (`dateEpochMillis`)",
                )
            }
        }

        @Volatile
        private var instance: FatigueLabDatabase? = null

        fun getInstance(context: Context): FatigueLabDatabase {
            return instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }
        }

        fun build(context: Context, name: String = DATABASE_NAME): FatigueLabDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                FatigueLabDatabase::class.java,
                name,
            )
                .addMigrations(MIGRATION_1_2)
                .build()

        /** Testler / önizlemeler için bellek içi veritabanı. */
        fun inMemory(context: Context): FatigueLabDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                FatigueLabDatabase::class.java,
            ).allowMainThreadQueries().build()

        /** Yalnızca testlerde tekil örneği sıfırlamak için. */
        fun resetInstanceForTesting() {
            synchronized(this) {
                runCatching { instance?.close() }
                instance = null
            }
        }
    }
}

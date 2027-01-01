package com.fatiguelab.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ExerciseEntity::class,
        ProgramStateEntity::class,
        WorkoutSessionEntity::class,
        CompletedSetEntity::class,
        ExerciseMappingOverrideEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(StringListConverters::class)
abstract class FatigueLabDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao

    abstract fun programStateDao(): ProgramStateDao

    abstract fun workoutSessionDao(): WorkoutSessionDao

    abstract fun completedSetDao(): CompletedSetDao

    abstract fun exerciseMappingOverrideDao(): ExerciseMappingOverrideDao

    companion object {
        const val DATABASE_NAME = "fatiguelab.db"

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
            ).build()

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

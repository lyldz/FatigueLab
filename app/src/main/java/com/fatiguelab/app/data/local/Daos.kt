package com.fatiguelab.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises ORDER BY id ASC")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises ORDER BY id ASC")
    suspend fun getAll(): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ExerciseEntity?

    @Query(
        """
        SELECT * FROM exercises
        WHERE nameEn = :name COLLATE NOCASE OR nameTr = :name COLLATE NOCASE
        ORDER BY CASE WHEN variantOf IS NULL THEN 0 ELSE 1 END, id ASC
        LIMIT 1
        """,
    )
    suspend fun findByExactName(name: String): ExerciseEntity?

    @Query(
        """
        SELECT * FROM exercises
        WHERE nameEn LIKE '%' || :query || '%' COLLATE NOCASE
           OR nameTr LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY CASE WHEN variantOf IS NULL THEN 0 ELSE 1 END, id ASC
        LIMIT :limit
        """,
    )
    fun observeSearch(query: String, limit: Int): Flow<List<ExerciseEntity>>

    @Query(
        """
        SELECT * FROM exercises
        WHERE nameEn LIKE '%' || :query || '%' COLLATE NOCASE
           OR nameTr LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY CASE WHEN variantOf IS NULL THEN 0 ELSE 1 END, id ASC
        LIMIT :limit
        """,
    )
    suspend fun search(query: String, limit: Int): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE primaryMuscles LIKE '%' || :muscle || '%' COLLATE NOCASE ORDER BY id ASC")
    suspend fun findByPrimaryMuscle(muscle: String): List<ExerciseEntity>

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(exercises: List<ExerciseEntity>)

    @Upsert
    suspend fun upsertAll(exercises: List<ExerciseEntity>)

    @Upsert
    suspend fun upsert(exercise: ExerciseEntity)

    @Query("DELETE FROM exercises WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM exercises")
    suspend fun deleteAll()
}

@Dao
interface ProgramStateDao {
    @Query("SELECT * FROM program_state LIMIT 1")
    fun observe(): Flow<ProgramStateEntity?>

    @Query("SELECT * FROM program_state LIMIT 1")
    suspend fun get(): ProgramStateEntity?

    @Upsert
    suspend fun upsert(state: ProgramStateEntity)

    @Query("UPDATE program_state SET lastSyncEpochMillis = :epochMillis WHERE id = :id")
    suspend fun updateLastSync(id: Int, epochMillis: Long)

    @Query("DELETE FROM program_state")
    suspend fun deleteAll()
}

@Dao
interface WorkoutSessionDao {
    @Query("SELECT * FROM workout_sessions ORDER BY dateEpochMillis DESC, id DESC")
    fun observeAll(): Flow<List<WorkoutSessionEntity>>

    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE dateEpochMillis BETWEEN :startEpochMillis AND :endEpochMillis
        ORDER BY dateEpochMillis DESC, id DESC
        """,
    )
    fun observeBetween(startEpochMillis: Long, endEpochMillis: Long): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions ORDER BY dateEpochMillis DESC, id DESC")
    suspend fun getAll(): List<WorkoutSessionEntity>

    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE dateEpochMillis BETWEEN :startEpochMillis AND :endEpochMillis
        ORDER BY dateEpochMillis ASC, id ASC
        """,
    )
    suspend fun getBetween(startEpochMillis: Long, endEpochMillis: Long): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE isDemoData = 1 ORDER BY dateEpochMillis ASC, id ASC")
    suspend fun getDemoSessions(): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_sessions ORDER BY dateEpochMillis DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<WorkoutSessionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: WorkoutSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(sessions: List<WorkoutSessionEntity>): List<Long>

    @Update
    suspend fun update(session: WorkoutSessionEntity)

    @Upsert
    suspend fun upsert(session: WorkoutSessionEntity)

    @Delete
    suspend fun delete(session: WorkoutSessionEntity)

    @Query("DELETE FROM workout_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM workout_sessions WHERE isDemoData = 1")
    suspend fun deleteDemoSessions()

    @Query("DELETE FROM workout_sessions")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM workout_sessions")
    suspend fun count(): Int
}

@Dao
interface CompletedSetDao {
    @Query("SELECT * FROM completed_sets WHERE sessionId = :sessionId ORDER BY setOrder ASC, id ASC")
    fun observeForSession(sessionId: Long): Flow<List<CompletedSetEntity>>

    @Query("SELECT * FROM completed_sets WHERE sessionId = :sessionId ORDER BY setOrder ASC, id ASC")
    suspend fun getForSession(sessionId: Long): List<CompletedSetEntity>

    @Query(
        """
        SELECT completed_sets.* FROM completed_sets
        INNER JOIN workout_sessions ON completed_sets.sessionId = workout_sessions.id
        WHERE workout_sessions.dateEpochMillis BETWEEN :startEpochMillis AND :endEpochMillis
        ORDER BY completed_sets.timestampEpochMillis ASC, completed_sets.setOrder ASC
        """,
    )
    suspend fun getBetween(startEpochMillis: Long, endEpochMillis: Long): List<CompletedSetEntity>

    @Query("SELECT * FROM completed_sets WHERE exerciseName = :exerciseName ORDER BY timestampEpochMillis DESC")
    suspend fun getByExerciseName(exerciseName: String): List<CompletedSetEntity>

    @Query("SELECT * FROM completed_sets WHERE openGymId = :openGymId ORDER BY timestampEpochMillis DESC")
    suspend fun getByOpenGymId(openGymId: String): List<CompletedSetEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(set: CompletedSetEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(sets: List<CompletedSetEntity>): List<Long>

    @Upsert
    suspend fun upsertAll(sets: List<CompletedSetEntity>)

    @Query("DELETE FROM completed_sets WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: Long)

    @Query("DELETE FROM completed_sets")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM completed_sets")
    suspend fun count(): Int
}

@Dao
interface ExerciseMappingOverrideDao {
    @Query("SELECT * FROM exercise_mapping_overrides ORDER BY liftosaurName ASC")
    fun observeAll(): Flow<List<ExerciseMappingOverrideEntity>>

    @Query("SELECT * FROM exercise_mapping_overrides ORDER BY liftosaurName ASC")
    suspend fun getAll(): List<ExerciseMappingOverrideEntity>

    @Query("SELECT * FROM exercise_mapping_overrides WHERE liftosaurName = :normalizedLiftosaurName LIMIT 1")
    suspend fun getByNormalizedName(normalizedLiftosaurName: String): ExerciseMappingOverrideEntity?

    @Upsert
    suspend fun upsert(override: ExerciseMappingOverrideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(overrides: List<ExerciseMappingOverrideEntity>)

    @Query("DELETE FROM exercise_mapping_overrides WHERE liftosaurName = :normalizedLiftosaurName")
    suspend fun deleteByNormalizedName(normalizedLiftosaurName: String)

    @Query("DELETE FROM exercise_mapping_overrides")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM exercise_mapping_overrides")
    suspend fun count(): Int
}

@Dao
interface RaceRecordDao {
    @Query("SELECT * FROM race_records ORDER BY dateEpochMillis DESC, id DESC")
    fun observeAll(): Flow<List<RaceRecordEntity>>

    @Query("SELECT * FROM race_records ORDER BY dateEpochMillis DESC, id DESC")
    suspend fun getAll(): List<RaceRecordEntity>

    @Query("SELECT * FROM race_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RaceRecordEntity?

    @Query(
        """
        SELECT * FROM race_records
        WHERE dateEpochMillis BETWEEN :startEpochMillis AND :endEpochMillis
        ORDER BY dateEpochMillis ASC, id ASC
        """,
    )
    suspend fun getBetween(startEpochMillis: Long, endEpochMillis: Long): List<RaceRecordEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: RaceRecordEntity): Long

    @Update
    suspend fun update(record: RaceRecordEntity)

    @Delete
    suspend fun delete(record: RaceRecordEntity)

    @Query("DELETE FROM race_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM race_records")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM race_records")
    suspend fun count(): Int
}

@Dao
interface HiitSessionDao {
    @Query("SELECT * FROM hiit_sessions ORDER BY dateEpochMillis DESC, id DESC")
    fun observeAll(): Flow<List<HiitSessionEntity>>

    @Query("SELECT * FROM hiit_sessions ORDER BY dateEpochMillis DESC, id DESC")
    suspend fun getAll(): List<HiitSessionEntity>

    @Query("SELECT * FROM hiit_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): HiitSessionEntity?

    @Query(
        """
        SELECT * FROM hiit_sessions
        WHERE dateEpochMillis BETWEEN :startEpochMillis AND :endEpochMillis
        ORDER BY dateEpochMillis ASC, id ASC
        """,
    )
    suspend fun getBetween(startEpochMillis: Long, endEpochMillis: Long): List<HiitSessionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: HiitSessionEntity): Long

    @Update
    suspend fun update(session: HiitSessionEntity)

    @Delete
    suspend fun delete(session: HiitSessionEntity)

    @Query("DELETE FROM hiit_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM hiit_sessions")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM hiit_sessions")
    suspend fun count(): Int
}

package com.fatiguelab.app.data.repository

import androidx.room.withTransaction
import com.fatiguelab.app.data.local.CompletedSetDao
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.ProgramStateDao
import com.fatiguelab.app.data.local.ProgramStateEntity
import com.fatiguelab.app.data.local.WorkoutSessionDao
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.security.AppPreferencesStore
import kotlinx.coroutines.flow.Flow

/**
 * API anahtarı olmadan çalışan demo/mock veri deposu.
 *
 * [DemoWorkoutDataProvider] ile 14 günlük gerçekçi geçmiş üretir ve Room'a
 * yazar; tüm `WorkoutRepository` yetenekleri (akışlar, oturumlar, setler,
 * `sync`) çevrimdışı test edilebilir. Demo kayıtları `isDemoData = true` ile
 * işaretlenir ve [clearDemoData] gerçek verilere dokunmaz.
 */
class MockLiftosaurRepository(
    private val database: FatigueLabDatabase,
    private val provider: DemoWorkoutDataProvider,
    private val appPreferencesStore: AppPreferencesStore? = null,
) : WorkoutRepository {
    private val programStateDao: ProgramStateDao = database.programStateDao()
    private val sessionDao: WorkoutSessionDao = database.workoutSessionDao()
    private val setDao: CompletedSetDao = database.completedSetDao()

    override val programState: Flow<ProgramStateEntity?> = programStateDao.observe()
    override val sessions: Flow<List<WorkoutSessionEntity>> = sessionDao.observeAll()

    override suspend fun getProgramState(): ProgramStateEntity? = programStateDao.get()

    override suspend fun getSessions(): List<WorkoutSessionEntity> = sessionDao.getAll()

    override suspend fun getSessionsBetween(
        startEpochMillis: Long,
        endEpochMillis: Long,
    ): List<WorkoutSessionEntity> = sessionDao.getBetween(startEpochMillis, endEpochMillis)

    override suspend fun getSetsForSession(sessionId: Long): List<CompletedSetEntity> =
        setDao.getForSession(sessionId)

    override suspend fun sync(): SyncResult = seedDemoData()

    override suspend fun seedDemoData(): SyncResult {
        val snapshot = provider.buildSnapshot()
        val syncedAt = snapshot.programState.lastSyncEpochMillis
        var sessionCount = 0
        var setCount = 0

        database.withTransaction {
            // Önceki demo verisini temizle (setler FK cascade ile silinir).
            sessionDao.deleteDemoSessions()
            for (demo in snapshot.sessions) {
                val sessionId = sessionDao.insert(
                    WorkoutSessionEntity(
                        remoteId = demo.remoteId,
                        dateEpochMillis = demo.dateEpochMillis,
                        phase = demo.phase,
                        week = demo.week,
                        day = demo.day,
                        dayName = demo.dayName,
                        label = demo.label,
                        totalTonnageKg = demo.totalTonnageKg,
                        notes = demo.notes,
                        isDemoData = true,
                    ),
                )
                val setEntities = demo.sets.map { set ->
                    CompletedSetEntity(
                        sessionId = sessionId,
                        exerciseName = set.exerciseName,
                        openGymId = set.openGymId,
                        weightKg = set.weightKg,
                        reps = set.reps,
                        rpe = set.rpe,
                        estimated1RmKg = set.estimated1RmKg,
                        timestampEpochMillis = set.timestampEpochMillis,
                        setOrder = set.setOrder,
                    )
                }
                if (setEntities.isNotEmpty()) {
                    setDao.insertAll(setEntities)
                }
                sessionCount++
                setCount += setEntities.size
            }
            programStateDao.upsert(snapshot.programState)
        }

        appPreferencesStore?.let { prefs ->
            prefs.setDemoModeEnabled(true)
            prefs.setLastSyncEpochMillis(syncedAt)
        }

        return SyncResult.Success(
            syncedAtEpochMillis = syncedAt,
            sessionsSynced = sessionCount,
            setsSynced = setCount,
            programPosition = snapshot.programPosition,
            isDemoData = true,
        )
    }

    override suspend fun clearDemoData() {
        database.withTransaction {
            sessionDao.deleteDemoSessions()
            val current = programStateDao.get()
            if (current?.isDemoData == true) {
                programStateDao.deleteAll()
            }
        }
        appPreferencesStore?.setDemoModeEnabled(false)
    }

    override fun toString(): String = "MockLiftosaurRepository(demo provider)"
}

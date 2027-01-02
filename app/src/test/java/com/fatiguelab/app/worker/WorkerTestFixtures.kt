package com.fatiguelab.app.worker

import com.fatiguelab.app.data.cache.FatigueSnapshotCache
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.ProgramStateEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.data.repository.WorkoutRepository
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class FakeWorkoutRepository(
    sessions: List<WorkoutSessionEntity> = emptyList(),
    var setsBySession: Map<Long, List<CompletedSetEntity>> = emptyMap(),
    var syncHandler: suspend () -> SyncResult = {
        SyncResult.Failure(
            reason = com.fatiguelab.app.data.repository.SyncFailureReason.UNKNOWN,
            message = "sync handler ayarlanmadı",
        )
    },
    var seedHandler: suspend () -> SyncResult = {
        SyncResult.Failure(
            reason = com.fatiguelab.app.data.repository.SyncFailureReason.UNKNOWN,
            message = "seed handler ayarlanmadı",
        )
    },
) : WorkoutRepository {
    var sessionList: List<WorkoutSessionEntity> = sessions
    var syncCalls: Int = 0
    var seedCalls: Int = 0
    var getSessionsCalls: Int = 0
    var getSetsForSessionCalls: Int = 0
    val requestedSetSessionIds: MutableList<Long> = mutableListOf()

    override val programState: Flow<ProgramStateEntity?> = flowOf(null)
    override val sessions: Flow<List<WorkoutSessionEntity>> get() = flowOf(sessionList)

    override suspend fun getProgramState(): ProgramStateEntity? = null

    override suspend fun getSessions(): List<WorkoutSessionEntity> {
        getSessionsCalls++
        return sessionList
    }

    override suspend fun getSessionsBetween(
        startEpochMillis: Long,
        endEpochMillis: Long,
    ): List<WorkoutSessionEntity> =
        sessionList.filter { it.dateEpochMillis in startEpochMillis..endEpochMillis }

    override suspend fun getSetsForSession(sessionId: Long): List<CompletedSetEntity> {
        getSetsForSessionCalls++
        requestedSetSessionIds.add(sessionId)
        return setsBySession[sessionId].orEmpty()
    }

    override suspend fun sync(): SyncResult {
        syncCalls++
        return syncHandler()
    }

    override suspend fun seedDemoData(): SyncResult {
        seedCalls++
        return seedHandler()
    }

    override suspend fun clearDemoData() {
        sessionList = emptyList()
        setsBySession = emptyMap()
    }
}

internal class FakeSnapshotCache : FatigueSnapshotCache {
    val saved: MutableList<Pair<FatigueSnapshot, Long>> = mutableListOf()
    private var current: FatigueSnapshot? = null
    private var savedAt: Long? = null

    override suspend fun save(snapshot: FatigueSnapshot, savedAtEpochMillis: Long) {
        saved.add(snapshot to savedAtEpochMillis)
        current = snapshot
        savedAt = savedAtEpochMillis
    }

    override suspend fun load(): FatigueSnapshot? = current

    override suspend fun lastSavedAtEpochMillis(): Long? = savedAt

    override suspend fun clear() {
        saved.clear()
        current = null
        savedAt = null
    }
}

internal fun testSessionEntity(
    id: Long,
    dateEpochMillis: Long,
    isDemoData: Boolean = true,
) = WorkoutSessionEntity(
    id = id,
    remoteId = "session-$id",
    dateEpochMillis = dateEpochMillis,
    phase = 1,
    week = 1,
    day = id.toInt(),
    dayName = "Test Günü",
    label = "Faz 1 • Hafta 1 • Gün ${id.toInt()} — Test Günü",
    totalTonnageKg = 0.0,
    notes = null,
    isDemoData = isDemoData,
)

internal fun testSetEntity(
    sessionId: Long,
    exerciseName: String = "Bench Press",
    weightKg: Double = 100.0,
    reps: Int = 5,
    rpe: Double? = 8.0,
    openGymId: String? = null,
    timestampEpochMillis: Long = 0L,
    setOrder: Int = 0,
) = CompletedSetEntity(
    id = 0L,
    sessionId = sessionId,
    exerciseName = exerciseName,
    openGymId = openGymId,
    weightKg = weightKg,
    reps = reps,
    rpe = rpe,
    estimated1RmKg = null,
    timestampEpochMillis = timestampEpochMillis,
    setOrder = setOrder,
)

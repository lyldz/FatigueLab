package com.fatiguelab.app.worker

import com.fatiguelab.app.data.cache.FatigueSnapshotCache
import com.fatiguelab.app.data.cache.FatigueSnapshotPublisher
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.repository.SyncFailureReason
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.data.repository.TrainingDataMapper
import com.fatiguelab.app.data.repository.WorkoutRepository
import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.engine.FatigueEngine
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import kotlinx.coroutines.CancellationException

/** Çalışma modu isteği. */
enum class RefreshMode {
    /** Cihazdaki tercihlere göre (demo modu açıksa ağsız) otomatik seç. */
    AUTO,
    /** Yalnızca yerel demo verisi; ağ isteği asla yapılmaz. */
    DEMO,
    /** Uzak Liftosaur senkronizasyonu + yorgunluk yenileme. */
    REMOTE,
}

/** İşçinin gerçekte izlediği yol. */
enum class RefreshPath {
    DEMO_LOCAL,
    REMOTE_SYNC,
    LOCAL_ONLY,
}

data class FatigueRefreshOutcome(
    val path: RefreshPath,
    val usedNetwork: Boolean,
    val syncResult: SyncResult?,
    val snapshot: FatigueSnapshot,
    val sessionCount: Int,
    val setCount: Int,
    val message: String? = null,
)

sealed interface FatigueRefreshResult {
    data class Success(val outcome: FatigueRefreshOutcome) : FatigueRefreshResult

    data class RetryableFailure(
        val reason: String,
        val message: String,
    ) : FatigueRefreshResult

    data class PermanentFailure(
        val reason: String,
        val message: String,
    ) : FatigueRefreshResult
}

/**
 * WorkManager işçisinin test edilebilir çekirdeği.
 *
 * - Demo modu tercihi açıksa **hiçbir zaman** [remoteRepository] çağrılmaz;
 *   yalnızca yerel demo/odağından yorgunluk yeniden hesaplanır (gerekirse
 *   ağsız `seedDemoData()` ile demo geçmişi oluşturulur).
 * - Uzak modda `remoteRepository.sync()` çağrılır; başarıda güncel oturum/setler
 *   üzerinden yorgunluk hesaplanıp önbelleğe yazılır.
 * - Token yoksa (`NOT_CONFIGURED`) ağ isteği yapılmadığı için başarısız
 *   sayılmaz; mevcut yerel veriden yorgunluk yenilenir (`LOCAL_ONLY`).
 * - Ağ/rate-limit hataları yeniden denenebilir; yetki/ayrıştırma/HTTP hataları
 *   kalıcı hatadır.
 */
class FatigueRefreshRunner(
    private val demoRepository: WorkoutRepository,
    private val remoteRepository: WorkoutRepository,
    private val readPreferences: suspend () -> AppPreferences,
    private val snapshotCache: FatigueSnapshotCache? = null,
    private val snapshotPublisher: FatigueSnapshotPublisher? = null,
    private val mapper: TrainingDataMapper = TrainingDataMapper(),
    private val fatigueEngine: FatigueEngine = FatigueEngine(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun execute(mode: RefreshMode = RefreshMode.AUTO): FatigueRefreshResult {
        val now = clock()
        val preferences = readPreferences()
        val effectiveMode = when (mode) {
            RefreshMode.DEMO -> RefreshMode.DEMO
            RefreshMode.REMOTE -> if (preferences.demoModeEnabled) RefreshMode.DEMO else RefreshMode.REMOTE
            RefreshMode.AUTO -> if (preferences.demoModeEnabled) RefreshMode.DEMO else RefreshMode.REMOTE
        }
        return when (effectiveMode) {
            RefreshMode.DEMO -> executeDemo(preferences, now)
            RefreshMode.REMOTE -> executeRemote(preferences, now)
            RefreshMode.AUTO -> error("AUTO modu çözümlenmeliydi")
        }
    }

    private suspend fun executeDemo(
        preferences: AppPreferences,
        now: Long,
    ): FatigueRefreshResult {
        var sessions = demoRepository.getSessions()
        var syncResult: SyncResult? = null
        if (sessions.isEmpty()) {
            val seedResult = demoRepository.seedDemoData()
            if (seedResult is SyncResult.Failure) {
                return FatigueRefreshResult.PermanentFailure(
                    reason = "DEMO_SEED_FAILED",
                    message = seedResult.message,
                )
            }
            syncResult = seedResult
            sessions = demoRepository.getSessions()
        }
        val inputs = loadInputs(demoRepository, sessions)
        val snapshot = computeSnapshot(inputs, preferences, now)
        snapshotCache?.save(snapshot, now)
        publishWidgetSnapshot(snapshot, now)
        return FatigueRefreshResult.Success(
            FatigueRefreshOutcome(
                path = RefreshPath.DEMO_LOCAL,
                usedNetwork = false,
                syncResult = syncResult,
                snapshot = snapshot,
                sessionCount = inputs.size,
                setCount = inputs.sumOf { it.sets.size },
            ),
        )
    }

    private suspend fun executeRemote(
        preferences: AppPreferences,
        now: Long,
    ): FatigueRefreshResult {
        return when (val syncResult = remoteRepository.sync()) {
            is SyncResult.Success -> {
                val sessions = remoteRepository.getSessions()
                val inputs = loadInputs(remoteRepository, sessions)
                val snapshot = computeSnapshot(inputs, preferences, now)
                snapshotCache?.save(snapshot, now)
                publishWidgetSnapshot(snapshot, now)
                FatigueRefreshResult.Success(
                    FatigueRefreshOutcome(
                        path = RefreshPath.REMOTE_SYNC,
                        usedNetwork = true,
                        syncResult = syncResult,
                        snapshot = snapshot,
                        sessionCount = inputs.size,
                        setCount = inputs.sumOf { it.sets.size },
                    ),
                )
            }

            is SyncResult.Failure -> when (syncResult.reason) {
                SyncFailureReason.NOT_CONFIGURED -> {
                    // Ağ çağrısı yapılmadı; mevcut yerel veriden yeniden hesapla.
                    val sessions = remoteRepository.getSessions()
                    val inputs = loadInputs(remoteRepository, sessions)
                    val snapshot = computeSnapshot(inputs, preferences, now)
                    snapshotCache?.save(snapshot, now)
                    publishWidgetSnapshot(snapshot, now)
                    FatigueRefreshResult.Success(
                        FatigueRefreshOutcome(
                            path = RefreshPath.LOCAL_ONLY,
                            usedNetwork = false,
                            syncResult = syncResult,
                            snapshot = snapshot,
                            sessionCount = inputs.size,
                            setCount = inputs.sumOf { it.sets.size },
                            message = syncResult.message,
                        ),
                    )
                }

                SyncFailureReason.RATE_LIMITED,
                SyncFailureReason.NETWORK_ERROR,
                -> FatigueRefreshResult.RetryableFailure(
                    reason = syncResult.reason.name,
                    message = syncResult.message,
                )

                SyncFailureReason.UNAUTHORIZED,
                SyncFailureReason.PARSE_ERROR,
                SyncFailureReason.HTTP_ERROR,
                SyncFailureReason.UNKNOWN,
                -> FatigueRefreshResult.PermanentFailure(
                    reason = syncResult.reason.name,
                    message = syncResult.message,
                )
            }
        }
    }

    private suspend fun computeSnapshot(
        inputs: List<TrainingSessionInput>,
        preferences: AppPreferences,
        now: Long,
    ): FatigueSnapshot = fatigueEngine.computeSnapshot(
        sessions = inputs,
        nowEpochMillis = now,
        recoverySpeedMultiplier = preferences.recoverySpeedMultiplier,
    )

    /**
     * Widget özetini yayınlar. Yayıncı hata verirse ana yorgunluk akışı
     * etkilenmez (iptal sinyali yine iletilir).
     */
    private suspend fun publishWidgetSnapshot(snapshot: FatigueSnapshot, now: Long) {
        val publisher = snapshotPublisher ?: return
        try {
            publisher.publish(snapshot, now)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Widget güncellemesi ana akışı düşürmemeli.
        }
    }

    private suspend fun loadInputs(
        repository: WorkoutRepository,
        sessions: List<WorkoutSessionEntity>,
    ): List<TrainingSessionInput> {
        val setsBySession = HashMap<Long, List<CompletedSetEntity>>(sessions.size)
        for (session in sessions) {
            setsBySession[session.id] = repository.getSetsForSession(session.id)
        }
        return mapper.mapSessions(sessions, setsBySession)
    }
}

package com.fatiguelab.app.data.repository

import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.ProgramStateEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.domain.model.ProgramPosition
import kotlinx.coroutines.flow.Flow

/** Senkronizasyon hatasının sınıflandırılmış nedeni. */
enum class SyncFailureReason {
    NOT_CONFIGURED,
    UNAUTHORIZED,
    RATE_LIMITED,
    NETWORK_ERROR,
    PARSE_ERROR,
    HTTP_ERROR,
    UNKNOWN,
}

/**
 * `WorkoutRepository.sync()` sonucu. Aşama 3 (`FatigueSyncWorker`) ve Aşama 5
 * (ViewModels) bu sonucu doğrudan UI durumuna/Worker çıktısına çevirebilir.
 */
sealed interface SyncResult {
    val isSuccess: Boolean

    data class Success(
        val syncedAtEpochMillis: Long,
        val sessionsSynced: Int,
        val setsSynced: Int,
        val programPosition: ProgramPosition? = null,
        val isDemoData: Boolean = false,
    ) : SyncResult {
        override val isSuccess: Boolean get() = true
    }

    data class Failure(
        val reason: SyncFailureReason,
        val message: String,
        val retryAfterSeconds: Long? = null,
        val httpStatus: Int? = null,
        val cause: Throwable? = null,
    ) : SyncResult {
        override val isSuccess: Boolean get() = false
    }
}

/**
 * Antrenman verisinin tek soyutlama noktası. Aşama 3 yorgunluk motoru ve
 * Aşama 5 ekranları yalnızca bu arayüze bağlanır; demo modu
 * ([MockLiftosaurRepository]) ile gerçek Liftosaur senkronizasyonu
 * ([RemoteWorkoutRepository]) birbirinin yerine geçebilir.
 */
interface WorkoutRepository {
    /** Aktif program konumu (tek satır); veri yoksa `null`. */
    val programState: Flow<ProgramStateEntity?>

    /** Tüm antrenman oturumları, en yeniden eskiye sıralı. */
    val sessions: Flow<List<WorkoutSessionEntity>>

    suspend fun getProgramState(): ProgramStateEntity?

    suspend fun getSessions(): List<WorkoutSessionEntity>

    suspend fun getSessionsBetween(startEpochMillis: Long, endEpochMillis: Long): List<WorkoutSessionEntity>

    suspend fun getSetsForSession(sessionId: Long): List<CompletedSetEntity>

    /** Aktif kaynaktan (API veya demo) veriyi çeker ve yerel veritabanına yazar. */
    suspend fun sync(): SyncResult

    /** API anahtarı olmadan 14 günlük demo verisini yükler (idempotent). */
    suspend fun seedDemoData(): SyncResult

    /** Yalnızca demo verisini temizler; gerçek senkronize verilere dokunmaz. */
    suspend fun clearDemoData()
}

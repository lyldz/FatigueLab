package com.fatiguelab.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.domain.engine.FatigueEngine
import com.fatiguelab.app.widget.WidgetFatigueSnapshotPublisher

/**
 * Periyodik veya tek seferlik Liftosaur senkronizasyonu + kas yorgunluğu
 * yenileme işçisi.
 *
 * Ağ erişimi yalnızca uzak Liftosaur senkronizasyonu gerektiğinde yapılır;
 * demo modunda `remoteRepository` hiç çağrılmaz. Ağ kısıtı işçi isteğine
 * [FatigueWorkScheduler] tarafından eklenir: uzak isteklerde
 * `NetworkType.CONNECTED`, yerel/demo isteklerde ağ kısıtı yoktur.
 */
class FatigueSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val refreshMode = parseRefreshMode(inputData.getString(KEY_WORK_MODE))
        val runner = runnerFactory?.invoke(applicationContext) ?: createDefaultRunner()
        return when (val result = runner.execute(refreshMode)) {
            is FatigueRefreshResult.Success -> Result.success(result.outcome.toWorkData())
            is FatigueRefreshResult.RetryableFailure -> {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    Result.failure(
                        workDataOf(
                            KEY_ERROR to result.message,
                            KEY_REASON to result.reason,
                        ),
                    )
                }
            }

            is FatigueRefreshResult.PermanentFailure -> Result.failure(
                workDataOf(
                    KEY_ERROR to result.message,
                    KEY_REASON to result.reason,
                ),
            )
        }
    }

    private fun createDefaultRunner(): FatigueRefreshRunner {
        val container = FatigueLabContainer.getInstance(applicationContext)
        return FatigueRefreshRunner(
            demoRepository = container.mockRepository,
            remoteRepository = container.remoteRepository,
            readPreferences = { container.appPreferencesStore.current() },
            snapshotCache = container.fatigueSnapshotCache,
            snapshotPublisher = WidgetFatigueSnapshotPublisher(applicationContext),
            mapper = container.trainingDataMapper,
            fatigueEngine = FatigueEngine(),
            clock = System::currentTimeMillis,
        )
    }

    private fun parseRefreshMode(raw: String?): RefreshMode = when (raw) {
        FatigueWorkMode.LOCAL_DEMO.name -> RefreshMode.DEMO
        FatigueWorkMode.REMOTE_SYNC.name -> RefreshMode.REMOTE
        else -> RefreshMode.AUTO
    }

    private fun FatigueRefreshOutcome.toWorkData(): Data {
        val hottest = snapshot.hottestMuscle
        val builder = Data.Builder()
            .putString(OUTPUT_PATH, path.name)
            .putBoolean(OUTPUT_USED_NETWORK, usedNetwork)
            .putInt(OUTPUT_SESSIONS, sessionCount)
            .putInt(OUTPUT_SETS, setCount)
            .putLong(OUTPUT_COMPUTED_AT, snapshot.computedAtEpochMillis)
            .putString(OUTPUT_HOTTEST_MUSCLE, hottest?.muscleGroup.orEmpty())
            .putFloat(OUTPUT_HOTTEST_FATIGUE_PERCENT, hottest?.fatiguePercent ?: 0f)
        when (val sync = syncResult) {
            null -> builder.putBoolean(OUTPUT_SYNC_SUCCESS, true)
            is SyncResult.Success -> builder.putBoolean(OUTPUT_SYNC_SUCCESS, true)
            is SyncResult.Failure -> builder
                .putBoolean(OUTPUT_SYNC_SUCCESS, false)
                .putString(OUTPUT_SYNC_REASON, sync.reason.name)
        }
        message?.let { builder.putString(OUTPUT_MESSAGE, it) }
        return builder.build()
    }

    companion object {
        /** İşçi girdisinde kullanılan mod anahtarı ([FatigueWorkMode] adı). */
        const val KEY_WORK_MODE = "work_mode"
        const val KEY_ERROR = "error"
        const val KEY_REASON = "reason"

        const val OUTPUT_PATH = "path"
        const val OUTPUT_USED_NETWORK = "used_network"
        const val OUTPUT_SESSIONS = "sessions"
        const val OUTPUT_SETS = "sets"
        const val OUTPUT_COMPUTED_AT = "computed_at"
        const val OUTPUT_SYNC_SUCCESS = "sync_success"
        const val OUTPUT_SYNC_REASON = "sync_reason"
        const val OUTPUT_MESSAGE = "message"
        const val OUTPUT_HOTTEST_MUSCLE = "hottest_muscle"
        const val OUTPUT_HOTTEST_FATIGUE_PERCENT = "hottest_fatigue_percent"

        const val MAX_RETRY_ATTEMPTS = 3

        /**
         * Testlerde işçiye sahte bağımlılıklı [FatigueRefreshRunner] enjekte
         * etmek için kanca; üretimde `null` kalır.
         */
        internal var runnerFactory: ((Context) -> FatigueRefreshRunner)? = null
    }
}

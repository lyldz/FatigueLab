package com.fatiguelab.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.fatiguelab.app.data.security.AppPreferencesStore
import java.util.concurrent.TimeUnit

/** Zamanlanan işin türü; ağ kısıtını ve işçi modunu belirler. */
enum class FatigueWorkMode {
    /** Yerel demo/odağı yenilemesi; ağ kısıtı yoktur ve ağ isteği yapılmaz. */
    LOCAL_DEMO,

    /** Uzak Liftosaur senkronizasyonu; yalnızca ağ bağlıyken çalışır. */
    REMOTE_SYNC,
    ;

    fun toRefreshMode(): RefreshMode = when (this) {
        LOCAL_DEMO -> RefreshMode.DEMO
        REMOTE_SYNC -> RefreshMode.REMOTE
    }
}

/** Yorgunluk/senkronizasyon işçisinin WorkManager zamanlayıcısı. */
object FatigueWorkScheduler {
    const val UNIQUE_PERIODIC_WORK = "fatiguelab_fatigue_periodic"
    const val UNIQUE_ONE_TIME_WORK = "fatiguelab_fatigue_sync_once"
    const val TAG_FATIGUE_WORK = "fatiguelab_fatigue"
    const val TAG_LOCAL_DEMO = "fatigue_local_demo"
    const val TAG_REMOTE_SYNC = "fatigue_remote_sync"

    /** WorkManager minimum periyodik aralık 15 dakikadır. */
    const val MIN_PERIODIC_INTERVAL_MINUTES = 15L
    const val MIN_FLEX_MINUTES = 5L

    /** Varsayılan periyodik yenileme: 12 saatte bir, 60 dk esneklik. */
    const val DEFAULT_PERIODIC_INTERVAL_MINUTES = 12L * 60L
    const val DEFAULT_FLEX_MINUTES = 60L

    const val BACKOFF_SECONDS = 30L
    const val MAX_BACKOFF_HOURS = 2L

    /** Uzak istek: yalnızca ağ bağlıyken ve pil düşük değilken çalışır. */
    fun constraintsFor(mode: FatigueWorkMode): Constraints {
        val builder = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
        if (mode == FatigueWorkMode.REMOTE_SYNC) {
            builder.setRequiredNetworkType(NetworkType.CONNECTED)
        }
        return builder.build()
    }

    fun inputDataFor(mode: FatigueWorkMode) =
        workDataOf(FatigueSyncWorker.KEY_WORK_MODE to mode.name)

    fun buildOneTimeRequest(mode: FatigueWorkMode): OneTimeWorkRequest {
        val builder = OneTimeWorkRequestBuilder<FatigueSyncWorker>()
            .setConstraints(constraintsFor(mode))
            .setInputData(inputDataFor(mode))
            .addTag(TAG_FATIGUE_WORK)
            .addTag(tagFor(mode))
        if (mode == FatigueWorkMode.REMOTE_SYNC) {
            builder.setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
        }
        return builder.build()
    }

    fun buildPeriodicRequest(
        mode: FatigueWorkMode,
        intervalMinutes: Long = DEFAULT_PERIODIC_INTERVAL_MINUTES,
        flexMinutes: Long = DEFAULT_FLEX_MINUTES,
    ): PeriodicWorkRequest {
        val interval = intervalMinutes.coerceAtLeast(MIN_PERIODIC_INTERVAL_MINUTES)
        val maxFlex = (interval - 1L).coerceAtLeast(MIN_FLEX_MINUTES)
        val flex = flexMinutes.coerceIn(MIN_FLEX_MINUTES, maxFlex)
        return PeriodicWorkRequestBuilder<FatigueSyncWorker>(
            interval,
            TimeUnit.MINUTES,
            flex,
            TimeUnit.MINUTES,
        )
            .setConstraints(constraintsFor(mode))
            .setInputData(inputDataFor(mode))
            .addTag(TAG_FATIGUE_WORK)
            .addTag(tagFor(mode))
            .build()
    }

    /** Tek seferlik senkron/yorgunluk yenileme işini kuyruğa alır. */
    fun enqueueOneTime(
        context: Context,
        mode: FatigueWorkMode,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE,
    ) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_ONE_TIME_WORK,
            policy,
            buildOneTimeRequest(mode),
        )
    }

    /** Periyodik yenileme işini kuyruğa alır (önceki tekil işi değiştirir). */
    fun enqueuePeriodic(
        context: Context,
        mode: FatigueWorkMode,
        intervalMinutes: Long = DEFAULT_PERIODIC_INTERVAL_MINUTES,
        flexMinutes: Long = DEFAULT_FLEX_MINUTES,
    ) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.REPLACE,
            buildPeriodicRequest(mode, intervalMinutes, flexMinutes),
        )
    }

    /**
     * Mevcut tercihlere göre doğru modu seçip zamanlar: demo modu açıksa ağ
     * kısıtı olmayan yerel iş, kapalıysa `NetworkType.CONNECTED` isteyen uzak
     * iş. Demo ↔ uzak geçişinde çağrılarak tekil işin kısıtı güncellenmelidir.
     */
    suspend fun scheduleForCurrentMode(
        context: Context,
        appPreferencesStore: AppPreferencesStore,
        periodic: Boolean,
        intervalMinutes: Long = DEFAULT_PERIODIC_INTERVAL_MINUTES,
        flexMinutes: Long = DEFAULT_FLEX_MINUTES,
    ) {
        val preferences = appPreferencesStore.current()
        val mode = if (preferences.demoModeEnabled) {
            FatigueWorkMode.LOCAL_DEMO
        } else {
            FatigueWorkMode.REMOTE_SYNC
        }
        if (periodic) {
            enqueuePeriodic(context, mode, intervalMinutes, flexMinutes)
        } else {
            enqueueOneTime(context, mode)
        }
    }

    fun cancelAll(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        workManager.cancelUniqueWork(UNIQUE_ONE_TIME_WORK)
    }

    fun tagFor(mode: FatigueWorkMode): String = when (mode) {
        FatigueWorkMode.LOCAL_DEMO -> TAG_LOCAL_DEMO
        FatigueWorkMode.REMOTE_SYNC -> TAG_REMOTE_SYNC
    }
}

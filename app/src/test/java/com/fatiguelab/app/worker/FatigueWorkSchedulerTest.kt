package com.fatiguelab.app.worker

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.work.BackoffPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.fatiguelab.app.data.security.AppPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FatigueWorkSchedulerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesStore: AppPreferencesStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(temporaryFolder.newFolder("prefs"), "scheduler.preferences_pb") },
        )
        preferencesStore = AppPreferencesStore(dataStore, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    @Test
    fun buildOneTimeRequest_remote_requiresConnectedNetworkAndBatteryNotLow() {
        val request = FatigueWorkScheduler.buildOneTimeRequest(FatigueWorkMode.REMOTE_SYNC)
        val spec = request.workSpec
        assertFalse(spec.isPeriodic)
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertTrue(spec.constraints.requiresBatteryNotLow())
        assertEquals(
            FatigueWorkMode.REMOTE_SYNC.name,
            spec.input.getString(FatigueSyncWorker.KEY_WORK_MODE),
        )
        assertTrue(request.tags.contains(FatigueWorkScheduler.TAG_FATIGUE_WORK))
        assertTrue(request.tags.contains(FatigueWorkScheduler.TAG_REMOTE_SYNC))
        assertFalse(request.tags.contains(FatigueWorkScheduler.TAG_LOCAL_DEMO))
        assertEquals(BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(
            TimeUnit.SECONDS.toMillis(FatigueWorkScheduler.BACKOFF_SECONDS),
            spec.backoffDelayDuration,
        )
    }

    @Test
    fun buildOneTimeRequest_localDemo_hasNoNetworkConstraint() {
        val request = FatigueWorkScheduler.buildOneTimeRequest(FatigueWorkMode.LOCAL_DEMO)
        val spec = request.workSpec
        assertFalse(spec.isPeriodic)
        assertEquals(NetworkType.NOT_REQUIRED, spec.constraints.requiredNetworkType)
        assertTrue(spec.constraints.requiresBatteryNotLow())
        assertFalse(spec.constraints.hasContentUriTriggers())
        assertEquals(
            FatigueWorkMode.LOCAL_DEMO.name,
            spec.input.getString(FatigueSyncWorker.KEY_WORK_MODE),
        )
        assertTrue(request.tags.contains(FatigueWorkScheduler.TAG_FATIGUE_WORK))
        assertTrue(request.tags.contains(FatigueWorkScheduler.TAG_LOCAL_DEMO))
        assertFalse(request.tags.contains(FatigueWorkScheduler.TAG_REMOTE_SYNC))
    }

    @Test
    fun buildPeriodicRequest_remote_usesDefaultIntervalFlexAndConnectedConstraint() {
        val request = FatigueWorkScheduler.buildPeriodicRequest(FatigueWorkMode.REMOTE_SYNC)
        val spec = request.workSpec
        assertTrue(spec.isPeriodic)
        assertEquals(
            TimeUnit.MINUTES.toMillis(FatigueWorkScheduler.DEFAULT_PERIODIC_INTERVAL_MINUTES),
            spec.intervalDuration,
        )
        assertEquals(
            TimeUnit.MINUTES.toMillis(FatigueWorkScheduler.DEFAULT_FLEX_MINUTES),
            spec.flexDuration,
        )
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertTrue(spec.constraints.requiresBatteryNotLow())
        assertEquals(
            FatigueWorkMode.REMOTE_SYNC.name,
            spec.input.getString(FatigueSyncWorker.KEY_WORK_MODE),
        )
    }

    @Test
    fun buildPeriodicRequest_localDemo_hasNoNetworkAndClampsInvalidIntervals() {
        val local = FatigueWorkScheduler.buildPeriodicRequest(FatigueWorkMode.LOCAL_DEMO)
        assertTrue(local.workSpec.isPeriodic)
        assertEquals(NetworkType.NOT_REQUIRED, local.workSpec.constraints.requiredNetworkType)

        // 15 dakika altı aralık 15'e, 5 dakika altı esneklik 5'e yükseltilir.
        val tooShort = FatigueWorkScheduler.buildPeriodicRequest(
            FatigueWorkMode.LOCAL_DEMO,
            intervalMinutes = 5L,
            flexMinutes = 1L,
        )
        assertEquals(
            TimeUnit.MINUTES.toMillis(FatigueWorkScheduler.MIN_PERIODIC_INTERVAL_MINUTES),
            tooShort.workSpec.intervalDuration,
        )
        assertEquals(
            TimeUnit.MINUTES.toMillis(FatigueWorkScheduler.MIN_FLEX_MINUTES),
            tooShort.workSpec.flexDuration,
        )

        // Esneklik aralıktan küçük olmalı: 15 dk aralık, 60 dk esneklik -> 14 dk.
        val hugeFlex = FatigueWorkScheduler.buildPeriodicRequest(
            FatigueWorkMode.REMOTE_SYNC,
            intervalMinutes = 15L,
            flexMinutes = 60L,
        )
        assertEquals(TimeUnit.MINUTES.toMillis(15L), hugeFlex.workSpec.intervalDuration)
        assertEquals(TimeUnit.MINUTES.toMillis(14L), hugeFlex.workSpec.flexDuration)

        // Özel geçerli aralık/esneklik korunur.
        val custom = FatigueWorkScheduler.buildPeriodicRequest(
            FatigueWorkMode.LOCAL_DEMO,
            intervalMinutes = 120L,
            flexMinutes = 20L,
        )
        assertEquals(TimeUnit.MINUTES.toMillis(120L), custom.workSpec.intervalDuration)
        assertEquals(TimeUnit.MINUTES.toMillis(20L), custom.workSpec.flexDuration)
    }

    @Test
    fun modeMappings_areConsistent() {
        assertEquals(RefreshMode.DEMO, FatigueWorkMode.LOCAL_DEMO.toRefreshMode())
        assertEquals(RefreshMode.REMOTE, FatigueWorkMode.REMOTE_SYNC.toRefreshMode())
        assertEquals(FatigueWorkScheduler.TAG_LOCAL_DEMO, FatigueWorkScheduler.tagFor(FatigueWorkMode.LOCAL_DEMO))
        assertEquals(FatigueWorkScheduler.TAG_REMOTE_SYNC, FatigueWorkScheduler.tagFor(FatigueWorkMode.REMOTE_SYNC))
    }

    @Test
    fun enqueueOneTime_registersUniqueWorkWithExpectedConstraints() {
        FatigueWorkScheduler.enqueueOneTime(context, FatigueWorkMode.REMOTE_SYNC)

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_ONE_TIME_WORK)
            .get()
        val enqueued = workInfos.single { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(NetworkType.CONNECTED, enqueued.constraints.requiredNetworkType)
        assertTrue(enqueued.constraints.requiresBatteryNotLow())
        assertTrue(enqueued.tags.contains(FatigueWorkScheduler.TAG_FATIGUE_WORK))
        assertTrue(enqueued.tags.contains(FatigueWorkScheduler.TAG_REMOTE_SYNC))
    }

    @Test
    fun enqueuePeriodic_registersUniquePeriodicWorkWithCorrectPeriodicity() {
        FatigueWorkScheduler.enqueuePeriodic(
            context,
            FatigueWorkMode.LOCAL_DEMO,
            intervalMinutes = 360L,
            flexMinutes = 30L,
        )

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_PERIODIC_WORK)
            .get()
        val enqueued = workInfos.single { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(NetworkType.NOT_REQUIRED, enqueued.constraints.requiredNetworkType)
        val periodicity = enqueued.periodicityInfo
        assertNotNull(periodicity)
        assertEquals(TimeUnit.MINUTES.toMillis(360L), periodicity!!.repeatIntervalMillis)
        assertEquals(TimeUnit.MINUTES.toMillis(30L), periodicity.flexIntervalMillis)
        assertTrue(enqueued.tags.contains(FatigueWorkScheduler.TAG_LOCAL_DEMO))
    }

    @Test
    fun scheduleForCurrentMode_picksLocalWhenDemoEnabledAndRemoteOtherwise() = runBlocking {
        preferencesStore.setDemoModeEnabled(true)
        FatigueWorkScheduler.scheduleForCurrentMode(
            context = context,
            appPreferencesStore = preferencesStore,
            periodic = true,
        )
        var infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_PERIODIC_WORK)
            .get()
        var enqueued = infos.last { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(NetworkType.NOT_REQUIRED, enqueued.constraints.requiredNetworkType)
        assertTrue(enqueued.tags.contains(FatigueWorkScheduler.TAG_LOCAL_DEMO))
        assertNotNull(enqueued.periodicityInfo)

        preferencesStore.setDemoModeEnabled(false)
        FatigueWorkScheduler.scheduleForCurrentMode(
            context = context,
            appPreferencesStore = preferencesStore,
            periodic = true,
        )
        infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_PERIODIC_WORK)
            .get()
        enqueued = infos.last { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(NetworkType.CONNECTED, enqueued.constraints.requiredNetworkType)
        assertTrue(enqueued.tags.contains(FatigueWorkScheduler.TAG_REMOTE_SYNC))

        // Tek seferlik mod: uzak tercihle CONNECTED istek kuyruğa girer.
        FatigueWorkScheduler.scheduleForCurrentMode(
            context = context,
            appPreferencesStore = preferencesStore,
            periodic = false,
        )
        val oneTime = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_ONE_TIME_WORK)
            .get()
            .single { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(NetworkType.CONNECTED, oneTime.constraints.requiredNetworkType)
    }

    @Test
    fun cancelAll_cancelsBothUniqueWorkChains() {
        FatigueWorkScheduler.enqueueOneTime(context, FatigueWorkMode.REMOTE_SYNC)
        FatigueWorkScheduler.enqueuePeriodic(context, FatigueWorkMode.LOCAL_DEMO)
        FatigueWorkScheduler.cancelAll(context)

        val manager = WorkManager.getInstance(context)
        val oneTime = manager.getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_ONE_TIME_WORK).get()
        val periodic = manager.getWorkInfosForUniqueWork(FatigueWorkScheduler.UNIQUE_PERIODIC_WORK).get()
        assertTrue(oneTime.isNotEmpty())
        assertTrue(periodic.isNotEmpty())
        assertTrue(oneTime.none { it.state == WorkInfo.State.ENQUEUED })
        assertTrue(periodic.none { it.state == WorkInfo.State.ENQUEUED })
    }
}

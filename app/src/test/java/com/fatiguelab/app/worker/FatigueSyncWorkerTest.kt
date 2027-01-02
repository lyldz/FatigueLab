package com.fatiguelab.app.worker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.fatiguelab.app.data.repository.SyncFailureReason
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.engine.MuscleGroups
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FatigueSyncWorkerTest {

    private val now = 1_800_000_000_000L
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        FatigueSyncWorker.runnerFactory = null
    }

    private fun demoRunner(
        prefs: AppPreferences = AppPreferences(demoModeEnabled = true),
        remote: FakeWorkoutRepository = FakeWorkoutRepository(syncHandler = { error("ağ çağrılmamalı") }),
    ): FatigueRefreshRunner {
        val session = testSessionEntity(id = 1, dateEpochMillis = now, isDemoData = true)
        val sets = listOf(
            testSetEntity(
                sessionId = 1,
                exerciseName = "Bench Press",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                timestampEpochMillis = now,
            ),
        )
        val demo = FakeWorkoutRepository(sessions = listOf(session), setsBySession = mapOf(1L to sets))
        return FatigueRefreshRunner(
            demoRepository = demo,
            remoteRepository = remote,
            readPreferences = { prefs },
            snapshotCache = FakeSnapshotCache(),
            clock = { now },
        )
    }

    private fun buildWorker(
        runner: FatigueRefreshRunner,
        mode: FatigueWorkMode? = null,
        runAttemptCount: Int = 0,
    ): FatigueSyncWorker {
        FatigueSyncWorker.runnerFactory = { runner }
        val builder = TestListenableWorkerBuilder<FatigueSyncWorker>(context)
            .setRunAttemptCount(runAttemptCount)
        if (mode != null) {
            builder.setInputData(workDataOf(FatigueSyncWorker.KEY_WORK_MODE to mode.name))
        }
        return builder.build()
    }

    @Test
    fun doWork_success_writesOutcomeDataForLocalDemo() = runBlocking {
        val remote = FakeWorkoutRepository(syncHandler = { error("ağ çağrılmamalı") })
        val worker = buildWorker(demoRunner(remote = remote), FatigueWorkMode.LOCAL_DEMO)

        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Success)
        val data = result.outputData
        assertEquals(RefreshPath.DEMO_LOCAL.name, data.getString(FatigueSyncWorker.OUTPUT_PATH))
        assertFalse(data.getBoolean(FatigueSyncWorker.OUTPUT_USED_NETWORK, true))
        assertEquals(1, data.getInt(FatigueSyncWorker.OUTPUT_SESSIONS, 0))
        assertEquals(1, data.getInt(FatigueSyncWorker.OUTPUT_SETS, 0))
        assertEquals(now, data.getLong(FatigueSyncWorker.OUTPUT_COMPUTED_AT, 0L))
        assertEquals(MuscleGroups.CHEST, data.getString(FatigueSyncWorker.OUTPUT_HOTTEST_MUSCLE))
        assertEquals(
            34.295f,
            data.getFloat(FatigueSyncWorker.OUTPUT_HOTTEST_FATIGUE_PERCENT, 0f),
            0.01f,
        )
        assertTrue(data.getBoolean(FatigueSyncWorker.OUTPUT_SYNC_SUCCESS, false))
        assertNull(data.getString(FatigueSyncWorker.OUTPUT_SYNC_REASON))
        assertNull(data.getString(FatigueSyncWorker.OUTPUT_MESSAGE))
        assertEquals(0, remote.syncCalls)
    }

    @Test
    fun doWork_remoteSuccess_writesSyncOutcomeData() = runBlocking {
        val session = testSessionEntity(id = 1, dateEpochMillis = now, isDemoData = false)
        val sets = mapOf(
            1L to listOf(
                testSetEntity(sessionId = 1, timestampEpochMillis = now, rpe = 8.0),
            ),
        )
        val remote = FakeWorkoutRepository()
        remote.syncHandler = {
            remote.sessionList = listOf(session)
            remote.setsBySession = sets
            SyncResult.Success(
                syncedAtEpochMillis = now,
                sessionsSynced = 1,
                setsSynced = 1,
                isDemoData = false,
            )
        }
        val runner = FatigueRefreshRunner(
            demoRepository = FakeWorkoutRepository(),
            remoteRepository = remote,
            readPreferences = { AppPreferences(demoModeEnabled = false) },
            snapshotCache = FakeSnapshotCache(),
            clock = { now },
        )
        val worker = buildWorker(runner, FatigueWorkMode.REMOTE_SYNC)

        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Success)
        val data = result.outputData
        assertEquals(RefreshPath.REMOTE_SYNC.name, data.getString(FatigueSyncWorker.OUTPUT_PATH))
        assertTrue(data.getBoolean(FatigueSyncWorker.OUTPUT_USED_NETWORK, false))
        assertTrue(data.getBoolean(FatigueSyncWorker.OUTPUT_SYNC_SUCCESS, false))
        assertEquals(1, data.getInt(FatigueSyncWorker.OUTPUT_SESSIONS, 0))
        assertEquals(1, remote.syncCalls)
    }

    @Test
    fun doWork_notConfigured_writesLocalOnlyWithSyncReason() = runBlocking {
        val remote = FakeWorkoutRepository()
        remote.syncHandler = {
            SyncResult.Failure(SyncFailureReason.NOT_CONFIGURED, "API anahtarı ayarlanmamış")
        }
        val runner = FatigueRefreshRunner(
            demoRepository = FakeWorkoutRepository(),
            remoteRepository = remote,
            readPreferences = { AppPreferences(demoModeEnabled = false) },
            snapshotCache = FakeSnapshotCache(),
            clock = { now },
        )
        val worker = buildWorker(runner, FatigueWorkMode.REMOTE_SYNC)

        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Success)
        val data = result.outputData
        assertEquals(RefreshPath.LOCAL_ONLY.name, data.getString(FatigueSyncWorker.OUTPUT_PATH))
        assertFalse(data.getBoolean(FatigueSyncWorker.OUTPUT_USED_NETWORK, true))
        assertFalse(data.getBoolean(FatigueSyncWorker.OUTPUT_SYNC_SUCCESS, true))
        assertEquals(
            SyncFailureReason.NOT_CONFIGURED.name,
            data.getString(FatigueSyncWorker.OUTPUT_SYNC_REASON),
        )
        assertEquals(
            "API anahtarı ayarlanmamış",
            data.getString(FatigueSyncWorker.OUTPUT_MESSAGE),
        )
    }

    @Test
    fun doWork_withoutInputMode_fallsBackToAutoPreferences() = runBlocking {
        val remote = FakeWorkoutRepository(syncHandler = { error("demo tercihi açıkken ağ çağrılmamalı") })
        val worker = buildWorker(demoRunner(remote = remote), mode = null)

        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(
            RefreshPath.DEMO_LOCAL.name,
            result.outputData.getString(FatigueSyncWorker.OUTPUT_PATH),
        )
        assertEquals(0, remote.syncCalls)
    }

    @Test
    fun doWork_permanentFailure_returnsFailureWithReason() = runBlocking {
        val remote = FakeWorkoutRepository()
        remote.syncHandler = {
            SyncResult.Failure(SyncFailureReason.UNAUTHORIZED, "anahtar geçersiz")
        }
        val runner = FatigueRefreshRunner(
            demoRepository = FakeWorkoutRepository(),
            remoteRepository = remote,
            readPreferences = { AppPreferences(demoModeEnabled = false) },
            clock = { now },
        )
        val worker = buildWorker(runner, FatigueWorkMode.REMOTE_SYNC)

        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Failure)
        val data = result.outputData
        assertEquals(FatigueSyncWorker.KEY_REASON, "reason")
        assertEquals("UNAUTHORIZED", data.getString(FatigueSyncWorker.KEY_REASON))
        assertEquals("anahtar geçersiz", data.getString(FatigueSyncWorker.KEY_ERROR))
    }

    @Test
    fun doWork_retryableFailure_retriesUntilMaxAttemptsThenFails() = runBlocking {
        val remote = FakeWorkoutRepository()
        remote.syncHandler = {
            SyncResult.Failure(SyncFailureReason.NETWORK_ERROR, "ağ yok")
        }
        val runner = FatigueRefreshRunner(
            demoRepository = FakeWorkoutRepository(),
            remoteRepository = remote,
            readPreferences = { AppPreferences(demoModeEnabled = false) },
            clock = { now },
        )

        val firstAttempt = buildWorker(runner, FatigueWorkMode.REMOTE_SYNC, runAttemptCount = 0)
        val retryResult = firstAttempt.doWork()
        assertTrue(retryResult is ListenableWorker.Result.Retry)

        val exhausted = buildWorker(
            runner,
            FatigueWorkMode.REMOTE_SYNC,
            runAttemptCount = FatigueSyncWorker.MAX_RETRY_ATTEMPTS,
        )
        val failureResult = exhausted.doWork()
        assertTrue(failureResult is ListenableWorker.Result.Failure)
        assertEquals(
            SyncFailureReason.NETWORK_ERROR.name,
            failureResult.outputData.getString(FatigueSyncWorker.KEY_REASON),
        )
        assertEquals(
            "ağ yok",
            failureResult.outputData.getString(FatigueSyncWorker.KEY_ERROR),
        )
    }

    @Test
    fun doWork_usesInjectedRunnerFactoryPerInvocation() = runBlocking {
        var factoryCalls = 0
        val baseRunner = demoRunner()
        FatigueSyncWorker.runnerFactory = {
            factoryCalls++
            baseRunner
        }
        val worker = TestListenableWorkerBuilder<FatigueSyncWorker>(context).build()
        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(1, factoryCalls)
    }
}

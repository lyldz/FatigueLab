package com.fatiguelab.app.worker

import com.fatiguelab.app.data.repository.SyncFailureReason
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.data.security.AppPreferences
import com.fatiguelab.app.domain.engine.MuscleGroups
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FatigueRefreshRunnerTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 1_800_000_000_000L

    private fun demoFixtures(): Pair<List<com.fatiguelab.app.data.local.WorkoutSessionEntity>, Map<Long, List<com.fatiguelab.app.data.local.CompletedSetEntity>>> {
        val session = testSessionEntity(id = 1, dateEpochMillis = now, isDemoData = true)
        val sets = listOf(
            testSetEntity(sessionId = 1, exerciseName = "Bench Press", weightKg = 100.0, reps = 5, rpe = 8.0, timestampEpochMillis = now),
        )
        return listOf(session) to mapOf(1L to sets)
    }

    private fun runner(
        demo: FakeWorkoutRepository,
        remote: FakeWorkoutRepository,
        prefs: AppPreferences,
        cache: FakeSnapshotCache? = FakeSnapshotCache(),
        clock: () -> Long = { now },
    ) = FatigueRefreshRunner(
        demoRepository = demo,
        remoteRepository = remote,
        readPreferences = { prefs },
        snapshotCache = cache,
        clock = clock,
    )

    @Test
    fun demoMode_recomputesLocalDataAndNeverCallsRemote() = runBlocking {
        val (sessions, sets) = demoFixtures()
        val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = sets)
        val remote = FakeWorkoutRepository(
            syncHandler = { error("Demo modunda uzak depolar çağrılmamalı") },
        )
        val cache = FakeSnapshotCache()
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = true), cache)

        val result = runner.execute(RefreshMode.AUTO)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(RefreshPath.DEMO_LOCAL, outcome.path)
        assertFalse(outcome.usedNetwork)
        assertNull(outcome.syncResult)
        assertEquals(1, outcome.sessionCount)
        assertEquals(1, outcome.setCount)
        assertNull(outcome.message)
        assertEquals(0, remote.syncCalls)
        assertEquals(0, remote.getSessionsCalls)
        assertEquals(0, demo.seedCalls)
        assertEquals(1, demo.getSessionsCalls)
        assertEquals(1, demo.getSetsForSessionCalls)
        assertEquals(listOf(1L), demo.requestedSetSessionIds)

        val chest = outcome.snapshot.forMuscle(MuscleGroups.CHEST)!!
        assertEquals(0.42, chest.activeStimulus, 1e-9)
        assertEquals(34.295f, chest.fatiguePercent, 0.01f)
        assertEquals(1, cache.saved.size)
        assertEquals(outcome.snapshot, cache.saved.single().first)
        assertEquals(now, cache.saved.single().second)
        assertEquals(now, outcome.snapshot.computedAtEpochMillis)
    }

    @Test
    fun demoPreferenceOverridesEvenRemoteRequest() = runBlocking {
        val (sessions, sets) = demoFixtures()
        val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = sets)
        val remote = FakeWorkoutRepository(syncHandler = { error("Ağ çağrılmamalı") })
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = true))

        val result = runner.execute(RefreshMode.REMOTE)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(RefreshPath.DEMO_LOCAL, outcome.path)
        assertFalse(outcome.usedNetwork)
        assertEquals(0, remote.syncCalls)
    }

    @Test
    fun demoMode_emptyDemoDataSeedsLocallyWithoutNetwork() = runBlocking {
        val (seededSessions, seededSets) = demoFixtures()
        val demo = FakeWorkoutRepository()
        demo.seedHandler = {
            demo.sessionList = seededSessions
            demo.setsBySession = seededSets
            SyncResult.Success(
                syncedAtEpochMillis = now,
                sessionsSynced = 1,
                setsSynced = 1,
                isDemoData = true,
            )
        }
        val remote = FakeWorkoutRepository(syncHandler = { error("Ağ çağrılmamalı") })
        val cache = FakeSnapshotCache()
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = true), cache)

        val result = runner.execute(RefreshMode.DEMO)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(RefreshPath.DEMO_LOCAL, outcome.path)
        assertFalse(outcome.usedNetwork)
        assertTrue(outcome.syncResult is SyncResult.Success)
        assertEquals(1, demo.seedCalls)
        assertEquals(1, outcome.sessionCount)
        assertEquals(1, outcome.setCount)
        assertEquals(0, remote.syncCalls)
        assertEquals(1, cache.saved.size)
        assertEquals(34.295f, outcome.snapshot.forMuscle(MuscleGroups.CHEST)!!.fatiguePercent, 0.01f)
    }

    @Test
    fun demoMode_seedFailureIsPermanentAndDoesNotCache() = runBlocking {
        val demo = FakeWorkoutRepository()
        demo.seedHandler = {
            SyncResult.Failure(SyncFailureReason.PARSE_ERROR, "demo seed bozuk")
        }
        val remote = FakeWorkoutRepository(syncHandler = { error("Ağ çağrılmamalı") })
        val cache = FakeSnapshotCache()
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = true), cache)

        val result = runner.execute(RefreshMode.DEMO)
        assertTrue(result is FatigueRefreshResult.PermanentFailure)
        val failure = result as FatigueRefreshResult.PermanentFailure
        assertEquals("DEMO_SEED_FAILED", failure.reason)
        assertEquals("demo seed bozuk", failure.message)
        assertTrue(cache.saved.isEmpty())
        assertEquals(0, remote.syncCalls)
    }

    @Test
    fun remoteMode_successSyncsThenComputesAndCachesSnapshot() = runBlocking {
        val (syncedSessions, syncedSets) = demoFixtures()
        val demo = FakeWorkoutRepository(syncHandler = { error("Uzak modda demo çağrılmamalı") })
        val remote = FakeWorkoutRepository()
        remote.syncHandler = {
            remote.sessionList = syncedSessions.map { it.copy(isDemoData = false) }
            remote.setsBySession = syncedSets
            SyncResult.Success(
                syncedAtEpochMillis = now,
                sessionsSynced = 1,
                setsSynced = 1,
                isDemoData = false,
            )
        }
        val cache = FakeSnapshotCache()
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = false), cache)

        val result = runner.execute(RefreshMode.AUTO)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(RefreshPath.REMOTE_SYNC, outcome.path)
        assertTrue(outcome.usedNetwork)
        assertTrue(outcome.syncResult is SyncResult.Success)
        assertEquals(1, remote.syncCalls)
        assertEquals(0, demo.getSessionsCalls)
        assertEquals(0, demo.seedCalls)
        assertEquals(1, outcome.sessionCount)
        assertEquals(1, outcome.setCount)
        assertEquals(1, cache.saved.size)
        assertEquals(34.295f, outcome.snapshot.forMuscle(MuscleGroups.CHEST)!!.fatiguePercent, 0.01f)
    }

    @Test
    fun remoteMode_notConfigured_recomputesLocalWithoutNetworkAndSucceeds() = runBlocking {
        val (existingSessions, existingSets) = demoFixtures()
        val remote = FakeWorkoutRepository(
            sessions = existingSessions,
            setsBySession = existingSets,
        )
        remote.syncHandler = {
            SyncResult.Failure(
                reason = SyncFailureReason.NOT_CONFIGURED,
                message = "API anahtarı yok",
            )
        }
        val demo = FakeWorkoutRepository(syncHandler = { error("Demo çağrılmamalı") })
        val cache = FakeSnapshotCache()
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = false), cache)

        val result = runner.execute(RefreshMode.AUTO)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(RefreshPath.LOCAL_ONLY, outcome.path)
        assertFalse(outcome.usedNetwork)
        val sync = outcome.syncResult
        assertTrue(sync is SyncResult.Failure)
        assertEquals(SyncFailureReason.NOT_CONFIGURED, (sync as SyncResult.Failure).reason)
        assertEquals("API anahtarı yok", outcome.message)
        assertEquals(1, remote.syncCalls)
        assertEquals(1, remote.getSessionsCalls)
        assertEquals(1, outcome.sessionCount)
        assertEquals(1, cache.saved.size)
        assertEquals(34.295f, outcome.snapshot.forMuscle(MuscleGroups.CHEST)!!.fatiguePercent, 0.01f)
    }

    @Test
    fun remoteMode_notConfiguredWithNoLocalData_returnsZeroSnapshot() = runBlocking {
        val remote = FakeWorkoutRepository()
        remote.syncHandler = {
            SyncResult.Failure(SyncFailureReason.NOT_CONFIGURED, "anahtar yok")
        }
        val runner = runner(
            FakeWorkoutRepository(),
            remote,
            AppPreferences(demoModeEnabled = false),
        )
        val result = runner.execute(RefreshMode.REMOTE)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(RefreshPath.LOCAL_ONLY, outcome.path)
        assertEquals(0, outcome.sessionCount)
        assertEquals(0, outcome.setCount)
        assertTrue(outcome.snapshot.muscles.values.all { it.fatigue == 0f && it.recovered })
    }

    @Test
    fun remoteMode_transientFailuresAreRetryableAndLeaveCacheUntouched() = runBlocking {
        for (reason in listOf(SyncFailureReason.RATE_LIMITED, SyncFailureReason.NETWORK_ERROR)) {
            val remote = FakeWorkoutRepository()
            remote.syncHandler = {
                SyncResult.Failure(reason, "geçici hata $reason", retryAfterSeconds = 30L)
            }
            val cache = FakeSnapshotCache()
            val runner = runner(
                FakeWorkoutRepository(),
                remote,
                AppPreferences(demoModeEnabled = false),
                cache,
            )
            val result = runner.execute(RefreshMode.AUTO)
            assertTrue("$reason retryable olmalı", result is FatigueRefreshResult.RetryableFailure)
            val failure = result as FatigueRefreshResult.RetryableFailure
            assertEquals(reason.name, failure.reason)
            assertEquals("geçici hata $reason", failure.message)
            assertTrue(cache.saved.isEmpty())
            assertEquals(1, remote.syncCalls)
            assertEquals(0, remote.getSessionsCalls)
        }
    }

    @Test
    fun remoteMode_permanentFailuresAreNotRetried() = runBlocking {
        val reasons = listOf(
            SyncFailureReason.UNAUTHORIZED,
            SyncFailureReason.PARSE_ERROR,
            SyncFailureReason.HTTP_ERROR,
            SyncFailureReason.UNKNOWN,
        )
        for (reason in reasons) {
            val remote = FakeWorkoutRepository()
            remote.syncHandler = { SyncResult.Failure(reason, "kalıcı hata $reason") }
            val cache = FakeSnapshotCache()
            val runner = runner(
                FakeWorkoutRepository(),
                remote,
                AppPreferences(demoModeEnabled = false),
                cache,
            )
            val result = runner.execute(RefreshMode.REMOTE)
            assertTrue("$reason permanent olmalı", result is FatigueRefreshResult.PermanentFailure)
            val failure = result as FatigueRefreshResult.PermanentFailure
            assertEquals(reason.name, failure.reason)
            assertEquals("kalıcı hata $reason", failure.message)
            assertTrue(cache.saved.isEmpty())
            assertEquals(0, remote.getSessionsCalls)
        }
    }

    @Test
    fun recoverySpeedMultiplierFromPreferencesIsForwardedToFatigueEngine() = runBlocking {
        val (sessions, sets) = demoFixtures()
        val setsYesterday = sets.mapValues { (_, list) -> list.map { it.copy(timestampEpochMillis = now - 24L * 60L * 60L * 1000L) } }

        suspend fun runWith(multiplier: Float): Pair<Float, FatigueRefreshOutcome> {
            val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = setsYesterday)
            val cache = FakeSnapshotCache()
            val runner = runner(
                demo,
                FakeWorkoutRepository(),
                AppPreferences(demoModeEnabled = true, recoverySpeedMultiplier = multiplier),
                cache,
            )
            val result = runner.execute(RefreshMode.DEMO)
            val outcome = (result as FatigueRefreshResult.Success).outcome
            assertEquals(multiplier, outcome.snapshot.recoverySpeedMultiplier, 1e-6f)
            assertEquals(outcome.snapshot, cache.saved.single().first)
            return outcome.snapshot.forMuscle(MuscleGroups.CHEST)!!.fatigue to outcome
        }

        val (slowFatigue, _) = runWith(0.8f)
        val (normalFatigue, _) = runWith(1.0f)
        val (fastFatigue, _) = runWith(1.2f)
        assertTrue("0.8 daha yavaş toparlanma -> daha yüksek yorgunluk", slowFatigue > normalFatigue)
        assertTrue("1.2 daha hızlı toparlanma -> daha düşük yorgunluk", normalFatigue > fastFatigue)
    }

    @Test
    fun runnerWorksWithoutSnapshotCache() = runBlocking {
        val (sessions, sets) = demoFixtures()
        val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = sets)
        val runner = FatigueRefreshRunner(
            demoRepository = demo,
            remoteRepository = FakeWorkoutRepository(),
            readPreferences = { AppPreferences(demoModeEnabled = true) },
            snapshotCache = null,
            clock = { now },
        )
        val result = runner.execute()
        assertTrue(result is FatigueRefreshResult.Success)
        assertNotNull((result as FatigueRefreshResult.Success).outcome.snapshot.hottestMuscle)
    }

    @Test
    fun remoteMode_withoutDemoFlagButWithDemoPreferenceInMutation_usesLocalPath() = runBlocking {
        // AUTO modunda tercih demo modunu açarsa ağ isteği yapılmaz.
        val (sessions, sets) = demoFixtures()
        val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = sets)
        val remote = FakeWorkoutRepository(syncHandler = { error("ağ çağrılmamalı") })
        val runner = runner(demo, remote, AppPreferences(demoModeEnabled = true))
        val result = runner.execute(RefreshMode.AUTO)
        assertTrue(result is FatigueRefreshResult.Success)
        assertEquals(RefreshPath.DEMO_LOCAL, (result as FatigueRefreshResult.Success).outcome.path)
        assertEquals(0, remote.syncCalls)
    }

    @Test
    fun snapshotPublisher_receivesComputedSnapshotForDemoLocalPath() = runBlocking {
        val (sessions, sets) = demoFixtures()
        val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = sets)
        val published = mutableListOf<Pair<com.fatiguelab.app.domain.engine.FatigueSnapshot, Long>>()
        val runner = FatigueRefreshRunner(
            demoRepository = demo,
            remoteRepository = FakeWorkoutRepository(),
            readPreferences = { AppPreferences(demoModeEnabled = true) },
            snapshotCache = FakeSnapshotCache(),
            snapshotPublisher = { snapshot, savedAt -> published.add(snapshot to savedAt) },
            clock = { now },
        )

        val result = runner.execute(RefreshMode.DEMO)
        assertTrue(result is FatigueRefreshResult.Success)
        val outcome = (result as FatigueRefreshResult.Success).outcome
        assertEquals(1, published.size)
        assertEquals(outcome.snapshot, published.single().first)
        assertEquals(now, published.single().second)
    }

    @Test
    fun snapshotPublisher_receivesComputedSnapshotForRemoteSuccessAndLocalOnly() = runBlocking {
        // Uzak başarı
        val session = testSessionEntity(id = 1, dateEpochMillis = now, isDemoData = false)
        val remote = FakeWorkoutRepository(sessions = listOf(session), setsBySession = mapOf(1L to demoFixtures().second.getValue(1L)))
        remote.syncHandler = {
            SyncResult.Success(
                syncedAtEpochMillis = now,
                sessionsSynced = 1,
                setsSynced = 1,
                isDemoData = false,
            )
        }
        var remotePublishes = 0
        val remoteRunner = FatigueRefreshRunner(
            demoRepository = FakeWorkoutRepository(),
            remoteRepository = remote,
            readPreferences = { AppPreferences(demoModeEnabled = false) },
            snapshotPublisher = { _, _ -> remotePublishes++ },
            clock = { now },
        )
        assertTrue(remoteRunner.execute(RefreshMode.REMOTE) is FatigueRefreshResult.Success)
        assertEquals(1, remotePublishes)

        // Token yok (NOT_CONFIGURED) → LOCAL_ONLY yolu
        val localRemote = FakeWorkoutRepository(sessions = listOf(session), setsBySession = mapOf(1L to demoFixtures().second.getValue(1L)))
        localRemote.syncHandler = {
            SyncResult.Failure(SyncFailureReason.NOT_CONFIGURED, "API anahtarı ayarlanmamış")
        }
        var localPublishes = 0
        val localRunner = FatigueRefreshRunner(
            demoRepository = FakeWorkoutRepository(),
            remoteRepository = localRemote,
            readPreferences = { AppPreferences(demoModeEnabled = false) },
            snapshotPublisher = { _, _ -> localPublishes++ },
            clock = { now },
        )
        assertTrue(localRunner.execute(RefreshMode.REMOTE) is FatigueRefreshResult.Success)
        assertEquals(1, localPublishes)
    }

    @Test
    fun snapshotPublisherFailure_doesNotBreakRefreshOrCacheSave() = runBlocking {
        val (sessions, sets) = demoFixtures()
        val demo = FakeWorkoutRepository(sessions = sessions, setsBySession = sets)
        val cache = FakeSnapshotCache()
        val runner = FatigueRefreshRunner(
            demoRepository = demo,
            remoteRepository = FakeWorkoutRepository(),
            readPreferences = { AppPreferences(demoModeEnabled = true) },
            snapshotCache = cache,
            snapshotPublisher = { _, _ -> throw IllegalStateException("widget hatası") },
            clock = { now },
        )

        val result = runner.execute(RefreshMode.DEMO)
        assertTrue(result is FatigueRefreshResult.Success)
        assertEquals(1, cache.saved.size)
        assertEquals(RefreshPath.DEMO_LOCAL, (result as FatigueRefreshResult.Success).outcome.path)
    }
}

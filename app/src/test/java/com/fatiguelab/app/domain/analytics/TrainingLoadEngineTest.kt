package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.domain.engine.EffortEngine
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingLoadEngineTest {

    private val engine = TrainingLoadEngine()
    private val effortEngine = EffortEngine()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 1_800_000_000_000L
    private val endDay = OverviewEngine.utcDayIndex(now)

    private fun atDay(daysAgo: Long): Long = (endDay - daysAgo) * day + 12 * 3_600_000L

    private fun session(id: Long, daysAgo: Long, sets: Int = 4) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = atDay(daysAgo),
        sets = List(sets) { index ->
            TrainingSetInput(
                exerciseName = "Bench Press",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                setOrder = index,
                muscleGroup = MuscleGroups.CHEST,
            )
        },
    )

    private fun sessions() = listOf(
        session(id = 1L, daysAgo = 0L, sets = 4),
        session(id = 2L, daysAgo = 3L, sets = 3),
        session(id = 3L, daysAgo = 10L, sets = 5),
        session(id = 4L, daysAgo = 40L, sets = 2),
        session(id = 5L, daysAgo = 100L, sets = 1),
    )

    @Test
    fun sevenDayWindow_dailyAndWeeklyTotalsMatchEffortEngine() {
        val input = sessions()
        val expected = effortEngine.scoreAll(input).results
            .filter { OverviewEngine.utcDayIndex(it.dateEpochMillis) >= endDay - 6 }
        val summary = engine.build(input, now, TrainingLoadWindow.DAYS_7)

        assertEquals(2, summary.sessionCount)
        assertTrue(summary.hasData)
        assertEquals(expected.sumOf { it.load ?: 0 }, summary.totalLoad)
        assertEquals(7, summary.daily.size)
        assertEquals(1, summary.weekly.size)
        assertEquals(summary.totalLoad, summary.daily.sumOf { it.load })
        assertEquals(summary.totalLoad, summary.weekly.sumOf { it.load })
        assertEquals(summary.sessionCount, summary.daily.sumOf { it.sessionCount })
        assertEquals(summary.totalLoad.toDouble(), summary.averageWeeklyLoad, 1e-9)
        assertNotNull(summary.averageIntensityCr10)
        assertTrue(summary.averageIntensityCr10!! in 1.0..10.0)
        assertNotNull(summary.averageLoadPerSession)
        assertEquals(summary.sessions.size, summary.sessionCount)
        assertTrue(summary.sessions.zipWithNext().all { (a, b) -> a.dateEpochMillis >= b.dateEpochMillis })
    }

    @Test
    fun twentyEightAndEightyFourDayWindows_includeExpectedSessionsAndBuckets() {
        val input = sessions()
        val expected28 = effortEngine.scoreAll(input).results
            .filter { OverviewEngine.utcDayIndex(it.dateEpochMillis) >= endDay - 27 }
        val summary28 = engine.build(input, now, TrainingLoadWindow.DAYS_28)
        assertEquals(3, summary28.sessionCount)
        assertEquals(expected28.sumOf { it.load ?: 0 }, summary28.totalLoad)
        assertEquals(28, summary28.daily.size)
        assertEquals(4, summary28.weekly.size)
        assertEquals(summary28.totalLoad, summary28.daily.sumOf { it.load })
        assertEquals(summary28.totalLoad, summary28.weekly.sumOf { it.load })
        assertEquals(summary28.totalLoad.toDouble() / 4.0, summary28.averageWeeklyLoad, 0.01)
        assertEquals(summary28.totalLoad.toDouble() / 28.0, summary28.averageDailyLoad, 0.01)

        val summary84 = engine.build(input, now, TrainingLoadWindow.DAYS_84)
        assertEquals(4, summary84.sessionCount)
        assertEquals(84, summary84.daily.size)
        assertEquals(12, summary84.weekly.size)
        assertEquals(summary84.totalLoad, summary84.daily.sumOf { it.load })
        assertEquals(summary84.totalLoad, summary84.weekly.sumOf { it.load })
    }

    @Test
    fun emptySessions_produceZeroSummaryAndNoNaN() {
        val summary = engine.build(emptyList(), now, TrainingLoadWindow.DAYS_28)
        assertFalse(summary.hasData)
        assertEquals(0, summary.sessionCount)
        assertEquals(0, summary.totalLoad)
        assertEquals(0.0, summary.totalMinutes, 1e-9)
        assertEquals(null, summary.averageIntensityCr10)
        assertEquals(null, summary.averageLoadPerSession)
        assertEquals(0.0, summary.averageDailyLoad, 1e-9)
        assertEquals(0.0, summary.averageWeeklyLoad, 1e-9)
        assertEquals(28, summary.daily.size)
        assertTrue(summary.daily.all { it.load == 0 && it.averageIntensityCr10 == null })
    }

    @Test
    fun nanAndZeroLoads_doNotProduceNaNOrCrash() {
        val corrupt = listOf(
            TrainingSessionInput(
                sessionId = 1L,
                dateEpochMillis = atDay(0L),
                sets = listOf(
                    TrainingSetInput(
                        exerciseName = "Bench Press",
                        weightKg = Double.NaN,
                        reps = 5,
                        rpe = Double.NaN,
                    ),
                    TrainingSetInput(
                        exerciseName = "Squat",
                        weightKg = 0.0,
                        reps = 0,
                        rpe = 0.0,
                    ),
                ),
            ),
        )
        val summary = engine.build(corrupt, now, TrainingLoadWindow.DAYS_7)
        assertFalse(summary.totalLoad < 0)
        assertTrue(summary.totalMinutes.isFinite())
        assertTrue(summary.averageDailyLoad.isFinite())
        assertTrue(summary.averageWeeklyLoad.isFinite())
        summary.averageIntensityCr10?.let { assertTrue(it.isFinite()) }
        summary.averageLoadPerSession?.let { assertTrue(it.isFinite()) }
        assertTrue(summary.daily.all { it.load >= 0 && (it.averageIntensityCr10 == null || it.averageIntensityCr10.isFinite()) })
        assertTrue(summary.weekly.all { it.load >= 0 && it.minutes.isFinite() })
    }
}

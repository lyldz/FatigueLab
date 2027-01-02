package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodCompareEngineTest {

    private val engine = PeriodCompareEngine()
    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L

    private fun atDay(dayIndex: Long): Long = dayIndex * day + 12L * 3_600_000L

    private fun session(id: Long, dayIndex: Long, setCount: Int) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = atDay(dayIndex),
        sets = List(setCount) { index ->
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
        session(id = 1L, dayIndex = 38L, setCount = 2), // son 7 gün: 1000 kg, 2 set
        session(id = 2L, dayIndex = 30L, setCount = 1), // önceki 7 gün: 500 kg, 1 set
    )

    @Test
    fun compareQuick_sevenDays_comparesWithPreviousAdjacentPeriod() {
        val comparison = engine.compareQuick(sessions(), now, days = 7)

        val currentRange = engine.rangeForDays(now, 7)
        val expectedEnd = 40L * day + day - 1L
        assertEquals(34L * day, currentRange.startEpochMillis)
        assertEquals(expectedEnd, currentRange.endEpochMillis)
        assertEquals(currentRange, comparison.currentRange)
        assertEquals(34L * day - 1L, comparison.previousRange.endEpochMillis)
        assertEquals(27L * day, comparison.previousRange.startEpochMillis)
        assertEquals(
            "Önceki dönem aynı uzunlukta olmalı",
            currentRange.endEpochMillis - currentRange.startEpochMillis,
            comparison.previousRange.endEpochMillis - comparison.previousRange.startEpochMillis,
        )

        assertEquals(1000.0, comparison.current.totalVolumeKg, 1e-9)
        assertEquals(2, comparison.current.workingSetCount)
        assertEquals(1, comparison.current.sessionCount)
        assertEquals(1, comparison.current.activeDays)

        assertEquals(500.0, comparison.previous.totalVolumeKg, 1e-9)
        assertEquals(1, comparison.previous.workingSetCount)
        assertEquals(1, comparison.previous.sessionCount)
        assertEquals(1, comparison.previous.activeDays)

        assertEquals(500.0, comparison.volume.delta, 1e-9)
        assertEquals(100.0, comparison.volume.percent, 1e-9)
        assertEquals(1.0, comparison.sets.delta, 1e-9)
        assertEquals(100.0, comparison.sets.percent, 1e-9)
        assertEquals(0.0, comparison.sessions.delta, 1e-9)
        assertEquals(0.0, comparison.activeDays.delta, 1e-9)

        assertTrue(comparison.current.totalEffortScore > 0)
        assertTrue(comparison.previous.totalEffortScore > 0)
        assertEquals(
            (comparison.current.totalEffortScore - comparison.previous.totalEffortScore).toDouble(),
            comparison.effort.delta,
            1e-9,
        )
        assertEquals(
            PersonalRecordEngine.percentageChange(
                comparison.current.totalEffortScore.toDouble(),
                comparison.previous.totalEffortScore.toDouble(),
            ),
            comparison.effort.percent,
            1e-9,
        )
        assertEquals(
            comparison.current.totalReps - comparison.previous.totalReps.toDouble(),
            comparison.reps.delta,
            1e-9,
        )
    }

    @Test
    fun compareQuick_fourteenTwentyEightEightyFour_dayRangesAreContiguousAndCorrect() {
        for (days in listOf(14, 28, 84)) {
            val comparison = engine.compareQuick(sessions(), now, days)
            val range = comparison.currentRange
            assertEquals(
                "Gün sayısı $days olmalı",
                days * day,
                range.endEpochMillis - range.startEpochMillis + 1L,
            )
            assertEquals(range.startEpochMillis - 1L, comparison.previousRange.endEpochMillis)
            assertEquals(
                range.endEpochMillis - range.startEpochMillis,
                comparison.previousRange.endEpochMillis - comparison.previousRange.startEpochMillis,
            )
        }
        // 14 günlük pencere 30. günü de kapsar, önceki dönem boştur.
        val fourteen = engine.compareQuick(sessions(), now, days = 14)
        assertEquals(2, fourteen.current.sessionCount)
        assertEquals(1500.0, fourteen.current.totalVolumeKg, 1e-9)
        assertEquals(0, fourteen.previous.sessionCount)
        assertEquals(1500.0, fourteen.volume.delta, 1e-9)
        assertEquals(100.0, fourteen.volume.percent, 1e-9)

        val eightyFour = engine.compareQuick(sessions(), now, days = 84)
        assertEquals(2, eightyFour.current.sessionCount)
        assertEquals(0, eightyFour.previous.sessionCount)
    }

    @Test
    fun compareRanges_supportsTwoCustomDateRanges() {
        val recent = DateRange(atDay(38L), atDay(38L) + 3_600_000L)
        val older = DateRange(atDay(30L), atDay(30L) + 3_600_000L)

        val recentVsOlder = engine.compareRanges(sessions(), recent, older)
        assertEquals(1000.0, recentVsOlder.current.totalVolumeKg, 1e-9)
        assertEquals(500.0, recentVsOlder.previous.totalVolumeKg, 1e-9)
        assertEquals(500.0, recentVsOlder.volume.delta, 1e-9)
        assertEquals(100.0, recentVsOlder.volume.percent, 1e-9)
        assertEquals(recent, recentVsOlder.currentRange)
        assertEquals(older, recentVsOlder.previousRange)

        val olderVsRecent = engine.compareRanges(sessions(), older, recent)
        assertEquals(-500.0, olderVsRecent.volume.delta, 1e-9)
        assertEquals(-50.0, olderVsRecent.volume.percent, 1e-9)
        assertEquals(1, olderVsRecent.current.sessionCount)
        assertEquals(1, olderVsRecent.previous.sessionCount)
    }

    @Test
    fun compareQuick_emptyHistory_returnsZeroDeltasWithoutNaN() {
        val comparison = engine.compareQuick(emptyList(), now, days = 28)
        assertEquals(0, comparison.current.sessionCount)
        assertEquals(0, comparison.previous.sessionCount)
        assertEquals(0.0, comparison.volume.delta, 1e-9)
        assertEquals(0.0, comparison.volume.percent, 1e-9)
        assertEquals(0.0, comparison.sets.percent, 1e-9)
        assertEquals(0.0, comparison.effort.percent, 1e-9)
        assertEquals(0.0, comparison.activeDays.percent, 1e-9)
        assertEquals(0.0, comparison.reps.percent, 1e-9)
        assertEquals(0.0, comparison.effortLoad.percent, 1e-9)
        assertTrue(comparison.volume.percent.isFinite())
        assertTrue(comparison.effort.percent.isFinite())
    }
}

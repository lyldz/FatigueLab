package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewEngineTest {

    private val engine = OverviewEngine()
    private val day = 24L * 60L * 60L * 1000L
    private val endDay = 40L
    private val now = endDay * day + 20L * 3_600_000L

    private fun atDay(daysAgo: Long, hourOfDay: Int = 12): Long =
        (endDay - daysAgo) * day + hourOfDay * 3_600_000L

    private fun set(
        name: String = "Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        muscleGroup: String? = MuscleGroups.CHEST,
        isWarmup: Boolean = false,
        isCompleted: Boolean = true,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup,
        isCompleted = isCompleted,
        muscleGroup = muscleGroup,
    )

    private fun session(
        id: Long,
        daysAgo: Long,
        sets: List<TrainingSetInput>,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = atDay(daysAgo),
        sets = sets,
    )

    private fun fixtureSessions(): List<TrainingSessionInput> = listOf(
        // Bugün: 2 çalışma seti + 1 ısınma + 1 tamamlanmamış (sayılmamalı)
        session(
            id = 1L,
            daysAgo = 0L,
            sets = listOf(
                set(weightKg = 100.0, reps = 5),
                set(weightKg = 100.0, reps = 5),
                set(weightKg = 60.0, reps = 10, isWarmup = true),
                set(weightKg = 100.0, reps = 5, isCompleted = false),
            ),
        ),
        // 3 gün önce: bacak, 1 set
        session(
            id = 2L,
            daysAgo = 3L,
            sets = listOf(
                set(name = "Squat", weightKg = 100.0, reps = 5, muscleGroup = MuscleGroups.LEGS),
            ),
        ),
        // 10 gün önce: 1 set, 400 kg hacim
        session(
            id = 3L,
            daysAgo = 10L,
            sets = listOf(
                set(name = "Deadlift", weightKg = 200.0, reps = 2, muscleGroup = MuscleGroups.BACK),
            ),
        ),
        // 40 gün önce: 84 gün içinde, 28 gün dışında
        session(
            id = 4L,
            daysAgo = 40L,
            sets = listOf(
                set(name = "Bench Press", weightKg = 50.0, reps = 10),
            ),
        ),
        // 100 gün önce: 84 gün dışında
        session(
            id = 5L,
            daysAgo = 100L,
            sets = listOf(
                set(name = "Bench Press", weightKg = 100.0, reps = 5),
            ),
        ),
    )

    @Test
    fun sevenDayWindow_includesOnlyLastSevenDaysAndBuildsDailyBars() {
        val summary = engine.build(fixtureSessions(), now, OverviewWindow.DAYS_7)

        assertEquals(OverviewWindow.DAYS_7, summary.window)
        assertEquals("Bugün 1000 + 3 gün önce 500", 1500.0, summary.totalVolumeKg, 1e-9)
        assertEquals("Isınma ve tamamlanmamış setler sayılmaz", 3, summary.totalWorkingSets)
        assertEquals(2, summary.totalSessions)
        assertEquals(2, summary.activeDays)
        assertTrue(summary.hasData)

        assertEquals("7 günlük pencerede 7 günlük çubuk", 7, summary.bars.size)
        assertEquals(summary.totalVolumeKg, summary.bars.sumOf { it.volumeKg }, 1e-9)
        assertEquals(summary.totalWorkingSets, summary.bars.sumOf { it.workingSets })
        assertEquals(summary.totalSessions, summary.bars.sumOf { it.sessionCount })
        assertTrue(summary.bars.all { it.label.isNotBlank() && it.startEpochMillis <= it.endEpochMillis })
    }

    @Test
    fun twentyEightDayWindow_aggregatesWeeklyBarsAndIncludesTenDaysAgo() {
        val summary = engine.build(fixtureSessions(), now, OverviewWindow.DAYS_28)

        // 28 gün: bugün 1000 + 3 gün 500 + 10 gün 400 = 1900
        assertEquals(1900.0, summary.totalVolumeKg, 1e-9)
        assertEquals(4, summary.totalWorkingSets)
        assertEquals(3, summary.totalSessions)
        assertEquals(3, summary.activeDays)
        assertEquals("28 gün → 4 haftalık çubuk", 4, summary.bars.size)
        assertEquals(summary.totalVolumeKg, summary.bars.sumOf { it.volumeKg }, 1e-9)
        assertEquals(summary.totalWorkingSets, summary.bars.sumOf { it.workingSets })
        assertEquals(14, summary.calendarStrip.size)
    }

    @Test
    fun eightyFourDayWindow_includesLastEightyFourDaysOnly() {
        val summary = engine.build(fixtureSessions(), now, OverviewWindow.DAYS_84)

        // 84 gün: 1900 + 40 gün önce 500 = 2400; 100 gün önceki 500 dahil değil
        assertEquals(2400.0, summary.totalVolumeKg, 1e-9)
        assertEquals(5, summary.totalWorkingSets)
        assertEquals(4, summary.totalSessions)
        assertEquals(4, summary.activeDays)
        assertEquals("84 gün → 12 haftalık çubuk", 12, summary.bars.size)
        assertEquals(summary.totalVolumeKg, summary.bars.sumOf { it.volumeKg }, 1e-9)
        assertEquals(summary.totalWorkingSets, summary.bars.sumOf { it.workingSets })
    }

    @Test
    fun effortTotalsAndFatiguedMusclesAreComputedFromWorkingSets() {
        val summary = engine.build(fixtureSessions(), now, OverviewWindow.DAYS_28)
        assertTrue(summary.totalEffortScore > 0)
        assertTrue(summary.totalEffortLoad > 0)
        assertNotNull(summary.averageEffortCr10)
        assertTrue(summary.averageEffortCr10!! in 1.0..10.0)
        assertTrue(summary.averageEffortScorePerSession!! > 0.0)

        val chest = summary.mostFatigued.firstOrNull { it.muscleGroup == MuscleGroups.CHEST }
        assertNotNull("Göğüs bugün çalıştığı için yorgun listesinde olmalı", chest)
        assertTrue(chest!!.fatiguePercent > 0f)
        assertEquals(100f - chest.fatiguePercent, chest.recoveryPercent, 0.2f)
        assertEquals("Göğüs", chest.displayNameTr)
        assertEquals(MuscleRegion.CHEST, chest.region)
        assertTrue(summary.mostFatigued.size <= OverviewEngine.MAX_FATIGUED_MUSCLES)
        assertTrue(
            "Yorgun kaslar azalan sırada olmalı",
            summary.mostFatigued.zipWithNext().all { (a, b) -> a.fatiguePercent >= b.fatiguePercent },
        )
    }

    @Test
    fun calendarStrip_marksActiveDaysAndEndsToday() {
        val summary = engine.build(fixtureSessions(), now, OverviewWindow.DAYS_7)
        val strip = summary.calendarStrip
        assertEquals(OverviewEngine.CALENDAR_DAYS, strip.size)
        assertEquals(endDay, strip.last().dayIndex)
        assertTrue(strip.last().active)
        assertEquals(2, strip.last().workingSets)
        assertTrue(strip[strip.lastIndex - 3].active)
        assertEquals(1, strip[strip.lastIndex - 3].workingSets)
        assertFalse(strip[strip.lastIndex - 1].active)
        assertEquals(summary.activeDays, strip.takeLast(7).count { it.active })
        // 7 günlük pencerede 10 gün önceki oturum toplamlara girmez ama 14 günlük
        // takvim şeridinde aktif gün olarak kalmalıdır.
        assertTrue(
            "14 günlük takvim, seçili pencereden bağımsız olmalı",
            strip[strip.lastIndex - 10].active,
        )
        assertEquals(1, strip[strip.lastIndex - 10].workingSets)
        assertEquals("7 günlük pencere 10 gün önceki hacmi toplamaz", 1500.0, summary.totalVolumeKg, 1e-9)
    }

    @Test
    fun emptyAndFutureSessions_produceZeroSummaryWithoutCrashing() {
        val empty = engine.build(emptyList(), now, OverviewWindow.DAYS_7)
        assertFalse(empty.hasData)
        assertEquals(0, empty.activeDays)
        assertEquals(0.0, empty.totalVolumeKg, 1e-9)
        assertEquals(7, empty.bars.size)
        assertEquals(14, empty.calendarStrip.size)
        assertTrue(empty.calendarStrip.none { it.active })
        assertTrue(empty.mostFatigued.isEmpty())
        assertEquals(0, empty.totalEffortScore)

        val future = listOf(
            TrainingSessionInput(
                sessionId = 99L,
                dateEpochMillis = now + day,
                sets = listOf(set()),
            ),
        )
        val futureSummary = engine.build(future, now, OverviewWindow.DAYS_28)
        assertFalse(futureSummary.hasData)
        assertEquals(0, futureSummary.totalWorkingSets)
        assertEquals(0, futureSummary.totalSessions)
    }

    @Test
    fun windowBoundaries_areInclusiveForStartDayAndExclusiveBeforeIt() {
        val onStart = TrainingSessionInput(
            sessionId = 1L,
            dateEpochMillis = atDay(6),
            sets = listOf(set()),
        )
        val beforeStart = TrainingSessionInput(
            sessionId = 2L,
            dateEpochMillis = atDay(7),
            sets = listOf(set()),
        )
        val summary = engine.build(listOf(onStart, beforeStart), now, OverviewWindow.DAYS_7)
        assertEquals(1, summary.totalSessions)
        assertEquals(500.0, summary.totalVolumeKg, 1e-9)
        assertEquals(1, summary.activeDays)
    }
}

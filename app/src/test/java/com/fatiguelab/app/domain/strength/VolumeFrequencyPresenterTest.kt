package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.engine.FrequencyStatus
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.PplCategory
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.engine.VolumeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeFrequencyPresenterTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 40L * day + 12L * 3_600_000L
    private val presenter = VolumeFrequencyPresenter()

    private fun set(
        name: String = "Bench Press",
        muscleGroup: String? = MuscleGroups.CHEST,
        secondary: List<String> = emptyList(),
        isWarmup: Boolean = false,
        isCompleted: Boolean = true,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = 100.0,
        reps = 5,
        rpe = 8.0,
        isWarmup = isWarmup,
        isCompleted = isCompleted,
        muscleGroup = muscleGroup,
        secondaryMuscleGroups = secondary,
    )

    private fun session(
        id: Long,
        daysAgo: Long,
        sets: List<TrainingSetInput>,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = now - daysAgo * day,
        sets = sets,
    )

    @Test
    fun weeklySets_mevMrvStatusesAndCustomThresholds() {
        // 28 gün = 4 hafta; 40 set → 10 set/hafta (MEV sınırı) → OPTIMAL.
        val sessions = listOf(session(1L, 0L, List(40) { set() }))
        val atMev = presenter.build(sessions, now, VolumeWindow.DAYS_28, mev = 10, mrv = 20)
        assertEquals(4.0, atMev.weeks, 1e-9)
        val chest = atMev.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(10.0, chest.weeklySets, 1e-9)
        assertEquals(VolumeStatus.OPTIMAL, chest.status)
        assertEquals("Optimal", chest.statusLabelTr)
        assertEquals(0.5f, chest.mevFraction, 0.0001f)
        assertEquals(1f, chest.mrvFraction, 0.0001f)
        assertEquals(0.5f, chest.valueFraction, 0.0001f)

        // Aynı 10 set/hafta özel 5/8 eşiklerinde MRV üstü.
        val customHigh = presenter.build(sessions, now, VolumeWindow.DAYS_28, mev = 5, mrv = 8)
        val customChest = customHigh.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(VolumeStatus.ABOVE_MRV, customChest.status)
        assertEquals("MRV üstü", customChest.statusLabelTr)
        assertEquals(5, customHigh.mev)
        assertEquals(8, customHigh.mrv)
        assertEquals(1f, customChest.valueFraction, 0.0001f)
        assertEquals(8f / 10f, customChest.mrvFraction, 0.0001f)

        // 36 set → 9 set/hafta → MEV altı.
        val below = presenter.build(
            listOf(session(2L, 0L, List(36) { set() })),
            now,
            VolumeWindow.DAYS_28,
            mev = 10,
            mrv = 20,
        )
        val belowChest = below.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(9.0, belowChest.weeklySets, 1e-9)
        assertEquals(VolumeStatus.BELOW_MEV, belowChest.status)
        assertEquals("Altında", belowChest.statusLabelTr)
    }

    @Test
    fun frequency_usesDistinctUtcDaysNotSessionCount() {
        // Aynı gün iki ayrı oturum → 1 farklı gün, 0,25 gün/hafta → LOW.
        val sameDay = listOf(
            session(1L, 0L, listOf(set())),
            session(2L, 0L, listOf(set())),
        )
        val sameDaySummary = presenter.build(sameDay, now, VolumeWindow.DAYS_28)
        val sameChest = sameDaySummary.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(1, sameChest.frequencyDays)
        assertEquals(0.25, sameChest.weeklyFrequency, 1e-9)
        assertEquals(FrequencyStatus.LOW, sameChest.frequencyStatus)
        assertEquals("Düşük", sameChest.frequencyStatusLabelTr)

        // 8 farklı gün → 2 gün/hafta → OPTIMAL (haftalık 2 set olsa bile).
        val eightDays = List(8) { index ->
            session(index + 1L, index.toLong() * 3, listOf(set()))
        }
        val optimal = presenter.build(eightDays, now, VolumeWindow.DAYS_28)
        val optimalChest = optimal.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(8, optimalChest.frequencyDays)
        assertEquals(2.0, optimalChest.weeklyFrequency, 1e-9)
        assertEquals(FrequencyStatus.OPTIMAL, optimalChest.frequencyStatus)
        assertEquals("Optimal", optimalChest.frequencyStatusLabelTr)

        // 4 farklı gün → 1 gün/hafta → KORUMA.
        val fourDays = List(4) { index ->
            session(index + 1L, index.toLong() * 7, listOf(set()))
        }
        val maintenance = presenter.build(fourDays, now, VolumeWindow.DAYS_28)
        val maintenanceChest = maintenance.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(1.0, maintenanceChest.weeklyFrequency, 1e-9)
        assertEquals(FrequencyStatus.MAINTENANCE, maintenanceChest.frequencyStatus)
        assertEquals("Koruma", maintenanceChest.frequencyStatusLabelTr)
    }

    @Test
    fun pplBalance_pushPullLegsPercentagesAndEmptyZeroSafety() {
        val session = session(
            id = 1L,
            daysAgo = 0L,
            sets = listOf(
                set(name = "Bench Press", muscleGroup = MuscleGroups.CHEST),
                set(name = "Barbell Row", muscleGroup = MuscleGroups.BACK),
                set(name = "Back Squat", muscleGroup = MuscleGroups.LEGS),
            ),
        )
        val summary = presenter.build(listOf(session), now, VolumeWindow.DAYS_28)
        assertTrue(summary.hasData)
        assertEquals(3, summary.workingSetCount)
        val push = summary.ppl.first { it.category == PplCategory.PUSH }
        val pull = summary.ppl.first { it.category == PplCategory.PULL }
        val legs = summary.ppl.first { it.category == PplCategory.LEGS }
        assertEquals("İtiş", push.labelTr)
        assertEquals("Çekiş", pull.labelTr)
        assertEquals("Bacak", legs.labelTr)
        assertEquals(1.0, push.sets, 1e-9)
        assertEquals(100.0 / 3.0, push.percent, 1e-5)
        assertEquals(100.0 / 3.0, pull.percent, 1e-5)
        assertEquals(100.0 / 3.0, legs.percent, 1e-5)
        assertEquals(1f / 3f, push.fraction, 0.0001f)
        assertEquals(3.0, summary.ppl.sumOf { it.sets }, 1e-9)

        // Boş veri: tüm yüzdeler sıfır, NaN yok.
        val empty = presenter.build(emptyList(), now, VolumeWindow.DAYS_28)
        assertFalse(empty.hasData)
        assertEquals(0, empty.sessionCount)
        assertEquals(0, empty.workingSetCount)
        assertEquals(0, empty.activeDays)
        assertTrue(empty.ppl.all { it.sets == 0.0 && it.percent == 0.0 && it.fraction == 0f })
        assertTrue(empty.ppl.all { it.percent.isFinite() })
        assertTrue(empty.muscles.all { it.weeklySets == 0.0 && it.frequencyDays == 0 })
        assertTrue(empty.muscles.all { it.status == VolumeStatus.BELOW_MEV })
    }

    @Test
    fun windows_shiftRangeAndEmptyState() {
        // 20 gün önceki oturum: 7 günde yok, 28/84 günde var.
        val sessions = listOf(session(1L, 20L, List(8) { set() }))
        val week7 = presenter.build(sessions, now, VolumeWindow.DAYS_7)
        assertFalse(week7.hasData)
        assertEquals(7, week7.window.days)

        val days28 = presenter.build(sessions, now, VolumeWindow.DAYS_28)
        assertTrue(days28.hasData)
        assertEquals(4.0, days28.weeks, 1e-9)
        val chest28 = days28.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(2.0, chest28.weeklySets, 1e-9)
        assertEquals(1, chest28.frequencyDays)
        assertEquals(1, days28.activeDays)

        val days84 = presenter.build(sessions, now, VolumeWindow.DAYS_84)
        assertTrue(days84.hasData)
        assertEquals(12.0, days84.weeks, 1e-9)
        val chest84 = days84.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        assertEquals(8.0 / 12.0, chest84.weeklySets, 1e-9)
        assertEquals(1.0 / 12.0, chest84.weeklyFrequency, 1e-9)
    }

    @Test
    fun warmupIncompleteAndSecondaryMuscles_followEngineRules() {
        val session = session(
            id = 1L,
            daysAgo = 0L,
            sets = listOf(
                set(isWarmup = true),
                set(isCompleted = false),
                set(secondary = listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS)),
                set(secondary = listOf(MuscleGroups.ARMS)),
            ),
        )
        val summary = presenter.build(listOf(session), now, VolumeWindow.DAYS_28)
        assertEquals(2, summary.workingSetCount)
        val chest = summary.muscles.first { it.muscleGroup == MuscleGroups.CHEST }
        val arms = summary.muscles.first { it.muscleGroup == MuscleGroups.ARMS }
        assertEquals(2.0, chest.totalSets, 1e-9)
        assertEquals(1.0, arms.totalSets, 1e-9)
        assertEquals(1, arms.frequencyDays)
    }

}

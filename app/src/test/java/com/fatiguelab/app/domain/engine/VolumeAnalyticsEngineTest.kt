package com.fatiguelab.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeAnalyticsEngineTest {

    private val engine = VolumeAnalyticsEngine()
    private val day = VolumeAnalyticsEngine.DAY_MILLIS

    private fun set(
        name: String = "Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        muscleGroup: String? = MuscleGroups.CHEST,
        secondary: List<String> = emptyList(),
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
        secondaryMuscleGroups = secondary,
    )

    private fun session(
        id: Long,
        date: Long,
        sets: List<TrainingSetInput>,
        durationSeconds: Long? = null,
        sessionRpe: Double? = null,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = date,
        durationSeconds = durationSeconds,
        sets = sets,
        sessionRpe = sessionRpe,
    )

    private fun fourWeekRange() = DateRange(0L, 28 * day - 1L)

    @Test
    fun analyzeVolume_mevAndMrvBoundaries_matchReferenceColors() {
        fun chestSets(count: Int) = listOf(
            session(id = 1, date = day, sets = List(count) { set() }),
        )

        val atMev = engine.analyzeVolume(chestSets(40), fourWeekRange())
        assertEquals(4.0, atMev.weeks, 1e-9)
        assertEquals(1, atMev.sessionCount)
        assertEquals(40, atMev.workingSetCount)
        assertEquals(10, atMev.mev)
        assertEquals(20, atMev.mrv)
        val chestAtMev = atMev.forMuscle(MuscleGroups.CHEST)!!
        assertEquals(40.0, chestAtMev.totalSets, 1e-9)
        assertEquals(10.0, chestAtMev.weeklySets, 1e-9)
        assertEquals(VolumeStatus.OPTIMAL, chestAtMev.status)

        val belowMev = engine.analyzeVolume(chestSets(39), fourWeekRange())
        assertEquals(9.75, belowMev.forMuscle(MuscleGroups.CHEST)!!.weeklySets, 1e-9)
        assertEquals(VolumeStatus.BELOW_MEV, belowMev.forMuscle(MuscleGroups.CHEST)!!.status)

        val atMrv = engine.analyzeVolume(chestSets(80), fourWeekRange())
        assertEquals(20.0, atMrv.forMuscle(MuscleGroups.CHEST)!!.weeklySets, 1e-9)
        assertEquals(VolumeStatus.OPTIMAL, atMrv.forMuscle(MuscleGroups.CHEST)!!.status)

        val aboveMrv = engine.analyzeVolume(chestSets(81), fourWeekRange())
        assertEquals(20.25, aboveMrv.forMuscle(MuscleGroups.CHEST)!!.weeklySets, 1e-9)
        assertEquals(VolumeStatus.ABOVE_MRV, aboveMrv.forMuscle(MuscleGroups.CHEST)!!.status)

        // Özel MEV/MRV eşikleri.
        val custom = engine.analyzeVolume(chestSets(20), fourWeekRange(), mev = 5, mrv = 8)
        assertEquals(5.0, custom.forMuscle(MuscleGroups.CHEST)!!.weeklySets, 1e-9)
        assertEquals(VolumeStatus.OPTIMAL, custom.forMuscle(MuscleGroups.CHEST)!!.status)
        val customHigh = engine.analyzeVolume(chestSets(40), fourWeekRange(), mev = 5, mrv = 8)
        assertEquals(VolumeStatus.ABOVE_MRV, customHigh.forMuscle(MuscleGroups.CHEST)!!.status)
        assertEquals(5, customHigh.mev)
        assertEquals(8, customHigh.mrv)
    }

    @Test
    fun analyzeVolume_frequencyThresholdsAndDistinctSessions() {
        fun sessionsWithChest(count: Int, spacingDays: Int = 7) = List(count) { index ->
            session(id = index + 1L, date = index * spacingDays * day, sets = listOf(set()))
        }

        // 28 gün / 4 hafta; 4 oturum -> 1.0 oturum/hafta (MAINTENANCE)
        val maintenance = engine.analyzeVolume(sessionsWithChest(4), fourWeekRange())
        val statMaint = maintenance.forMuscle(MuscleGroups.CHEST)!!
        assertEquals(4, statMaint.totalSessions)
        assertEquals(1.0, statMaint.weeklyFrequency, 1e-9)
        assertEquals(FrequencyStatus.MAINTENANCE, statMaint.frequencyStatus)
        assertEquals(1.0, statMaint.weeklySets, 1e-9)

        // 8 oturum (2/hafta) -> OPTIMAL
        val optimalSessions = List(8) { index ->
            session(id = index + 1L, date = (index / 2) * 7 * day + (index % 2) * day, sets = listOf(set()))
        }
        val optimal = engine.analyzeVolume(optimalSessions, fourWeekRange())
        assertEquals(2.0, optimal.forMuscle(MuscleGroups.CHEST)!!.weeklyFrequency, 1e-9)
        assertEquals(FrequencyStatus.OPTIMAL, optimal.forMuscle(MuscleGroups.CHEST)!!.frequencyStatus)

        // 3 oturum -> 0.75 -> LOW
        val low = engine.analyzeVolume(sessionsWithChest(3), fourWeekRange())
        assertEquals(0.75, low.forMuscle(MuscleGroups.CHEST)!!.weeklyFrequency, 1e-9)
        assertEquals(FrequencyStatus.LOW, low.forMuscle(MuscleGroups.CHEST)!!.frequencyStatus)

        // Aynı gün iki farklı oturum: frekans oturum kimliği bazlıdır -> 0.5/hafta LOW.
        val sameDay = listOf(
            session(id = 1, date = day, sets = listOf(set())),
            session(id = 2, date = day + 3_600_000L, sets = listOf(set())),
        )
        val sameDayAnalytics = engine.analyzeVolume(sameDay, fourWeekRange())
        assertEquals(2, sameDayAnalytics.forMuscle(MuscleGroups.CHEST)!!.totalSessions)
        assertEquals(0.5, sameDayAnalytics.forMuscle(MuscleGroups.CHEST)!!.weeklyFrequency, 1e-9)

        // Tek oturumda iki göğüs egzersizi oturumu bir kez sayar.
        val twoExercisesSameSession = listOf(
            session(
                id = 1,
                date = day,
                sets = listOf(
                    set(name = "Bench Press", muscleGroup = MuscleGroups.CHEST),
                    set(name = "Incline Bench Press", muscleGroup = MuscleGroups.CHEST),
                ),
            ),
        )
        val oneSession = engine.analyzeVolume(twoExercisesSameSession, fourWeekRange())
        assertEquals(1, oneSession.forMuscle(MuscleGroups.CHEST)!!.totalSessions)
        assertEquals(2.0, oneSession.forMuscle(MuscleGroups.CHEST)!!.totalSets, 1e-9)
    }

    @Test
    fun analyzeVolume_secondaryMusclesCountHalfAndCanBeDisabled() {
        val sessions = listOf(
            session(
                id = 1,
                date = day,
                sets = List(2) {
                    set(
                        muscleGroup = MuscleGroups.CHEST,
                        secondary = listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS),
                    )
                },
            ),
            session(
                id = 2,
                date = 8 * day,
                sets = List(2) {
                    set(
                        muscleGroup = MuscleGroups.CHEST,
                        secondary = listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS),
                    )
                },
            ),
        )
        val included = engine.analyzeVolume(sessions, fourWeekRange(), includeSecondary = true)
        assertEquals(4.0, included.forMuscle(MuscleGroups.CHEST)!!.totalSets, 1e-9)
        assertEquals(2.0, included.forMuscle(MuscleGroups.ARMS)!!.totalSets, 1e-9)
        assertEquals(2.0, included.forMuscle(MuscleGroups.SHOULDERS)!!.totalSets, 1e-9)
        assertEquals(2, included.forMuscle(MuscleGroups.ARMS)!!.totalSessions)
        assertEquals(4, included.workingSetCount)
        // 4 set Chest=%100; ikincil Arms 2 set + Shoulders 2 set -> PPL toplam 8.
        assertEquals(8.0, included.pplBalance.totalSets, 1e-9)

        val excluded = engine.analyzeVolume(sessions, fourWeekRange(), includeSecondary = false)
        assertEquals(4.0, excluded.forMuscle(MuscleGroups.CHEST)!!.totalSets, 1e-9)
        assertEquals(0.0, excluded.forMuscle(MuscleGroups.ARMS)!!.totalSets, 1e-9)
        assertEquals(0, excluded.forMuscle(MuscleGroups.ARMS)!!.totalSessions)
        assertEquals(0.0, excluded.forMuscle(MuscleGroups.SHOULDERS)!!.totalSets, 1e-9)
        assertEquals(4.0, excluded.pplBalance.totalSets, 1e-9)
    }

    @Test
    fun analyzeVolume_pplBalance_classifiesPushPullLegsCoreOtherWithPercentages() {
        val exercises = listOf(
            Triple("Bench Press", MuscleGroups.CHEST, PplCategory.PUSH),
            Triple("Barbell Row", MuscleGroups.BACK, PplCategory.PULL),
            Triple("Back Squat", MuscleGroups.LEGS, PplCategory.LEGS),
            Triple("Triceps Pushdown", MuscleGroups.ARMS, PplCategory.PUSH),
            Triple("Bicep Curl", MuscleGroups.ARMS, PplCategory.PULL),
            Triple("Overhead Press", MuscleGroups.SHOULDERS, PplCategory.PUSH),
            Triple("Face Pull", MuscleGroups.SHOULDERS, PplCategory.PULL),
            Triple("Plank", MuscleGroups.CORE, PplCategory.CORE),
            Triple("Mystery Move", MuscleGroups.OTHER, PplCategory.OTHER),
        )
        val sessions = listOf(
            session(
                id = 1,
                date = day,
                sets = exercises.map { (name, group, _) ->
                    set(name = name, muscleGroup = group, secondary = emptyList())
                },
            ),
        )
        val analytics = engine.analyzeVolume(sessions, fourWeekRange())
        val ppl = analytics.pplBalance
        assertEquals(3.0, ppl.setsByCategory[PplCategory.PUSH]!!, 1e-9)
        assertEquals(3.0, ppl.setsByCategory[PplCategory.PULL]!!, 1e-9)
        assertEquals(1.0, ppl.setsByCategory[PplCategory.LEGS]!!, 1e-9)
        assertEquals(1.0, ppl.setsByCategory[PplCategory.CORE]!!, 1e-9)
        assertEquals(1.0, ppl.setsByCategory[PplCategory.OTHER]!!, 1e-9)
        assertEquals(9.0, ppl.totalSets, 1e-9)
        assertEquals(100.0, ppl.percentages.values.sum(), 1e-9)
        assertEquals(33.333333, ppl.percentages[PplCategory.PUSH]!!, 1e-5)
        assertEquals(33.333333, ppl.percentages[PplCategory.PULL]!!, 1e-5)
        assertEquals(11.111111, ppl.percentages[PplCategory.LEGS]!!, 1e-5)
        assertEquals(PplCategory.entries.toList(), ppl.setsByCategory.keys.toList())
        assertEquals(PplCategory.entries.toList(), ppl.percentages.keys.toList())
    }

    @Test
    fun analyzeVolume_emptyOrInvalidRange_returnsZeroSafeAnalytics() {
        val empty = engine.analyzeVolume(emptyList(), fourWeekRange())
        assertEquals(4.0, empty.weeks, 1e-9)
        assertEquals(0, empty.sessionCount)
        assertEquals(0, empty.workingSetCount)
        assertEquals(MuscleGroups.ALL, empty.muscles.map { it.muscleGroup })
        for (muscle in empty.muscles) {
            assertEquals(0.0, muscle.totalSets, 0.0)
            assertEquals(0.0, muscle.weeklySets, 0.0)
            assertEquals(0, muscle.totalSessions)
            assertEquals(0.0, muscle.weeklyFrequency, 0.0)
            assertEquals(VolumeStatus.BELOW_MEV, muscle.status)
            assertEquals(FrequencyStatus.LOW, muscle.frequencyStatus)
        }
        assertEquals(0.0, empty.pplBalance.totalSets, 0.0)
        assertEquals(0.0, empty.pplBalance.percentages.values.sum(), 0.0)
        assertTrue(empty.pplBalance.setsByCategory.values.all { it == 0.0 })

        // Geçersiz (ters) aralık: istisna yok, güvenli sıfırlar.
        val invalidRange = DateRange(100L, 50L)
        val invalid = engine.analyzeVolume(
            listOf(session(id = 1, date = 75L, sets = listOf(set()))),
            invalidRange,
        )
        assertEquals(1.0, invalid.weeks, 0.0)
        assertEquals(0, invalid.sessionCount)
        assertEquals(0, invalid.workingSetCount)
        assertTrue(invalid.muscles.all { it.totalSets == 0.0 })
        assertFalse(invalidRange.isValid)

        // Yalnızca ısınma/eksik setlerden oluşan oturum: oturum sayılır, set sayılmaz.
        val onlyWarmup = engine.analyzeVolume(
            listOf(
                session(
                    id = 1,
                    date = day,
                    sets = listOf(
                        set(isWarmup = true),
                        set(isCompleted = false),
                    ),
                ),
            ),
            fourWeekRange(),
        )
        assertEquals(1, onlyWarmup.sessionCount)
        assertEquals(0, onlyWarmup.workingSetCount)
        assertEquals(0.0, onlyWarmup.forMuscle(MuscleGroups.CHEST)!!.totalSets, 0.0)
    }

    @Test
    fun analyzeVolume_rangeBoundariesAndWeekNormalizationAreInclusive() {
        assertEquals(1.0, engine.weeksInRange(DateRange(0L, 0L)), 1e-9)
        assertEquals(1.0, engine.weeksInRange(DateRange(0L, 7 * day - 1L)), 1e-9)
        assertEquals(2.0, engine.weeksInRange(DateRange(0L, 14 * day - 1L)), 1e-9)
        assertEquals(4.0, engine.weeksInRange(fourWeekRange()), 1e-9)

        val boundaryRange = DateRange(day, 8 * day - 1L)
        val sessions = listOf(
            session(id = 1, date = day - 1L, sets = listOf(set())), // dışında
            session(id = 2, date = day, sets = listOf(set())), // başlangıç dahil
            session(id = 3, date = 8 * day - 1L, sets = listOf(set())), // bitiş dahil
            session(id = 4, date = 8 * day, sets = listOf(set())), // dışında
        )
        val analytics = engine.analyzeVolume(sessions, boundaryRange)
        assertEquals(1.0, analytics.weeks, 1e-9)
        assertEquals(2, analytics.sessionCount)
        assertEquals(2, analytics.workingSetCount)
        assertEquals(2.0, analytics.forMuscle(MuscleGroups.CHEST)!!.totalSets, 1e-9)
    }

    @Test
    fun analyzeVolume_missingMuscleGroupFallsBackToNameClassification() {
        val analytics = engine.analyzeVolume(
            listOf(
                session(
                    id = 1,
                    date = day,
                    sets = listOf(
                        set(name = "Back Squat", muscleGroup = null),
                        set(name = "Overhead Press", muscleGroup = null),
                        set(name = "Unknown Move", muscleGroup = null),
                    ),
                ),
            ),
            fourWeekRange(),
        )
        assertEquals(1.0, analytics.forMuscle(MuscleGroups.LEGS)!!.totalSets, 1e-9)
        assertEquals(1.0, analytics.forMuscle(MuscleGroups.SHOULDERS)!!.totalSets, 1e-9)
        assertEquals(1.0, analytics.forMuscle(MuscleGroups.OTHER)!!.totalSets, 1e-9)
        assertEquals(1.0, analytics.pplBalance.setsByCategory[PplCategory.LEGS]!!, 0.0)
        assertEquals(1.0, analytics.pplBalance.setsByCategory[PplCategory.PUSH]!!, 0.0)
        assertEquals(1.0, analytics.pplBalance.setsByCategory[PplCategory.OTHER]!!, 0.0)
    }

    @Test
    fun comparePeriods_computesVolumeSetsSessionsEffortAndActiveDayDeltas() {
        val previousRange = DateRange(0L, 14 * day - 1L)
        val currentRange = DateRange(14 * day, 28 * day - 1L)
        val sessions = listOf(
            // Previous period: 2 oturum, 4 set, 25 tekrar, 2000 kg, 2 aktif gün
            session(
                id = 1,
                date = 1 * day,
                durationSeconds = 1800L, // 30 dk
                sessionRpe = 6.0, // score 60, load 180
                sets = listOf(
                    set(name = "Bench Press", weightKg = 100.0, reps = 5),
                    set(name = "Bench Press", weightKg = 100.0, reps = 5),
                ),
            ),
            session(
                id = 2,
                date = 5 * day,
                durationSeconds = 3600L, // 60 dk
                sets = listOf(
                    set(name = "Back Squat", weightKg = 80.0, reps = 5, rpe = 8.0, muscleGroup = MuscleGroups.LEGS),
                    set(name = "Barbell Row", weightKg = 60.0, reps = 10, rpe = 7.5, muscleGroup = MuscleGroups.BACK),
                ),
                // Ölçülen efor: hardHalf=8, hardSets=2 -> 6.4 + 0.8*log2(2/8) = 5.6
                // score 56, load 60 * 5.6 = 336
            ),
            // Current period: 2 oturum, 4 set, 20 tekrar, 2150 kg, 2 aktif gün
            session(
                id = 3,
                date = 15 * day,
                durationSeconds = 3600L, // 60 dk
                sessionRpe = 8.0, // score 80, load 480
                sets = listOf(
                    set(name = "Bench Press", weightKg = 110.0, reps = 5),
                    set(name = "Bench Press", weightKg = 110.0, reps = 5),
                    set(name = "Bench Press", weightKg = 110.0, reps = 5),
                    set(name = "Bench Press", weightKg = 200.0, reps = 5, isWarmup = true),
                    set(name = "Bench Press", weightKg = 150.0, reps = 5, isCompleted = false),
                ),
            ),
            session(
                id = 4,
                date = 20 * day,
                durationSeconds = 1800L, // 30 dk
                sessionRpe = 7.0, // score 70, load 210
                sets = listOf(
                    set(name = "Back Squat", weightKg = 100.0, reps = 5, muscleGroup = MuscleGroups.LEGS),
                ),
            ),
        )

        val comparison = engine.comparePeriods(sessions, currentRange, previousRange)
        assertEquals(currentRange, comparison.currentRange)
        assertEquals(previousRange, comparison.previousRange)

        val prev = comparison.previous
        assertEquals(2, prev.sessionCount)
        assertEquals(4, prev.workingSetCount)
        assertEquals(25, prev.totalReps)
        assertEquals(2000.0, prev.totalVolumeKg, 1e-9)
        assertEquals(2, prev.activeDays)
        assertEquals(116, prev.totalEffortScore) // 60 + 56
        assertEquals(516, prev.totalEffortLoad) // 180 + 336
        assertEquals(5.8, prev.averageIntensityCr10, 1e-9) // (6.0 + 5.6)/2

        val cur = comparison.current
        assertEquals(2, cur.sessionCount)
        assertEquals(4, cur.workingSetCount)
        assertEquals(20, cur.totalReps)
        assertEquals(2150.0, cur.totalVolumeKg, 1e-9)
        assertEquals(2, cur.activeDays)
        assertEquals(150, cur.totalEffortScore) // 80 + 70
        assertEquals(690, cur.totalEffortLoad) // 480 + 210
        assertEquals(7.5, cur.averageIntensityCr10, 1e-9)

        assertEquals(2150.0, comparison.volume.current, 1e-9)
        assertEquals(2000.0, comparison.volume.previous, 1e-9)
        assertEquals(150.0, comparison.volume.delta, 1e-9)
        assertEquals(7.5, comparison.volume.percent, 1e-9)

        assertEquals(0.0, comparison.sets.delta, 0.0)
        assertEquals(0.0, comparison.sets.percent, 0.0)
        assertEquals(0.0, comparison.sessions.delta, 0.0)
        assertEquals(0.0, comparison.activeDays.delta, 0.0)

        assertEquals(34.0, comparison.effort.delta, 0.0)
        assertEquals((34.0 / 116.0) * 100.0, comparison.effort.percent, 1e-9)
        assertEquals(-5.0, comparison.reps.delta, 0.0)
        assertEquals(-20.0, comparison.reps.percent, 1e-9)
        assertEquals(174.0, comparison.effortLoad.delta, 0.0)
        assertEquals((174.0 / 516.0) * 100.0, comparison.effortLoad.percent, 1e-9)
        assertEquals(1.7, comparison.averageIntensity.delta, 1e-9)
        assertEquals((1.7 / 5.8) * 100.0, comparison.averageIntensity.percent, 1e-9)
    }

    @Test
    fun comparePeriods_emptyPeriodsAreSafeAndPercentRulesMatchReference() {
        val currentRange = DateRange(14 * day, 28 * day - 1L)
        val previousRange = DateRange(0L, 14 * day - 1L)
        val currentSession = session(
            id = 1,
            date = 15 * day,
            durationSeconds = 3600L,
            sessionRpe = 8.0,
            sets = listOf(set(weightKg = 100.0, reps = 5)),
        )

        // Önceki boş, mevcut dolu -> yüzde 100 (previous > 0 değil, current > 0).
        val onlyCurrent = engine.comparePeriods(listOf(currentSession), currentRange, previousRange)
        assertEquals(0, onlyCurrent.previous.sessionCount)
        assertTrue(onlyCurrent.previous.totalVolumeKg == 0.0)
        assertEquals(500.0, onlyCurrent.current.totalVolumeKg, 1e-9)
        assertEquals(100.0, onlyCurrent.volume.percent, 1e-9)
        assertEquals(100.0, onlyCurrent.sets.percent, 1e-9)
        assertEquals(100.0, onlyCurrent.sessions.percent, 1e-9)
        assertEquals(100.0, onlyCurrent.effort.percent, 1e-9)
        assertEquals(100.0, onlyCurrent.activeDays.percent, 1e-9)
        assertEquals(500.0, onlyCurrent.volume.delta, 1e-9)
        assertEquals(80.0, onlyCurrent.effort.current, 1e-9)
        assertEquals(480.0, onlyCurrent.effortLoad.current, 1e-9)

        // Her iki dönem boş -> tüm fark ve yüzdeler 0, NaN yok.
        val bothEmpty = engine.comparePeriods(emptyList(), currentRange, previousRange)
        val metrics = listOf(
            bothEmpty.volume,
            bothEmpty.sets,
            bothEmpty.sessions,
            bothEmpty.effort,
            bothEmpty.activeDays,
            bothEmpty.reps,
            bothEmpty.effortLoad,
            bothEmpty.averageIntensity,
        )
        for (metric in metrics) {
            assertEquals(0.0, metric.current, 0.0)
            assertEquals(0.0, metric.previous, 0.0)
            assertEquals(0.0, metric.delta, 0.0)
            assertEquals(0.0, metric.percent, 0.0)
            assertTrue(metric.percent.isFinite())
            assertTrue(metric.delta.isFinite())
        }
        assertEquals(0, bothEmpty.current.activeDays)
        assertEquals(0.0, bothEmpty.current.averageIntensityCr10, 0.0)

        // Mevcut boş, önceki dolu -> -%100.
        val onlyPrevious = engine.comparePeriods(listOf(currentSession), previousRange, currentRange)
        assertEquals(-500.0, onlyPrevious.volume.delta, 1e-9)
        assertEquals(-100.0, onlyPrevious.volume.percent, 1e-9)
        assertEquals(-80.0, onlyPrevious.effort.delta, 0.0)
        assertEquals(-100.0, onlyPrevious.effort.percent, 0.0)

        // Geçersiz aralıklar da istisna üretmeden sıfır döner.
        val invalid = engine.comparePeriods(
            listOf(currentSession),
            DateRange(100L, 50L),
            DateRange(10L, 5L),
        )
        assertEquals(0, invalid.current.sessionCount)
        assertEquals(0, invalid.previous.sessionCount)
        assertEquals(0.0, invalid.volume.percent, 0.0)
        assertEquals(0.0, invalid.volume.delta, 0.0)
    }

    @Test
    fun comparePeriods_activeDaysUseDistinctUtcCalendarDaysAndRangeBounds() {
        val range = DateRange(10 * day, 16 * day - 1L)
        val sessions = listOf(
            session(id = 1, date = 10 * day, sets = listOf(set())), // sınır dahil
            session(id = 2, date = 10 * day + 23 * 3_600_000L, sets = listOf(set())), // aynı gün
            session(id = 3, date = 11 * day, sets = listOf(set())), // ertesi gün
            session(id = 4, date = 16 * day - 1L, sets = listOf(set())), // sınır dahil
            session(id = 5, date = 16 * day, sets = listOf(set())), // dışarıda
            session(id = 6, date = 10 * day - 1L, sets = listOf(set())), // dışarıda
        )
        val comparison = engine.comparePeriods(
            sessions,
            range,
            DateRange(0L, 5 * day - 1L),
        )
        assertEquals(4, comparison.current.sessionCount)
        assertEquals(3, comparison.current.activeDays)
        assertEquals(0, comparison.previous.sessionCount)
    }

    @Test
    fun comparePeriods_sessionWithoutSets_stillCountsSessionAndRoughEffort() {
        val range = DateRange(0L, 14 * day - 1L)
        val sessions = listOf(
            session(id = 1, date = day, sets = emptyList()),
        )
        val comparison = engine.comparePeriods(sessions, range, DateRange(20 * day, 30 * day))
        assertEquals(1, comparison.current.sessionCount)
        assertEquals(0, comparison.current.workingSetCount)
        assertEquals(1, comparison.current.activeDays)
        // Set yok, süre yok -> kaba güç önseli 6.0 -> skor 60, load yok (0).
        assertEquals(60, comparison.current.totalEffortScore)
        assertEquals(0, comparison.current.totalEffortLoad)
        assertEquals(6.0, comparison.current.averageIntensityCr10, 1e-9)
        // Boş oturumlarda oturum sayısı yine de artar.
        assertEquals(100.0, comparison.sessions.percent, 0.0)
    }

    @Test
    fun previousRangeFor_returnsContiguousEqualLengthRange() {
        val current = DateRange(14 * day, 28 * day - 1L)
        val previous = engine.previousRangeFor(current)
        assertEquals(DateRange(0L, 14 * day - 1L), previous)
        assertEquals(
            current.endEpochMillis - current.startEpochMillis,
            previous.endEpochMillis - previous.startEpochMillis,
        )
        assertEquals(current.startEpochMillis - 1L, previous.endEpochMillis)

        val custom = DateRange(10 * day + 500L, 17 * day + 499L)
        val customPrevious = engine.previousRangeFor(custom)
        assertEquals(10 * day + 499L, customPrevious.endEpochMillis)
        assertEquals(3 * day + 500L, customPrevious.startEpochMillis)

        val invalid = engine.previousRangeFor(DateRange(100L, 50L))
        assertFalse(invalid.isValid)
    }

    @Test
    fun comparePreviousPeriod_isEquivalentToComparePeriodsWithPreviousRange() {
        val sessions = listOf(
            session(id = 1, date = 2 * day, sets = listOf(set(weightKg = 80.0, reps = 5))),
            session(id = 2, date = 16 * day, sets = listOf(set(weightKg = 100.0, reps = 5))),
        )
        val current = DateRange(14 * day, 28 * day - 1L)
        val direct = engine.comparePeriods(sessions, current, engine.previousRangeFor(current))
        val convenience = engine.comparePreviousPeriod(sessions, current)
        assertEquals(direct, convenience)
        assertEquals(400.0, convenience.previous.totalVolumeKg, 1e-9)
        assertEquals(500.0, convenience.current.totalVolumeKg, 1e-9)
        assertEquals(25.0, convenience.volume.percent, 1e-9)
    }

    @Test
    fun comparePeriods_withoutSessionRating_usesEffortEngineMeasuredScore() {
        val range = DateRange(0L, 14 * day - 1L)
        val session = session(
            id = 1,
            date = day,
            sets = listOf(
                set(weightKg = 100.0, reps = 5, rpe = 8.0),
                set(weightKg = 100.0, reps = 5, rpe = 8.0),
            ),
        )
        val comparison = engine.comparePeriods(listOf(session), range, DateRange(20 * day, 30 * day))
        // hardHalf=8, hardSets=2 -> 6.4 - 0.8 = 5.6 -> score 56.
        assertEquals(56, comparison.current.totalEffortScore)
        assertEquals(28, comparison.current.totalEffortLoad) // 2 set * 2.5 dk = 5 dk; 5 * 5.6 = 28
        assertNotNull(comparison.effort)
    }

    companion object {
        private const val DAY = 24L * 60L * 60L * 1000L
    }
}

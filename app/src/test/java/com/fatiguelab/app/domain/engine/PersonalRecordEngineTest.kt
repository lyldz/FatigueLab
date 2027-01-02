package com.fatiguelab.app.domain.engine

import com.fatiguelab.app.domain.model.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalRecordEngineTest {

    private val engine = PersonalRecordEngine()
    private val day = PersonalRecordEngine.DAY_MILLIS

    private fun set(
        name: String = "Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = null,
        isWarmup: Boolean = false,
        isAssisted: Boolean = false,
        isCompleted: Boolean = true,
        exerciseType: String? = null,
        setOrder: Int = 0,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup,
        isAssisted = isAssisted,
        isCompleted = isCompleted,
        setOrder = setOrder,
        exerciseType = exerciseType,
    )

    private fun session(
        id: Long,
        date: Long,
        sets: List<TrainingSetInput>,
    ) = TrainingSessionInput(sessionId = id, dateEpochMillis = date, sets = sets)

    @Test
    fun collect_excludesWarmupAssistedIncompleteInvalidAndFutureSets() {
        val now = 20 * day
        val sessions = listOf(
            session(
                id = 1,
                date = 10 * day,
                sets = listOf(
                    set(name = "Bench Press", weightKg = 100.0, reps = 5, setOrder = 0),
                    set(name = "Bench Press", weightKg = 300.0, reps = 5, isWarmup = true, setOrder = 1),
                    set(name = "Assisted Pull-Up", weightKg = 50.0, reps = 5, setOrder = 2),
                    set(name = "Pull-Up", weightKg = 10.0, reps = 5, isAssisted = true, setOrder = 3),
                    set(name = "Lat Pulldown", weightKg = 60.0, reps = 10, exerciseType = "assisted", setOrder = 4),
                    set(name = "Squat", weightKg = 100.0, reps = 5, isCompleted = false, setOrder = 5),
                    set(name = "Deadlift", weightKg = 0.0, reps = 5, setOrder = 6),
                    set(name = "Deadlift", weightKg = -5.0, reps = 5, setOrder = 7),
                    set(name = "Deadlift", weightKg = Double.NaN, reps = 5, setOrder = 8),
                    set(name = "Row", weightKg = 50.0, reps = 0, setOrder = 9),
                    set(name = "Row", weightKg = 50.0, reps = -2, setOrder = 10),
                    set(name = "   ", weightKg = 50.0, reps = 5, setOrder = 11),
                    set(name = "Overhead Press", weightKg = 40.0, reps = 8, setOrder = 12),
                ),
            ),
            session(
                id = 2,
                date = now + 1,
                sets = listOf(set(name = "Future Lift", weightKg = 100.0, reps = 5)),
            ),
        )

        val records = engine.collect(sessions, now)
        assertEquals(listOf("bench press", "overhead press"), records.map { it.exerciseKey })
        val bench = records[0]
        assertEquals("Bench Press", bench.exerciseName)
        assertEquals(100.0, bench.weightKg, 1e-9)
        assertEquals(5, bench.reps)
        assertEquals(10 * day, bench.dateEpochMillis)
        assertEquals(10L, bench.dayIndex)
        assertEquals(1L, bench.sessionId)
        assertEquals(0, bench.setOrder)
        assertTrue(records.none { it.exerciseKey.contains("assisted") })
    }

    @Test
    fun collect_honorsDaysWindowAndNowUpperBound() {
        val now = 20 * day
        val sessions = listOf(
            session(id = 1, date = 10 * day, sets = listOf(set(name = "Old", weightKg = 80.0))),
            session(id = 2, date = 18 * day, sets = listOf(set(name = "Recent", weightKg = 90.0))),
            session(id = 3, date = now, sets = listOf(set(name = "Today", weightKg = 95.0))),
        )
        val lastFiveDays = engine.collect(sessions, now, days = 5)
        assertEquals(listOf("recent", "today"), lastFiveDays.map { it.exerciseKey })
        assertEquals(3, engine.collect(sessions, now).size)
        assertEquals(1, engine.collect(sessions, now + 100, days = 1).size)
    }

    @Test
    fun bestForReps_keepsFirstAchievementOnTiesAndLoadTolerance() {
        val records = listOf(
            set(weightKg = 100.0, reps = 5),
            set(weightKg = 100.004, reps = 5),
            set(weightKg = 100.005, reps = 5),
            set(weightKg = 99.0, reps = 5),
        ).toEntries(1, 10 * day)

        // 100.004 ve 100.005, 100.0'dan 0.005'ten fazla ağır değil -> ilk kayıt korunur.
        val best = engine.bestForReps(records, 5)!!
        assertEquals(100.0, best.weightKg, 1e-9)
        assertEquals(0, best.source.setOrder)

        // Toleransı aşan 100.006 yeni rekor olur.
        val heavier = (records + set(weightKg = 100.006, reps = 5).toEntry(1, 10 * day, order = 9))
        val newBest = engine.bestForReps(heavier, 5)!!
        assertEquals(100.006, newBest.weightKg, 1e-9)
        assertEquals(9, newBest.source.setOrder)

        // Sonraki eşit ağırlık ilk 100.006 kaydını değiştirmez.
        val repeated = heavier + set(weightKg = 100.006, reps = 5).toEntry(1, 11 * day, order = 10)
        assertEquals(9, engine.bestForReps(repeated, 5)!!.source.setOrder)

        // Farklı tekrar sayısı etkilenmez.
        assertNull(engine.bestForReps(records, 8))
    }

    @Test
    fun bestForReps_treatsLbKgConversionRoundedLoadsAsEqual() {
        val exact185LbKg = PersonalRecordEngine.kgFromPounds(185.0)
        val roundedImportKg = 83.91
        assertTrue(
            "185 lb ≈ 83.9146 kg ile 2 ondalık 83.91 arasındaki fark 0.005 kg altında olmalı",
            PersonalRecordEngine.sameLoad(exact185LbKg, roundedImportKg),
        )
        val records = listOf(
            set(weightKg = roundedImportKg, reps = 5),
            set(weightKg = exact185LbKg, reps = 5),
        ).toEntries(1, day)
        assertEquals(
            "Tolerans içindeki lb/kg eşitliğinde ilk kayıt korunur",
            roundedImportKg,
            engine.bestForReps(records, 5)!!.weightKg,
            1e-9,
        )
        assertFalse(PersonalRecordEngine.sameLoad(100.0, 100.0051))
        assertTrue(PersonalRecordEngine.sameLoad(100.0, 100.005))
        assertFalse(PersonalRecordEngine.sameLoad(Double.NaN, 100.0))
    }

    @Test
    fun bestAtWeight_comparesRepsWithinToleranceAndKeepsFirstOnTie() {
        val records = listOf(
            set(weightKg = 100.0, reps = 5, setOrder = 0),
            set(weightKg = 100.004, reps = 7, setOrder = 1),
            set(weightKg = 100.0, reps = 7, setOrder = 2),
            set(weightKg = 105.0, reps = 12, setOrder = 3),
        ).toEntries(1, day)

        val best = engine.bestAtWeight(records, 100.0)!!
        assertEquals(7, best.reps)
        assertEquals(1, best.source.setOrder) // eşitlikte ilk reps=7 kaydı
        assertEquals(3, engine.bestAtWeight(records, 105.0)!!.source.setOrder)
        assertEquals(1, engine.bestAtWeight(records, 100.004)!!.source.setOrder)
        assertNull(engine.bestAtWeight(records, 120.0))
    }

    @Test
    fun loads_deduplicatesWithinToleranceAndSortsAscending() {
        val records = listOf(
            set(weightKg = 100.0),
            set(weightKg = 105.0),
            set(weightKg = 100.004),
            set(weightKg = 99.99),
            set(weightKg = 105.004),
            set(weightKg = 105.006),
        ).toEntries(1, day)
        val loads = engine.loads(records)
        assertEquals(4, loads.size)
        assertEquals(99.99, loads[0], 1e-9)
        assertEquals(100.0, loads[1], 1e-9)
        assertEquals(105.0, loads[2], 1e-9)
        assertEquals(105.006, loads[3], 1e-9)
        assertTrue(loads.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun analyze_computesBestE1RmWeightRepRecordsAndKeepsFirstOnTie() {
        val sessions = listOf(
            session(
                id = 1,
                date = 1 * day,
                sets = listOf(
                    set(name = "Bench Press", weightKg = 100.0, reps = 5, rpe = 8.0), // 123.33
                    set(name = "Bench Press", weightKg = 90.0, reps = 8, rpe = 8.0), // 120.00
                ),
            ),
            session(
                id = 2,
                date = 2 * day,
                sets = listOf(
                    set(name = "Bench Press", weightKg = 110.0, reps = 3, rpe = 9.0), // 124.67
                ),
            ),
            session(
                id = 3,
                date = 3 * day,
                sets = listOf(
                    set(name = "Bench Press", weightKg = 110.0, reps = 3, rpe = 9.0), // eşit
                ),
            ),
            session(
                id = 4,
                date = 4 * day,
                sets = listOf(
                    set(name = "Squat", weightKg = 150.0, reps = 5, rpe = 8.0), // 185.00
                ),
            ),
        )

        val records = engine.analyze(sessions, nowEpochMillis = 10 * day)
        assertEquals(2, records.size)
        // En yüksek e1RM önce: Squat (185) > Bench Press (124.67).
        assertEquals("squat", records[0].exerciseKey)
        val bench = records.first { it.exerciseKey == "bench press" }
        assertEquals("Bench Press", bench.exerciseName)
        assertEquals(124.67, bench.bestE1RmKg!!, 0.001)
        assertEquals(2 * day, bench.bestE1RmEntry!!.dateEpochMillis)
        assertEquals(2L, bench.bestE1RmEntry.sessionId)
        assertEquals(110.0, bench.bestWeightKg, 1e-9)
        assertEquals(2L, bench.bestWeightEntry.sessionId)
        assertEquals(listOf(3, 5, 8), bench.repRecords.map { it.reps })
        assertEquals(110.0, bench.repRecords[0].weightKg, 1e-9)
        assertEquals(2L, bench.repRecords[0].sessionId)
        assertEquals(100.0, bench.repRecords[1].weightKg, 1e-9)
        assertEquals(90.0, bench.repRecords[2].weightKg, 1e-9)
        assertNotNull(bench.trend52Weeks)

        val squat = records[0]
        assertEquals(185.0, squat.bestE1RmKg!!, 0.001)
        assertEquals(150.0, squat.bestWeightKg, 1e-9)
        assertEquals(1, squat.repRecords.size)
        assertEquals(5, squat.repRecords.single().reps)
    }

    @Test
    fun analyze_setsWithMoreThanTwelveRepsHaveNoE1RmButStillWeightPr() {
        val sessions = listOf(
            session(
                id = 1,
                date = day,
                sets = listOf(set(name = "Curl", weightKg = 50.0, reps = 15, rpe = 8.0)),
            ),
        )
        val record = engine.analyze(sessions, nowEpochMillis = 10 * day).single()
        assertNull(record.bestE1RmKg)
        assertNull(record.bestE1RmEntry)
        assertEquals(50.0, record.bestWeightKg, 1e-9)
        assertNotNull(record.bestWeightEntry)
        assertEquals(15, record.repRecords.single().reps)
        assertNull("E1RM trendi >12 tekrar setlerinden nokta üretmemeli", record.trend52Weeks)
        val weightTrend = engine.trendFor(
            sessions = sessions,
            exerciseName = "Curl",
            nowEpochMillis = 10 * day,
            metric = PrTrendMetric.MAX_WEIGHT,
        )
        assertNotNull(weightTrend)
        assertEquals(1, weightTrend!!.points.size)
        assertNull(weightTrend.percentage)
    }

    @Test
    fun analyze_groupsExerciseNamesCaseInsensitivelyAndEmptyReturnsEmpty() {
        val sessions = listOf(
            session(
                id = 1,
                date = day,
                sets = listOf(
                    set(name = "Bench Press", weightKg = 100.0, reps = 5, rpe = 8.0),
                    set(name = "  bench press ", weightKg = 102.5, reps = 5, rpe = 8.0),
                ),
            ),
        )
        val record = engine.analyze(sessions, nowEpochMillis = 5 * day).single()
        assertEquals("bench press", record.exerciseKey)
        assertEquals(102.5, record.bestWeightKg, 1e-9)
        assertEquals(1, record.repRecords.size) // tek reps grubu -> 1 kayıt
        assertTrue(engine.analyze(emptyList(), nowEpochMillis = day).isEmpty())
        assertNull(engine.trendFor(emptyList(), "Bench Press", day))
    }

    @Test
    fun improvements_detectsWeightAndRepsPrsAgainstEarlierHistory() {
        val now = 20 * day + 12 * 3_600_000L
        val history = listOf(
            session(
                id = 1,
                date = 10 * day,
                sets = listOf(set(name = "Bench Press", weightKg = 100.0, reps = 5, setOrder = 0)),
            ),
        )
        val current = session(
            id = 2,
            date = 20 * day + 3_600_000L,
            sets = listOf(
                // Aynı yükte 6 tekrar -> reps PR (önceki 5)
                set(name = "Bench Press", weightKg = 100.0, reps = 6, setOrder = 0),
                // Aynı tekrarda 102.5 kg -> ağırlık PR (önceki 100)
                set(name = "Bench Press", weightKg = 102.5, reps = 5, setOrder = 1),
            ),
        )

        val improvements = engine.improvements(current, history, now)
        assertEquals(2, improvements.size)
        val weightPr = improvements.first { it.record.reps == 5 }
        assertEquals(102.5, weightPr.record.weightKg, 1e-9)
        assertEquals(100.0, weightPr.previous.weightKg, 1e-9)
        val repsPr = improvements.first { it.record.reps == 6 }
        assertEquals(6, repsPr.record.reps)
        assertEquals(100.0, repsPr.previous.weightKg, 1e-9)
        assertEquals(5, repsPr.previous.reps)
    }

    @Test
    fun improvements_ignoresTiesWithinToleranceAndFirstSessionWithoutEarlierData() {
        val now = 20 * day
        val history = listOf(
            session(
                id = 1,
                date = 10 * day,
                sets = listOf(set(name = "Bench Press", weightKg = 100.0, reps = 5)),
            ),
        )
        // 100.004 tolerans içinde -> yeni PR değil.
        val tied = session(
            id = 2,
            date = 20 * day,
            sets = listOf(set(name = "Bench Press", weightKg = 100.004, reps = 5)),
        )
        assertTrue(engine.improvements(tied, history, now).isEmpty())

        // Geçmiş yoksa ilk oturum kutlama üretmez.
        assertTrue(engine.improvements(tied, emptyList(), now).isEmpty())

        // Aynı gün daha önceki oturum (earlier day yok) yeni PR sayılmaz.
        val sameDayHistory = listOf(
            session(
                id = 3,
                date = 20 * day,
                sets = listOf(set(name = "Bench Press", weightKg = 95.0, reps = 5)),
            ),
        )
        val current = session(
            id = 4,
            date = 20 * day + 1000,
            sets = listOf(set(name = "Bench Press", weightKg = 100.0, reps = 5)),
        )
        assertTrue(engine.improvements(current, sameDayHistory, now).isEmpty())

        // Geçmiş current oturumun kendisini içerse bile kendisiyle kıyaslanmaz.
        val selfHistory = listOf(
            session(
                id = 5,
                date = 20 * day,
                sets = listOf(set(name = "Bench Press", weightKg = 100.0, reps = 5)),
            ),
        )
        val same = selfHistory.single()
        assertTrue(engine.improvements(same, selfHistory, now).isEmpty())

        // Current bugün değilse değerlendirme yapılmaz.
        val yesterday = session(
            id = 6,
            date = 19 * day,
            sets = listOf(set(name = "Bench Press", weightKg = 110.0, reps = 5)),
        )
        assertTrue(engine.improvements(yesterday, history, now).isEmpty())
    }

    @Test
    fun trendFor_longWindow_comparesMediansOfFirstAndLastFourWeeks() {
        val days = listOf(0, 7, 14, 21, 28, 35, 42, 49, 56)
        val weights = listOf(100.0, 104.0, 108.0, 112.0, 116.0, 120.0, 124.0, 128.0, 132.0)
        val sessions = days.mapIndexed { index, dayOffset ->
            session(
                id = (index + 1).toLong(),
                date = dayOffset * day,
                sets = listOf(set(name = "Bench Press", weightKg = weights[index], reps = 5)),
            )
        }
        val trend = engine.trendFor(
            sessions = sessions,
            exerciseName = "Bench Press",
            nowEpochMillis = 60 * day,
            trendWeeks = 52,
            metric = PrTrendMetric.MAX_WEIGHT,
        )!!

        assertEquals(9, trend.points.size)
        assertTrue(trend.points.zipWithNext().all { (a, b) -> a.dateEpochMillis <= b.dateEpochMillis })
        assertEquals(PrTrendBasis.LAST_4_WEEKS_VS_FIRST_4_WEEKS, trend.basis)
        // İlk 4 hafta: 0,7,14,21 -> [100,104,108,112] medyan 106
        // Son 4 hafta: 35,42,49,56 -> [120,124,128,132] medyan 126
        assertEquals(106.0, trend.fromKg!!, 1e-9)
        assertEquals(126.0, trend.toKg!!, 1e-9)
        assertEquals(20.0, trend.deltaKg!!, 1e-9)
        assertEquals((20.0 / 106.0) * 100.0, trend.percentage!!, 1e-9)
        assertEquals(PrTrendMetric.MAX_WEIGHT, trend.metric)
        assertEquals(52, trend.windowWeeks)
    }

    @Test
    fun trendFor_shortWindow_usesHalvesThenFirstLastFallback() {
        val fourSessions = listOf(0, 4, 8, 12).mapIndexed { index, offset ->
            session(
                id = (index + 1).toLong(),
                date = offset * day,
                sets = listOf(set(name = "Squat", weightKg = listOf(100.0, 110.0, 120.0, 130.0)[index], reps = 5)),
            )
        }
        val halves = engine.trendFor(
            sessions = fourSessions,
            exerciseName = "Squat",
            nowEpochMillis = 14 * day,
            metric = PrTrendMetric.MAX_WEIGHT,
        )!!
        assertEquals(PrTrendBasis.SECOND_HALF_VS_FIRST_HALF, halves.basis)
        assertEquals(105.0, halves.fromKg!!, 1e-9)
        assertEquals(125.0, halves.toKg!!, 1e-9)
        assertEquals((20.0 / 105.0) * 100.0, halves.percentage!!, 1e-9)

        val twoSessions = fourSessions.take(2).map { it.copy(dateEpochMillis = it.dateEpochMillis * 3) }
        val firstLast = engine.trendFor(
            sessions = twoSessions,
            exerciseName = "Squat",
            nowEpochMillis = 30 * day,
            metric = PrTrendMetric.MAX_WEIGHT,
        )!!
        assertEquals(PrTrendBasis.LAST_VS_FIRST_SESSION, firstLast.basis)
        assertEquals(100.0, firstLast.fromKg!!, 1e-9)
        assertEquals(110.0, firstLast.toKg!!, 1e-9)
        assertEquals(10.0, firstLast.percentage!!, 1e-9)

        val oneSession = engine.trendFor(
            sessions = fourSessions.take(1),
            exerciseName = "Squat",
            nowEpochMillis = 14 * day,
            metric = PrTrendMetric.MAX_WEIGHT,
        )!!
        assertEquals(1, oneSession.points.size)
        assertNull(oneSession.percentage)
        assertNull(oneSession.fromKg)
        assertNull(oneSession.toKg)
        assertNull(oneSession.deltaKg)
        assertNull(oneSession.basis)
    }

    @Test
    fun trendFor_52WeekWindowAndE1RmMetric_useRpeAdjustedValues() {
        val sessions = listOf(
            // 52 hafta dışında (400 gün önce): trendde görünmez, all-time PR'da görünür.
            session(
                id = 1,
                date = 0L, // referans gün
                sets = listOf(set(name = "Bench Press", weightKg = 200.0, reps = 5, rpe = 8.0)),
            ),
            session(
                id = 2,
                date = 400 * day,
                sets = listOf(set(name = "Bench Press", weightKg = 100.0, reps = 5, rpe = 8.0)), // 123.33
            ),
            session(
                id = 3,
                date = 500 * day,
                sets = listOf(set(name = "Bench Press", weightKg = 110.0, reps = 5, rpe = 8.0)), // 135.67
            ),
        )
        val now = 501 * day
        val trend = engine.trendFor(
            sessions = sessions,
            exerciseName = "bench press",
            nowEpochMillis = now,
            trendWeeks = 52,
            metric = PrTrendMetric.E1RM,
        )!!
        assertEquals(2, trend.points.size)
        assertEquals(123.33, trend.points[0].valueKg, 0.001)
        assertEquals(135.67, trend.points[1].valueKg, 0.001)
        assertEquals(PrTrendBasis.LAST_4_WEEKS_VS_FIRST_4_WEEKS, trend.basis)
        assertEquals((135.67 - 123.33) / 123.33 * 100.0, trend.percentage!!, 0.02)
        assertEquals(PrTrendMetric.E1RM, trend.metric)

        // All-time PR, 52 hafta dışındaki 200 kg seti de hesaba katar.
        val record = engine.analyze(sessions, nowEpochMillis = now).single()
        assertEquals(200.0, record.bestWeightKg, 1e-9)
        assertEquals(246.67, record.bestE1RmKg!!, 0.01)
        assertEquals(2, record.trend52Weeks!!.points.size)

        // 0 hafta = tüm geçmiş; pencere sınırı uygulanmaz.
        val allTime = engine.trendFor(
            sessions = sessions,
            exerciseName = "bench press",
            nowEpochMillis = now,
            trendWeeks = 0,
            metric = PrTrendMetric.MAX_WEIGHT,
        )!!
        assertEquals(3, allTime.points.size)
    }

    @Test
    fun trendFor_usesBestSetPerSession() {
        val sessions = listOf(
            session(
                id = 1,
                date = day,
                sets = listOf(
                    set(name = "Squat", weightKg = 100.0, reps = 5),
                    set(name = "Squat", weightKg = 110.0, reps = 5),
                    set(name = "Squat", weightKg = 90.0, reps = 5),
                ),
            ),
            session(
                id = 2,
                date = 10 * day,
                sets = listOf(
                    set(name = "Squat", weightKg = 120.0, reps = 5),
                    set(name = "Squat", weightKg = 115.0, reps = 5),
                ),
            ),
        )
        val trend = engine.trendFor(
            sessions = sessions,
            exerciseName = "Squat",
            nowEpochMillis = 20 * day,
            metric = PrTrendMetric.MAX_WEIGHT,
        )!!
        assertEquals(2, trend.points.size)
        assertEquals(110.0, trend.points[0].valueKg, 1e-9)
        assertEquals(120.0, trend.points[1].valueKg, 1e-9)
    }

    @Test
    fun unitConversionsAndPercentageChange_areConsistent() {
        assertEquals(20.0, PersonalRecordEngine.percentageChange(120.0, 100.0), 1e-9)
        assertEquals(-20.0, PersonalRecordEngine.percentageChange(80.0, 100.0), 1e-9)
        assertEquals(0.0, PersonalRecordEngine.percentageChange(0.0, 0.0), 1e-9)
        assertEquals(100.0, PersonalRecordEngine.percentageChange(10.0, 0.0), 1e-9)
        assertEquals(-100.0, PersonalRecordEngine.percentageChange(0.0, 10.0), 1e-9)

        val kg = PersonalRecordEngine.kgFromPounds(185.0)
        assertEquals(83.91458845, kg, 0.001)
        assertEquals(185.0, PersonalRecordEngine.poundsFromKg(kg), 1e-6)
        assertEquals(100.0, PersonalRecordEngine.weightInUnit(100.0, WeightUnit.KG), 1e-9)
        assertEquals(220.462262, PersonalRecordEngine.weightInUnit(100.0, WeightUnit.LB), 0.001)
    }

    @Test
    fun computeRecords_isAliasForAnalyzeWithoutTrendParameters() {
        val sessions = listOf(
            session(id = 1, date = day, sets = listOf(set(name = "Squat", weightKg = 100.0, reps = 5))),
        )
        val viaCompute = engine.computeRecords(sessions, 5 * day)
        val viaAnalyze = engine.analyze(sessions, 5 * day)
        assertEquals(viaAnalyze, viaCompute)
    }

    private fun TrainingSetInput.toEntry(sessionId: Long, date: Long, order: Int = setOrder): RecordEntry =
        RecordEntry(
            exerciseKey = PersonalRecordEngine.exerciseKey(exerciseName),
            exerciseName = exerciseName.trim(),
            weightKg = weightKg,
            reps = reps,
            rpe = rpe,
            dateEpochMillis = date,
            dayIndex = PersonalRecordEngine.utcDayIndex(date),
            sessionId = sessionId,
            setOrder = order,
            source = copy(setOrder = order),
        )

    private fun List<TrainingSetInput>.toEntries(sessionId: Long, date: Long): List<RecordEntry> =
        mapIndexed { index, input -> input.toEntry(sessionId, date, index) }
}

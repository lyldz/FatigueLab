package com.fatiguelab.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EffortEngineTest {

    private val engine = EffortEngine()

    private fun set(
        name: String = "Squat",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        isWarmup: Boolean = false,
        isCompleted: Boolean = true,
        timestamp: Long = 0L,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup,
        isCompleted = isCompleted,
        timestampEpochMillis = timestamp,
    )

    private fun session(
        id: Long = 1L,
        date: Long = 0L,
        durationSeconds: Long? = null,
        sets: List<TrainingSetInput> = emptyList(),
        sessionRpe: Double? = null,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = date,
        durationSeconds = durationSeconds,
        sets = sets,
        sessionRpe = sessionRpe,
    )

    @Test
    fun estimateE1RmKg_appliesRpeAdjustedReserve() {
        // RPE 8 -> 2 RIR; 5 + 2 = 7 efektif tekrar -> 100 * (1 + 7/30) = 123.33
        assertEquals(123.33, engine.estimateE1RmKg(100.0, 5, 8.0)!!, 0.001)
        // RPE 10 -> 0 RIR; 5 efektif tekrar -> 116.67
        assertEquals(116.67, engine.estimateE1RmKg(100.0, 5, 10.0)!!, 0.001)
        // RPE 6 -> 4 RIR; 9 efektif tekrar -> 130.00
        assertEquals(130.0, engine.estimateE1RmKg(100.0, 5, 6.0)!!, 0.001)
        // RPE 9.5 -> 0.5 RIR; 5.5 efektif tekrar -> 118.33
        assertEquals(118.33, engine.estimateE1RmKg(100.0, 5, 9.5)!!, 0.001)
        // Tek tekrarda bile RIR eklenir (Epley RPE düzeltmesi).
        assertEquals(110.0, engine.estimateE1RmKg(100.0, 1, 8.0)!!, 0.001)
    }

    @Test
    fun estimateE1RmKg_defaultsToTwoRirWhenRpeMissingOrInvalid() {
        val withoutRpe = engine.estimateE1RmKg(100.0, 5, null)!!
        val withRpe8 = engine.estimateE1RmKg(100.0, 5, 8.0)!!
        assertEquals(withRpe8, withoutRpe, 1e-9)
        assertEquals(2.0, engine.reserveFor(null), 1e-9)
        assertEquals(2.0, engine.reserveFor(0.5), 1e-9)
        assertEquals(2.0, engine.reserveFor(11.0), 1e-9)
        assertEquals(2.0, engine.reserveFor(Double.NaN), 1e-9)
        assertEquals(2.0, engine.reserveFor(Double.POSITIVE_INFINITY), 1e-9)
        assertEquals(2.0, engine.reserveFor(0.0), 1e-9)
        assertEquals(2.5, engine.reserveFor(7.5), 1e-9)
        assertEquals(9.0, engine.reserveFor(1.0), 1e-9)
        assertNull(engine.validRpe(0.0))
        assertNull(engine.validRpe(10.5))
        assertEquals(10.0, engine.validRpe(10.0)!!, 1e-9)
        assertEquals(1.0, engine.validRpe(1.0)!!, 1e-9)
    }

    @Test
    fun estimateE1RmKg_enforcesTwelveRepCapAndRejectsInvalidValues() {
        // 12 tekrar sınırdır; 12 + 2 RIR = 14 efektif tekrar -> 146.67.
        assertEquals(146.67, engine.estimateE1RmKg(100.0, 12, 8.0)!!, 0.001)
        assertNull("13 tekrar e1RM hesabına girmemeli", engine.estimateE1RmKg(100.0, 13, 8.0))
        assertNull(engine.estimateE1RmKg(100.0, 13, 10.0))
        assertNull(engine.estimateE1RmKg(100.0, 0, 8.0))
        assertNull(engine.estimateE1RmKg(100.0, -1, 8.0))
        assertNull(engine.estimateE1RmKg(0.0, 5, 8.0))
        assertNull(engine.estimateE1RmKg(-50.0, 5, 8.0))
        assertNull(engine.estimateE1RmKg(Double.NaN, 5, 8.0))
        assertNull(engine.estimateE1RmKg(Double.POSITIVE_INFINITY, 5, 8.0))
    }

    @Test
    fun e1rmHistory_usesBestWorkingSetPerSessionAndNormalizesNames() {
        val day = EffortEngine.DAY_MILLIS
        val sessions = listOf(
            session(
                id = 1,
                date = 10 * day,
                sets = listOf(
                    set(name = "  Squat ", weightKg = 100.0, reps = 5, rpe = 8.0), // 123.33
                    set(name = "squat", weightKg = 110.0, reps = 3, rpe = 8.0), // 128.33
                    set(name = "Squat", weightKg = 300.0, reps = 5, rpe = 8.0, isWarmup = true),
                    set(name = "Squat", weightKg = 200.0, reps = 5, rpe = 8.0, isCompleted = false),
                    set(name = "Squat", weightKg = 150.0, reps = 13, rpe = 8.0), // >12, yok sayılır
                ),
            ),
            session(
                id = 2,
                date = 20 * day,
                sets = listOf(
                    set(name = "SQUAT", weightKg = 100.0, reps = 1, rpe = 10.0), // 103.33
                    set(name = "Bench Press", weightKg = 80.0, reps = 5, rpe = 8.0), // 98.67
                ),
            ),
        )

        val history = engine.e1rmHistory(sessions)
        assertEquals(setOf("squat", "bench press"), history.keys)
        val squat = history.getValue("squat")
        assertEquals(2, squat.size)
        assertEquals(10 * day, squat[0].dateEpochMillis)
        assertEquals(128.33, squat[0].valueKg, 0.001)
        assertEquals(20 * day, squat[1].dateEpochMillis)
        assertEquals(103.33, squat[1].valueKg, 0.001)
        assertEquals(1, history.getValue("bench press").size)
        assertEquals(98.67, history.getValue("bench press")[0].valueKg, 0.001)
    }

    @Test
    fun priorBest_usesOnlyLast180DaysAndStrictlyEarlierEntries() {
        val day = EffortEngine.DAY_MILLIS
        val at = 200 * day
        val history = mapOf(
            "squat" to listOf(
                E1RmPoint(at - 181 * day, 150.0), // pencere dışı
                E1RmPoint(at - 180 * day, 140.0), // tam sınır, dahil
                E1RmPoint(at - 10 * day, 130.0),
                E1RmPoint(at, 999.0), // aynı an, referans değil
                E1RmPoint(at + 1, 888.0), // gelecek
            ),
        )

        assertEquals(140.0, engine.priorBest(history, "squat", at), 1e-9)
        assertEquals(0.0, engine.priorBest(history, "bench press", at), 1e-9)
        assertEquals(0.0, engine.priorBest(emptyMap(), "squat", at), 1e-9)
        // 1 ms sonra "aynı an" noktası (999) artık geçmiş sayılır.
        assertEquals(999.0, engine.priorBest(history, "squat", at + 1), 1e-9)
        // 181 gün sonra 180 günlük pencere tüm noktaların gerisine düşer -> 0.
        assertEquals(0.0, engine.priorBest(history, "squat", at + 181 * day), 1e-9)
    }

    @Test
    fun scoreSession_loggedRpe_matchesReferenceFormulaWithEstimatedDuration() {
        val sets = listOf(
            set(weightKg = 100.0, reps = 5, rpe = 8.0),
            set(weightKg = 100.0, reps = 5, rpe = 8.0),
            set(weightKg = 100.0, reps = 5, rpe = 9.0),
            set(weightKg = 100.0, reps = 5, rpe = 9.0),
        )
        val result = engine.scoreSession(session(sets = sets), emptyMap())

        // En sert yarı: [9,9] ort=9; hardSets=4 -> log2(4/8)=-1 -> 7.2-0.8=6.4
        assertEquals(6.4, result.intensityCr10, 1e-6)
        assertEquals(64, result.score)
        assertEquals(10.0, result.minutes!!, 1e-9)
        assertEquals(EffortDurationSource.ESTIMATED_FROM_SETS, result.durationSource)
        assertEquals(64, result.load)
        assertEquals(EffortSource.MEASURED, result.source)
        assertEquals(EffortEvidence.SETS, result.evidence)
        assertEquals(6.4, result.modelIntensityCr10, 1e-6)
        assertEquals(6.4, result.uncalibratedIntensityCr10, 1e-6)
        assertTrue(result.inputs.any { it.label == "Hardest half of sets" && it.value == "9.0 / 10" })
        assertTrue(result.inputs.any { it.label == "Hard sets" && it.value == "4" })
        assertTrue(result.inputs.any { it.label == "Sets measured" && it.value == "4 of 4" })
    }

    @Test
    fun scoreSession_recordedDuration_drivesFosterLoad() {
        val sets = List(4) { set(weightKg = 100.0, reps = 5, rpe = 8.0) }
        val result = engine.scoreSession(
            session(durationSeconds = 3600L, sets = sets),
            emptyMap(),
        )
        // hardHalf=8; hardSets=4 -> 6.4-0.8=5.6; 60 dk * 5.6 = 336
        assertEquals(5.6, result.intensityCr10, 1e-6)
        assertEquals(56, result.score)
        assertEquals(60.0, result.minutes!!, 1e-9)
        assertEquals(EffortDurationSource.RECORDED, result.durationSource)
        assertEquals(336, result.load)
    }

    @Test
    fun scoreSession_unratedFirstSession_fallsBackToRoughEstimate() {
        val sets = List(4) { set(weightKg = 100.0, reps = 5, rpe = null) }
        val result = engine.scoreSession(session(sets = sets), emptyMap())

        // Referans yok -> kaba model: liftingIntensity(7.5, 4) = 6.0 - 0.8 = 5.2
        assertEquals(5.2, result.intensityCr10, 1e-6)
        assertEquals(52, result.score)
        assertEquals(52, result.load)
        assertEquals(10.0, result.minutes!!, 1e-9)
        assertEquals(EffortSource.ROUGH, result.source)
        assertEquals(EffortEvidence.ROUGH, result.evidence)
        assertTrue(result.inputs.first().label == "Working sets")
        assertTrue(result.inputs.first().note.contains("no set had a known effort"))
        assertTrue(result.inputs.any { it.value == "7.5 / 10" })
    }

    @Test
    fun scoreSession_unratedSecondSession_infersEffortFromPriorE1Rm() {
        val day = EffortEngine.DAY_MILLIS
        val first = session(
            id = 1,
            date = 0L,
            sets = List(4) { set(weightKg = 100.0, reps = 5, rpe = 8.0) },
        )
        val second = session(
            id = 2,
            date = 7 * day,
            sets = List(4) { set(weightKg = 100.0, reps = 5, rpe = null) },
        )
        val analysis = engine.scoreAll(listOf(first, second))
        val result = analysis.bySessionId.getValue(2L)

        assertEquals(EffortSource.MEASURED, result.source)
        assertEquals(EffortEvidence.SETS, result.evidence)
        // RIR ≈ 2 -> set eforu ≈ 8.0; hardHalf=8, hardSets=4 -> 5.6
        assertEquals(5.6, result.intensityCr10, 1e-6)
        assertEquals(56, result.score)
        assertEquals(56, result.load)
        val note = result.inputs.first { it.label == "Hardest half of sets" }.note
        assertTrue(note, note.contains("reps left vs your e1RM"))
    }

    @Test
    fun scoreSession_partialUnratedMeasurements_useRoughOnlyWhenInsufficient() {
        // 4 set: 2 loglu RPE + 2 referanssız -> measured=2 < 3 -> rough
        val mixedTooFew = session(
            sets = listOf(
                set(rpe = 9.0),
                set(rpe = 9.0),
                set(rpe = null),
                set(rpe = null),
            ),
        )
        val rough = engine.scoreSession(mixedTooFew, emptyMap())
        assertEquals(EffortSource.ROUGH, rough.source)
        assertEquals(EffortEvidence.ROUGH, rough.evidence)
        assertEquals(5.2, rough.intensityCr10, 1e-6)
        assertTrue(
            rough.inputs.first().note.contains("2 with a known effort, too few to measure"),
        )

        // 6 set: 2 loglu + 4 referanssız -> measured=2 < 3 -> rough
        val sixWithTwo = session(
            sets = List(2) { set(rpe = 9.0) } + List(4) { set(rpe = null) },
        )
        assertEquals(EffortSource.ROUGH, engine.scoreSession(sixWithTwo, emptyMap()).source)

        // 6 set: 3 loglu + 3 referanssız -> measured=3, oran=1/2 -> ölçülmüş yol
        val sixWithThree = session(
            sets = List(3) { set(rpe = 9.0) } + List(3) { set(rpe = null) },
        )
        val measured = engine.scoreSession(sixWithThree, emptyMap())
        assertEquals(EffortSource.MEASURED, measured.source)
        assertEquals(EffortEvidence.SETS, measured.evidence)
        // efforts [9,9,9]: hardHalf=9; hardSets=3*(6/3)=6; 7.2 + 0.8*log2(6/8)=6.868
        assertEquals(6.9, measured.intensityCr10, 1e-6)
        assertEquals(69, measured.score)
        assertEquals(15.0, measured.minutes!!, 1e-9) // 6 set * 2.5 dk
        assertEquals(104, measured.load) // round(15 * 6.9)
    }

    @Test
    fun scoreSession_warmupAndIncompleteSets_areExcludedFromModel() {
        val session = session(
            sets = listOf(
                set(rpe = 8.0, isWarmup = true),
                set(rpe = 8.0, isCompleted = false),
                set(rpe = 8.0),
                set(rpe = 8.0),
            ),
        )
        val result = engine.scoreSession(session, emptyMap())
        // 2 çalışma seti: hardHalf=8, hardSets=2 -> 6.4 + 0.8*log2(2/8)=6.4-1.6 clamp(-1)-> -0.8 => 5.6
        assertEquals(5.6, result.intensityCr10, 1e-6)
        assertEquals(5.0, result.minutes!!, 1e-9) // 2 * 2.5
        assertEquals(28, result.load)
        assertTrue(result.inputs.any { it.value == "2 of 2" })
    }

    @Test
    fun scoreSession_wholeSessionRatingOverridesModel() {
        val sets = List(4) { set(weightKg = 100.0, reps = 5, rpe = 8.0) }
        val rated = engine.scoreSession(
            session(durationSeconds = 3600L, sets = sets, sessionRpe = 8.0),
            emptyMap(),
        )
        assertEquals(EffortSource.RATED, rated.source)
        assertEquals(EffortEvidence.SETS, rated.evidence)
        assertEquals(8.0, rated.intensityCr10, 1e-9)
        assertEquals(80, rated.score)
        assertEquals(480, rated.load) // 60 * 8
        assertEquals(5.6, rated.modelIntensityCr10, 1e-6)
        assertEquals(5.6, rated.uncalibratedIntensityCr10, 1e-6)

        val ratedWithoutSets = engine.scoreSession(
            session(durationSeconds = 1800L, sessionRpe = 7.0),
            emptyMap(),
        )
        assertEquals(EffortSource.RATED, ratedWithoutSets.source)
        assertEquals(EffortEvidence.ROUGH, ratedWithoutSets.evidence)
        assertEquals(7.0, ratedWithoutSets.intensityCr10, 1e-9)
        assertEquals(70, ratedWithoutSets.score)
        assertEquals(210, ratedWithoutSets.load) // 30 * 7
        assertEquals(5.5, ratedWithoutSets.modelIntensityCr10, 1e-6) // 6.0 + (-0.5)
    }

    @Test
    fun scoreSession_invalidWholeSessionRating_isIgnored() {
        val sets = listOf(set(rpe = 7.5))
        for (invalid in listOf(10.5, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val result = engine.scoreSession(session(sets = sets, sessionRpe = invalid), emptyMap())
            assertFalse("Geçersiz puan $invalid RATED olmamalı", result.source == EffortSource.RATED)
        }
    }

    @Test
    fun scoreSession_withoutSets_usesStrengthPriorAndDurationAdjustment() {
        val noDuration = engine.scoreSession(session(), emptyMap())
        assertEquals(6.0, noDuration.intensityCr10, 1e-9)
        assertEquals(60, noDuration.score)
        assertNull(noDuration.load)
        assertNull(noDuration.minutes)
        assertNull(noDuration.durationSource)
        assertEquals(EffortSource.ROUGH, noDuration.source)
        assertEquals(EffortEvidence.ROUGH, noDuration.evidence)
        assertTrue(noDuration.inputs.any { it.label == "Typical effort" && it.value == "6.0 / 10" })

        val thirtyMinutes = engine.scoreSession(session(durationSeconds = 1800L), emptyMap())
        assertEquals(5.5, thirtyMinutes.intensityCr10, 1e-9) // 6.0 - 0.5
        assertEquals(55, thirtyMinutes.score)
        assertEquals(165, thirtyMinutes.load) // 30 * 5.5
        assertEquals(EffortDurationSource.RECORDED, thirtyMinutes.durationSource)
        assertTrue(thirtyMinutes.inputs.any { it.label == "Duration" && it.note == "-0.5 for length" })

        val oneHour = engine.scoreSession(session(durationSeconds = 3600L), emptyMap())
        assertEquals(6.0, oneHour.intensityCr10, 1e-9)
        assertEquals(360, oneHour.load)

        val twoHours = engine.scoreSession(session(durationSeconds = 7200L), emptyMap())
        assertEquals(6.5, twoHours.intensityCr10, 1e-9)
        assertEquals(780, twoHours.load)

        val fourHours = engine.scoreSession(session(durationSeconds = 14400L), emptyMap())
        assertEquals(7.0, fourHours.intensityCr10, 1e-9) // +1.0 üst sınır
    }

    @Test
    fun scoreSession_clampsExtremeIntensities() {
        val eightSets = engine.scoreSession(
            session(sets = List(8) { set(rpe = 10.0) }),
            emptyMap(),
        )
        assertEquals(8.0, eightSets.intensityCr10, 1e-6)
        assertTrue(eightSets.intensityCr10 <= 10.0)

        val sixteenSets = engine.scoreSession(
            session(sets = List(16) { set(rpe = 10.0) }),
            emptyMap(),
        )
        assertEquals(8.8, sixteenSets.intensityCr10, 1e-6)

        val oneEasy = engine.scoreSession(session(sets = listOf(set(rpe = 4.0))), emptyMap())
        assertEquals(2.4, oneEasy.intensityCr10, 1e-6)
        assertEquals(24, oneEasy.score)
    }

    @Test
    fun scoreAll_returnsOrderedResultsMapAndHistory() {
        val day = EffortEngine.DAY_MILLIS
        val sessions = listOf(
            session(id = 10, date = day, sets = List(4) { set(rpe = 8.0) }),
            session(id = 20, date = 2 * day, sets = List(4) { set(rpe = 8.0) }),
            session(id = 30, date = 3 * day, durationSeconds = 3600L, sets = emptyList(), sessionRpe = 9.0),
        )
        val analysis = engine.scoreAll(sessions)
        assertEquals(listOf(10L, 20L, 30L), analysis.results.map { it.sessionId })
        assertEquals(setOf(10L, 20L, 30L), analysis.bySessionId.keys)
        assertEquals(2, analysis.e1rmHistory.getValue("squat").size)
        assertEquals(56, analysis.bySessionId.getValue(10L).score)
        assertEquals(90, analysis.bySessionId.getValue(30L).score)
        assertEquals(9 * 60, analysis.bySessionId.getValue(30L).load)
    }

    @Test
    fun scoreAll_emptyList_returnsEmptyAnalysis() {
        val analysis = engine.scoreAll(emptyList())
        assertTrue(analysis.results.isEmpty())
        assertTrue(analysis.bySessionId.isEmpty())
        assertTrue(analysis.e1rmHistory.isEmpty())
    }

    @Test
    fun liftingIntensityAndDurationAdjustment_matchReferenceFormulas() {
        assertEquals(5.2, engine.liftingIntensity(7.5, 4.0), 1e-9)
        assertEquals(6.4, engine.liftingIntensity(8.0, 8.0), 1e-9)
        assertEquals(8.8, engine.liftingIntensity(10.0, 16.0), 1e-9)
        assertEquals(2.4, engine.liftingIntensity(4.0, 1.0), 1e-9)
        // log2 üst sınırı 1.5: 10*0.8 + 1.2 = 9.2; alt sınır 0.
        assertEquals(9.2, engine.liftingIntensity(10.0, 1000.0), 1e-9)
        assertEquals(0.0, engine.liftingIntensity(0.0, 0.1), 1e-9)

        assertEquals(-0.5, engine.durationAdjustment(30.0), 1e-9)
        assertEquals(0.0, engine.durationAdjustment(60.0), 1e-9)
        assertEquals(0.5, engine.durationAdjustment(120.0), 1e-9)
        assertEquals(1.0, engine.durationAdjustment(240.0), 1e-9)
        assertEquals(-0.5, engine.durationAdjustment(15.0), 1e-9)
        assertEquals(0.0, engine.durationAdjustment(null), 1e-9)
        assertEquals(0.0, engine.durationAdjustment(0.0), 1e-9)
        assertEquals(0.0, engine.durationAdjustment(Double.NaN), 1e-9)

        assertEquals(360, engine.fosterLoad(8.0, 45.0))
        assertEquals(0, engine.fosterLoad(8.0, 0.0))
        assertEquals(0, engine.fosterLoad(Double.NaN, 45.0))
        assertEquals(450, engine.fosterLoad(15.0, 45.0)) // 10'a kırpılır
    }

    @Test
    fun workingSetPredicate_excludesWarmupAndIncompleteButKeepsAssisted() {
        assertTrue(EffortEngine.isWorkingSet(set()))
        assertFalse(EffortEngine.isWorkingSet(set(isWarmup = true)))
        assertFalse(EffortEngine.isWorkingSet(set(isCompleted = false)))
        val assisted = set().copy(isAssisted = true)
        assertTrue(
            "Assisted setler efor ölçümünde çalışma seti sayılır",
            EffortEngine.isWorkingSet(assisted),
        )
        assertNotNull(engine.estimateE1RmKg(100.0, 5, 8.0))
    }
}

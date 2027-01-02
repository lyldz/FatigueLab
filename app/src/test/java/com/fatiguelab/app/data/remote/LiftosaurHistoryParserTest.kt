package com.fatiguelab.app.data.remote

import com.fatiguelab.app.domain.model.WeightMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class LiftosaurHistoryParserTest {

    private val parser = LiftosaurHistoryParser()

    @Test
    fun parsesFullHistoryText_metadataExercisesSetsWarmupRpeAndTonnage() {
        val text = """
            2026-03-01T10:00:00Z / program: "5/3/1" / dayName: "Squat Day" / week: 1 / dayInWeek: 1 / duration: 3600s / exercises: {
              Squat, Barbell / 3x5 185lb @8 / warmup: 1x5 95lb, 1x3 135lb / target: 3x5 185lb 120s
              Leg Press / 3x10 200kg @7.5
            }
        """.trimIndent()

        val record = parser.parse("42", text)

        assertEquals("42", record.remoteId)
        assertEquals(Instant.parse("2026-03-01T10:00:00Z").toEpochMilli(), record.dateEpochMillis)
        assertEquals("5/3/1", record.programName)
        assertEquals("Squat Day", record.dayName)
        assertEquals(1, record.week)
        assertEquals(1, record.dayInWeek)
        assertEquals(3600L, record.durationSeconds)

        assertEquals(2, record.exercises.size)
        val squat = record.exercises[0]
        assertEquals("Squat", squat.name)
        assertEquals("Barbell", squat.equipment)
        // "3x5 185lb" → 3 çalışma seti; warmup "1x5 95lb, 1x3 135lb" → 2 ısınma seti
        assertEquals(5, squat.sets.size)
        assertEquals(listOf(0, 1, 2, 3, 4), squat.sets.map { it.setOrder })

        // "3x5 185lb @8" → set adedi 3, tekrar 5, RPE 8
        for (index in 0..2) {
            val working = squat.sets[index]
            assertEquals(5, working.reps)
            assertEquals(185.0 * WeightMath.LB_TO_KG, working.weightKg, 0.02)
            assertEquals("185lb", working.weightRaw)
            assertEquals(8.0, working.rpe!!, 0.0001)
            assertEquals(false, working.isWarmup)
        }

        // "warmup: 1x5 95lb, 1x3 135lb" → iki ayrı ısınma seti
        assertTrue(squat.sets[3].isWarmup)
        assertEquals(5, squat.sets[3].reps)
        assertEquals(95.0 * WeightMath.LB_TO_KG, squat.sets[3].weightKg, 0.02)
        assertNull(squat.sets[3].rpe)

        assertTrue(squat.sets[4].isWarmup)
        assertEquals(3, squat.sets[4].reps)
        assertEquals(135.0 * WeightMath.LB_TO_KG, squat.sets[4].weightKg, 0.02)

        val legPress = record.exercises[1]
        assertEquals("Leg Press", legPress.name)
        assertNull(legPress.equipment)
        // "3x10 200kg" → 3 set × 10 tekrar
        assertEquals(3, legPress.sets.size)
        assertTrue(legPress.sets.all { it.reps == 10 && it.weightKg == 200.0 && it.rpe == 7.5 })
        val legSet = legPress.sets.first()
        assertEquals("200kg", legSet.weightRaw)

        // Isınma setleri hariç tonaj: 3*5*185lb(kg) + 3*10*200kg
        val expectedTonnage = 3 * 5 * WeightMath.round2(185.0 * WeightMath.LB_TO_KG) + 3 * 10 * 200.0
        assertEquals(expectedTonnage, record.totalTonnageKg, 2.0)
        assertEquals(6, record.workingSets.size)
    }

    @Test
    fun parsesSpaceSeparatedOffsetDateAndLegacyDayField() {
        val text = """
            2025-03-01 10:00:00 +00:00 / program: "My Program" / dayName: "Push Day" / day: 2 / exercises: {
              Bench Press / 3x8 80kg
            }
        """.trimIndent()

        val record = parser.parse("7", text)

        assertEquals(Instant.parse("2025-03-01T10:00:00Z").toEpochMilli(), record.dateEpochMillis)
        assertEquals("My Program", record.programName)
        assertEquals("Push Day", record.dayName)
        assertEquals(2, record.dayInWeek)
        assertNull(record.week)
        val benchSets = record.exercises.single().sets
        // "3x8 80kg" → 3 set × 8 tekrar
        assertEquals(3, benchSets.size)
        assertTrue(benchSets.all { it.reps == 8 && it.weightKg == 80.0 })
    }

    @Test
    fun parsesRpeDecimalsAmrapAndRepRanges() {
        val text = """
            2026-03-01T10:00:00Z / exercises: {
              Squat, Barbell / 1x5 200lb @8.5, 1x5 200lb @8+, 1x5-8 180lb @7, 1x5|3 90kg
            }
        """.trimIndent()

        val sets = parser.parse("1", text).exercises.single().sets

        assertEquals(4, sets.size)
        assertEquals(8.5, sets[0].rpe!!, 0.0001)
        assertEquals(8.0, sets[1].rpe!!, 0.0001)
        assertEquals(7.0, sets[2].rpe!!, 0.0001)
        assertEquals(8, sets[2].reps)
        assertEquals(90.0, sets[3].weightKg, 0.0001)
        // `1x5|3` → completedReps 5 + completedRepsLeft 3
        assertEquals(8, sets[3].reps)
    }

    @Test
    fun completedSets_takePriorityOverTargetSection() {
        val text = """
            2026-03-01T10:00:00Z / exercises: {
              Squat, Barbell / 3x4 190lb @9 / target: 3x5 185lb @8
            }
        """.trimIndent()

        val sets = parser.parse("3", text).exercises.single().sets

        assertEquals(3, sets.size)
        assertTrue(sets.all { it.reps == 4 && it.rpe == 9.0 })
        assertEquals(190.0 * WeightMath.LB_TO_KG, sets.first().weightKg, 0.02)
    }

    @Test
    fun unilateralReps_sumBothSidesIncludingWarmup() {
        val text = """
            2026-03-01T10:00:00Z / exercises: {
              Bulgarian Split Squat, Dumbbell / 3x8|7 20kg / warmup: 1x10|10 10kg
            }
        """.trimIndent()

        val sets = parser.parse("4", text).exercises.single().sets
        val working = sets.filter { !it.isWarmup }
        val warmup = sets.filter { it.isWarmup }

        assertEquals(3, working.size)
        assertTrue(working.all { it.reps == 15 && it.weightKg == 20.0 })
        assertEquals(1, warmup.size)
        assertEquals(20, warmup.single().reps)
    }

    @Test
    fun handlesBodyweightTimedSetsCommentsAndTargetOnlySections() {
        val text = """
            2026-03-01T10:00:00Z / exercises: {
              // yorum satırı
              Hanging Knee Raise / 3x12
              Plank / 60s / target: 60s
              Pull Up / 3x8 / target: 3x10
              Target Only / target: 3x5 100kg
            }
        """.trimIndent()

        val record = parser.parse("2", text)

        assertEquals(4, record.exercises.size)
        val kneeRaise = record.exercises[0]
        assertEquals("Hanging Knee Raise", kneeRaise.name)
        assertEquals(3, kneeRaise.sets.size)
        assertTrue(kneeRaise.sets.all { it.weightKg == 0.0 && it.reps == 12 })

        val plank = record.exercises[1]
        assertEquals(1, plank.sets.size)
        assertEquals(0, plank.sets.single().reps)
        assertEquals(0.0, plank.sets.single().weightKg, 0.0001)

        val pullUp = record.exercises[2]
        assertEquals(3, pullUp.sets.size)
        assertTrue(pullUp.sets.all { it.reps == 8 && it.weightKg == 0.0 })

        val targetOnly = record.exercises[3]
        assertTrue("Sadece target içeren bölüm çalışma seti sayılmamalı", targetOnly.sets.isEmpty())
    }

    @Test
    fun blankAndMalformedText_returnsSafeEmptyRecord() {
        val blank = parser.parse("9", "   ")
        assertEquals("9", blank.remoteId)
        assertEquals(0L, blank.dateEpochMillis)
        assertTrue(blank.exercises.isEmpty())
        assertEquals(0.0, blank.totalTonnageKg, 0.0001)

        val malformed = parser.parse("10", "bu geçerli bir Liftoscript Workouts kaydı değil")
        assertTrue(malformed.exercises.isEmpty())

        val invalidSets = parser.parse(
            "11",
            "2026-03-01T10:00:00Z / exercises: {\n  Squat / ??? / 1x0\n}",
        )
        assertTrue(invalidSets.exercises.single().sets.isEmpty())
    }

    @Test
    fun parseDateEpochMillis_supportsMultipleFormatsAndRejectsInvalid() {
        assertEquals(
            Instant.parse("2026-03-01T10:00:00Z").toEpochMilli(),
            LiftosaurHistoryParser.parseDateEpochMillis("2026-03-01T10:00:00Z"),
        )
        assertEquals(
            Instant.parse("2025-03-01T10:00:00Z").toEpochMilli(),
            LiftosaurHistoryParser.parseDateEpochMillis("2025-03-01 10:00:00 +00:00"),
        )
        assertEquals(
            Instant.parse("2025-03-01T10:00:00Z").toEpochMilli(),
            LiftosaurHistoryParser.parseDateEpochMillis("2025-03-01 10:00:00"),
        )
        assertEquals(
            Instant.parse("2026-03-01T00:00:00Z").toEpochMilli(),
            LiftosaurHistoryParser.parseDateEpochMillis("2026-03-01"),
        )
        assertEquals(1_700_000_000_000L, LiftosaurHistoryParser.parseDateEpochMillis("1700000000000"))
        assertNull(LiftosaurHistoryParser.parseDateEpochMillis("geçersiz"))
        assertNull(LiftosaurHistoryParser.parseDateEpochMillis(null))
        assertNull(LiftosaurHistoryParser.parseDateEpochMillis(""))
    }

    @Test
    fun weightMath_convertsAndEstimatesOneRepMaxDeterministically() {
        assertEquals(0.45359237, WeightMath.toKg(1.0, com.fatiguelab.app.domain.model.WeightUnit.LB), 1e-9)
        assertEquals(100.0, WeightMath.toKg(100.0, com.fatiguelab.app.domain.model.WeightUnit.KG), 1e-9)
        assertEquals(83.91, WeightMath.parseWeightToKg("185 lb")!!, 0.01)
        assertEquals(140.0, WeightMath.parseWeightToKg("140kg")!!, 0.0001)
        assertNull(WeightMath.parseWeightToKg("yok"))
        assertNull(WeightMath.parseWeightToKg(null))

        assertEquals(116.67, WeightMath.estimateOneRepMaxKg(100.0, 5)!!, 0.01)
        assertEquals(100.0, WeightMath.estimateOneRepMaxKg(100.0, 1)!!, 0.01)
        assertNull(WeightMath.estimateOneRepMaxKg(0.0, 5))
        assertNull(WeightMath.estimateOneRepMaxKg(100.0, 0))
    }
}

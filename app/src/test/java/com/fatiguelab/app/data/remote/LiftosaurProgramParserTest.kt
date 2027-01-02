package com.fatiguelab.app.data.remote

import com.fatiguelab.app.domain.model.ProgramPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiftosaurProgramParserTest {

    private val parser = LiftosaurProgramParser()

    @Test
    fun parsesExplicitPhaseWeekDayHeadingsAndDayName() {
        val program = """
            # Phase 2
            # Week 5
            ## Day 4 — Alt & Üst Vücut Hipertrofi
            Squat / 3x8 / 100kg
        """.trimIndent()

        val position = parser.parsePosition(program, programName = "Alt & Üst Vücut Hipertrofi")

        assertEquals(2, position.phase)
        assertEquals(5, position.week)
        assertEquals(4, position.day)
        assertEquals("Alt & Üst Vücut Hipertrofi", position.dayName)
        assertEquals(
            "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
            position.rawLabel,
        )
    }

    @Test
    fun parsesTurkishHeadingsAndOrdinalForms() {
        val program = """
            # 2. Faz - Kuvvet Bloğu
            # 5. Hafta
            ## 4. Gün — Alt & Üst Vücut Hipertrofi
        """.trimIndent()

        val position = parser.parsePosition(program)

        assertEquals(2, position.phase)
        assertEquals(5, position.week)
        assertEquals(4, position.day)
        assertEquals("Alt & Üst Vücut Hipertrofi", position.dayName)
    }

    @Test
    fun parsesTurkishKeywordHeadingsWithColonAndDash() {
        val program = """
            # Faz: 3
            # Hafta: 9
            ## Gün: 2 - İtiş Hareketleri
        """.trimIndent()

        val position = parser.parsePosition(program)

        assertEquals(3, position.phase)
        assertEquals(9, position.week)
        assertEquals(2, position.day)
        assertEquals("İtiş Hareketleri", position.dayName)
    }

    @Test
    fun parsesMultipleFieldsOnSingleLine() {
        val program = "# Week 6 • Phase 2 • Day 3 - Pull Day\nBench Press / 3x5 / 80kg"

        val position = parser.parsePosition(program)

        assertEquals(2, position.phase)
        assertEquals(6, position.week)
        assertEquals(3, position.day)
        assertEquals("Pull Day", position.dayName)
    }

    @Test
    fun derivesPhaseFromWeekWhenPhaseHeadingMissing() {
        val position = parser.parsePosition("# Week 5\n## Day 4 - Lower Body")

        assertEquals("Hafta 5 → Faz 2 (4 haftalık mezosikl)", 2, position.phase)
        assertEquals(5, position.week)
        assertEquals(4, position.day)
        assertEquals("Lower Body", position.dayName)
    }

    @Test
    fun weekOneToFour_allMapToPhaseOne() {
        for (week in 1..4) {
            val position = parser.parsePosition("# Week $week\n## Day 1")
            assertEquals("Hafta $week → Faz 1", 1, position.phase)
        }
        for (week in 5..8) {
            val position = parser.parsePosition("# Week $week\n## Day 1")
            assertEquals("Hafta $week → Faz 2", 2, position.phase)
        }
    }

    @Test
    fun parsesDayInWeekMetadataAndPlainDayHeading() {
        val program = """
            week: 7
            dayInWeek: 2
            dayName: "Çekiş Günü"
            Squat / 3x5 / 120kg
        """.trimIndent()

        val position = parser.parsePosition(program)

        assertEquals(2, position.phase)
        assertEquals(7, position.week)
        assertEquals(2, position.day)
        assertEquals("Çekiş Günü", position.dayName)
    }

    @Test
    fun missingFields_fallBackToSafeDefaults() {
        val position = parser.parsePosition(null)

        assertEquals(ProgramPosition.DEFAULT_PROGRAM_NAME, position.programName)
        assertEquals(1, position.phase)
        assertEquals(1, position.week)
        assertEquals(1, position.day)
        assertNull(position.dayName)
        assertEquals("Faz 1 • Hafta 1 • Gün 1", position.rawLabel)
    }

    @Test
    fun blankOrInvalidProgramText_fallsBackToDefaults() {
        val position = parser.parsePosition("   \n\n  ")

        assertEquals(1, position.phase)
        assertEquals(1, position.week)
        assertEquals(1, position.day)
        assertNull(position.dayName)
    }

    @Test
    fun invalidZeroOrNegativeValues_areSanitized() {
        val position = parser.parsePosition("# Week 0\n## Day 0", programName = "  ")

        assertEquals(1, position.week)
        assertEquals(1, position.day)
        assertEquals(1, position.phase)
        assertEquals(ProgramPosition.DEFAULT_PROGRAM_NAME, position.programName)
    }

    @Test
    fun latestWorkoutHint_overridesWeekDayAndDayNameButPhaseDerivedFromWeek() {
        val program = "# Week 1\n## Day 1 - Upper Body"
        val hint = parser.parseHistoryHeader(
            "2026-03-01T10:00:00Z / program: \"5/3/1\" / dayName: \"Alt & Üst Vücut Hipertrofi\" / week: 5 / dayInWeek: 4 / duration: 3600s / exercises: {}",
        )

        val position = parser.parsePosition(program, latestWorkout = hint)

        assertEquals("5/3/1", position.programName)
        assertEquals(2, position.phase)
        assertEquals(5, position.week)
        assertEquals(4, position.day)
        assertEquals("Alt & Üst Vücut Hipertrofi", position.dayName)
        assertEquals(
            "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
            position.rawLabel,
        )
    }

    @Test
    fun explicitPhaseInHintOverridesDerivedPhase() {
        val hint = parser.parseHistoryHeader(
            "2026-03-01T10:00:00Z / program: \"P\" / week: 5 / dayInWeek: 2 / phase: 3 / exercises: {}",
        )
        val position = parser.parsePosition(null, latestWorkout = hint)

        assertEquals(3, position.phase)
        assertEquals(5, position.week)
        assertEquals(2, position.day)
    }

    @Test
    fun historyHeader_parsesEnglishAndTurkishMetadata() {
        val english = parser.parseHistoryHeader(
            "2025-03-01 10:00:00 +00:00 / program: \"My Program\" / dayName: \"Push Day\" / week: 1 / dayInWeek: 3 / exercises: {\n  Squat / 3x5 100lb\n}",
        )
        assertEquals("My Program", english.programName)
        assertEquals("Push Day", english.dayName)
        assertEquals(1, english.week)
        assertEquals(3, english.dayInWeek)

        val legacyDay = parser.parseHistoryHeader(
            "2026-11-10T10:00:00Z / program: \"GZCLP\" / day: 2 / exercises: {}",
        )
        assertEquals("GZCLP", legacyDay.programName)
        assertEquals(2, legacyDay.dayInWeek)
        assertNull(legacyDay.dayName)
    }

    @Test
    fun programNameFallbackOrder_prefersArgumentThenHintThenDefault() {
        val hint = com.fatiguelab.app.domain.model.WorkoutPositionHint(programName = "Hint Program")
        assertEquals("Arg Program", parser.parsePosition(null, programName = "Arg Program", latestWorkout = hint).programName)
        assertEquals("Hint Program", parser.parsePosition(null, programName = "  ", latestWorkout = hint).programName)
        assertEquals(ProgramPosition.DEFAULT_PROGRAM_NAME, parser.parsePosition(null).programName)
    }

    @Test
    fun parsesProgramTextWithExerciseLinesNotMistakenForHeadings() {
        val program = """
            # Week 1
            ## Day 1
            Day One Row / 3x8 / 50kg
            Bench Press / 3x5 / 80kg
            Squat / 3x5 / 100kg / progress: lp(5lb)
        """.trimIndent()

        val headings = parser.parseHeadings(program)
        assertEquals(1, headings.week)
        assertEquals(1, headings.day)
        assertNull("Egzersiz satırlarından gün adı çıkarılmamalı", headings.dayName)
        assertTrue(parser.parsePosition(program).rawLabel == "Faz 1 • Hafta 1 • Gün 1")
    }

    @Test
    fun formatLabel_matchesExpectedRawLabelFormat() {
        assertEquals(
            "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
            parser.formatLabel(2, 5, 4, "Alt & Üst Vücut Hipertrofi"),
        )
        assertEquals("Faz 1 • Hafta 1 • Gün 1", parser.formatLabel(1, 1, 1, null))
        assertEquals("Faz 1 • Hafta 1 • Gün 1", parser.formatLabel(1, 1, 1, "   "))
    }
}

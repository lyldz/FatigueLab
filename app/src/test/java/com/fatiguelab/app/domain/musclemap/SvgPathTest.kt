package com.fatiguelab.app.domain.musclemap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SvgPathTest {

    @Test
    fun squarePath_containsInsideAndRejectsOutside() {
        val path = SvgPath.parse("M0 0 L10 0 L10 10 L0 10 Z")
        assertEquals(5, path.commands.size)
        assertTrue(path.commands.first() is SvgPathCommand.MoveTo)
        assertTrue(path.contains(5f, 5f))
        assertTrue(path.contains(0.5f, 9.5f))
        assertFalse(path.contains(15f, 5f))
        assertFalse(path.contains(-1f, 5f))
        assertEquals(0f, path.distanceTo(5f, 5f), 0f)
        assertTrue(path.distanceTo(15f, 5f) > 4.9f)
        assertEquals(0f, path.bounds.minX, 0f)
        assertEquals(10f, path.bounds.maxX, 0f)
        assertEquals(100f, path.bounds.area, 0f)
    }

    @Test
    fun cubicAndRelativeCommands_parseAndFlatten() {
        val path = SvgPath.parse("M10 10 c 0 -5 10 -5 10 0 l 0 10 z")
        assertTrue(path.commands.any { it is SvgPathCommand.CubicTo })
        assertTrue(path.commands.any { it is SvgPathCommand.LineTo })
        assertTrue(path.contains(15f, 12f))
        assertFalse(path.contains(15f, 1f))
        assertEquals(10f, path.bounds.minX, 1f)
        assertEquals(20f, path.bounds.maxX, 0.01f)
        assertEquals(6.25f, path.bounds.minY, 0.05f)
        assertEquals(20f, path.bounds.maxY, 0.01f)
    }

    @Test
    fun shorthandAndHorizontalVerticalCommands_areConvertedToCubicsAndLines() {
        val path = SvgPath.parse("M0 0 H10 V10 h-10 v-10 Z")
        assertTrue(path.commands.all {
            it is SvgPathCommand.MoveTo || it is SvgPathCommand.LineTo || it is SvgPathCommand.Close
        })
        assertTrue(path.contains(5f, 5f))
        assertFalse(path.contains(12f, 5f))

        val smooth = SvgPath.parse("M0 0 C0 5 5 5 5 0 S10 -5 10 0 L10 10 L0 10 Z")
        assertTrue(smooth.commands.count { it is SvgPathCommand.CubicTo } == 2)
        assertTrue(smooth.contains(5f, 2f))

        val quad = SvgPath.parse("M0 0 Q5 10 10 0 T20 0 L20 10 L0 10 Z")
        assertTrue(quad.commands.count { it is SvgPathCommand.CubicTo } == 2)
        assertTrue(quad.contains(10f, 5f))
    }

    @Test
    fun arcCommands_areConvertedToCubicsAndRemainHittable() {
        val quarter = SvgPath.parse("M10 0 A10 10 0 0 1 0 10 L0 0 Z")
        assertTrue(quarter.commands.any { it is SvgPathCommand.CubicTo })
        assertTrue(quarter.contains(3f, 3f))
        assertFalse(quarter.contains(9f, 9f))
        assertEquals(0f, quarter.bounds.minX, 0.2f)
        assertEquals(10f, quarter.bounds.maxX, 0.2f)
        assertEquals(0f, quarter.bounds.minY, 0.2f)
        assertEquals(10f, quarter.bounds.maxY, 0.2f)

        val relative = SvgPath.parse("M10 0 a10 10 0 0 1 -10 10 l 0 -10 z")
        assertTrue(relative.contains(3f, 3f))

        val zeroRadius = SvgPath.parse("M0 0 A0 10 0 0 1 10 0 L10 10 L0 10 Z")
        assertTrue(zeroRadius.commands.any { it is SvgPathCommand.LineTo })
        assertTrue(zeroRadius.contains(5f, 5f))
    }

    @Test
    fun compactDecimalsAndScientificNotation_areTokenized() {
        val compact = SvgPath.parse("M0.0.0L10.5.5L10.5 10.5L0 10.5Z")
        assertTrue(compact.contains(5f, 5f))
        val scientific = SvgPath.parse("M0 0 L1e1 0 L1e1 1e1 L0 1e1 Z")
        assertTrue(scientific.contains(5f, 5f))
        assertEquals(10f, scientific.bounds.maxX, 0.01f)
    }

    @Test
    fun nonzeroWinding_keepsSameDirectionOverlapFilledAndOppositeHoleEmpty() {
        val overlap = SvgPath.parse("M0 0 L20 0 L20 20 L0 20 Z M5 5 L15 5 L15 15 L5 15 Z")
        assertTrue("Aynı yönde iç dikdörtgen dolu kalmalı", overlap.contains(10f, 10f))
        assertTrue("Dış halka içi dolu", overlap.contains(2f, 2f))
        assertEquals(0f, overlap.bounds.minX, 0f)
        assertEquals(20f, overlap.bounds.maxX, 0f)

        val hole = SvgPath.parse("M0 0 L20 0 L20 20 L0 20 Z M5 5 L5 15 L15 15 L15 5 Z")
        assertTrue("Dış halka içi dolu", hole.contains(2f, 2f))
        assertFalse("Ters sarımlı iç yol delik olmalı", hole.contains(10f, 10f))
    }

    @Test
    fun invalidInputs_throwClearErrors() {
        assertThrowsIllegalArgument { SvgPath.parse("") }
        assertThrowsIllegalArgument { SvgPath.parse("   ") }
        assertThrowsIllegalArgument { SvgPath.parse("M0 0 A5 5 0 2 1 10 10 Z") }
        assertThrowsIllegalArgument { SvgPath.parse("M0") }
        assertThrowsIllegalArgument { SvgPath.parse("X0 0") }
        assertThrowsIllegalArgument { SvgPath.parse("M0 0 L10 0 Z 10 10") }
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("IllegalArgumentException bekleniyordu")
    }
}

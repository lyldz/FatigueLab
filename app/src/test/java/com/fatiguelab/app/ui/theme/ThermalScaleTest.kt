package com.fatiguelab.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ThermalScaleTest {

    private val warmGoldStop = 100f / 3f
    private val thermalAmberStop = 200f / 3f

    private fun assertColorClose(expected: Color, actual: Color, tolerance: Float = 0.02f) {
        assertTrue(
            "Red kanalı beklenenden farklı: beklenen=${expected.red}, gelen=${actual.red}",
            abs(expected.red - actual.red) <= tolerance,
        )
        assertTrue(
            "Green kanalı beklenenden farklı: beklenen=${expected.green}, gelen=${actual.green}",
            abs(expected.green - actual.green) <= tolerance,
        )
        assertTrue(
            "Blue kanalı beklenenden farklı: beklenen=${expected.blue}, gelen=${actual.blue}",
            abs(expected.blue - actual.blue) <= tolerance,
        )
    }

    @Test
    fun zeroPercent_returnsInactiveMuscle() {
        assertEquals(InactiveMuscle, fatigueHeatColor(0f))
    }

    @Test
    fun hundredPercent_returnsPeakCrimson() {
        assertEquals(PeakCrimson, fatigueHeatColor(100f))
    }

    @Test
    fun valuesBelowRange_areClampedToInactiveMuscle() {
        assertEquals(InactiveMuscle, fatigueHeatColor(-1f))
        assertEquals(InactiveMuscle, fatigueHeatColor(-250f))
        assertEquals(InactiveMuscle, fatigueHeatColor(Float.NEGATIVE_INFINITY))
    }

    @Test
    fun valuesAboveRange_areClampedToPeakCrimson() {
        assertEquals(PeakCrimson, fatigueHeatColor(100.1f))
        assertEquals(PeakCrimson, fatigueHeatColor(350f))
        assertEquals(PeakCrimson, fatigueHeatColor(Float.POSITIVE_INFINITY))
    }

    @Test
    fun nan_fallsBackToInactiveMuscle() {
        assertEquals(InactiveMuscle, fatigueHeatColor(Float.NaN))
    }

    @Test
    fun segmentStops_matchThermalScaleColors() {
        assertColorClose(WarmGold, fatigueHeatColor(warmGoldStop))
        assertColorClose(ThermalAmber, fatigueHeatColor(thermalAmberStop))
    }

    @Test
    fun midpoints_interpolateBetweenAdjacentColors() {
        val low = fatigueHeatColor(warmGoldStop / 2f)
        assertColorClose(lerp(InactiveMuscle, WarmGold, 0.5f), low)

        val mid = fatigueHeatColor((warmGoldStop + thermalAmberStop) / 2f)
        assertColorClose(lerp(WarmGold, ThermalAmber, 0.5f), mid)

        val hot = fatigueHeatColor((thermalAmberStop + 100f) / 2f)
        assertColorClose(lerp(ThermalAmber, PeakCrimson, 0.5f), hot)
    }

    @Test
    fun intermediateValues_areNotEqual_toEndpoints() {
        assertNotEquals(InactiveMuscle, fatigueHeatColor(25f))
        assertNotEquals(WarmGold, fatigueHeatColor(25f))
        assertNotEquals(ThermalAmber, fatigueHeatColor(50f))
        assertNotEquals(PeakCrimson, fatigueHeatColor(50f))
        assertNotEquals(ThermalAmber, fatigueHeatColor(85f))
        assertNotEquals(PeakCrimson, fatigueHeatColor(85f))
    }

    @Test
    fun adjacentWholePercents_produceDistinctColors() {
        var previous = fatigueHeatColor(0f)
        for (percent in 1..100) {
            val current = fatigueHeatColor(percent.toFloat())
            assertNotEquals("${percent - 1}% ve $percent% aynı rengi üretmemeli", previous, current)
            previous = current
        }
    }

    @Test
    fun colorTransition_isContinuousAcrossSegmentBoundaries() {
        val epsilon = 0.001f
        for (boundary in listOf(warmGoldStop, thermalAmberStop)) {
            val before = fatigueHeatColor(boundary - epsilon)
            val at = fatigueHeatColor(boundary)
            val after = fatigueHeatColor(boundary + epsilon)
            assertColorClose(at, lerp(before, after, 0.5f), tolerance = 0.03f)
        }
    }
}

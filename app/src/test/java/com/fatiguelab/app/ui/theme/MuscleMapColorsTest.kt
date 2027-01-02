package com.fatiguelab.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.fatiguelab.app.domain.musclemap.MuscleColorMode
import com.fatiguelab.app.domain.musclemap.MuscleMapData
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MuscleMapColorsTest {

    private val goldStop = 1f / 3f
    private val amberStop = 2f / 3f

    private fun assertColorClose(expected: Color, actual: Color, tolerance: Float = 0.02f) {
        assertTrue("Red: ${expected.red} vs ${actual.red}", abs(expected.red - actual.red) <= tolerance)
        assertTrue("Green: ${expected.green} vs ${actual.green}", abs(expected.green - actual.green) <= tolerance)
        assertTrue("Blue: ${expected.blue} vs ${actual.blue}", abs(expected.blue - actual.blue) <= tolerance)
    }

    @Test
    fun fatigueScale_runsFromReadyGreenToTiredRedWithThermalStops() {
        assertEquals(AdaptationGreen, muscleFatigueHeatColor(0f))
        assertColorClose(WarmGold, muscleFatigueHeatColor(goldStop))
        assertColorClose(ThermalAmber, muscleFatigueHeatColor(amberStop))
        assertEquals(PeakCrimson, muscleFatigueHeatColor(1f))
        assertColorClose(
            lerp(AdaptationGreen, WarmGold, 0.5f),
            muscleFatigueHeatColor(goldStop / 2f),
        )
        assertColorClose(
            lerp(ThermalAmber, PeakCrimson, 0.5f),
            muscleFatigueHeatColor((amberStop + 1f) / 2f),
        )
        assertNotEquals(InactiveMuscle, muscleFatigueHeatColor(0.5f))
        assertNotEquals(WarmGold, muscleFatigueHeatColor(0.5f))
    }

    @Test
    fun fatigueScale_clampsOutOfRangeAndHandlesNaN() {
        assertEquals(AdaptationGreen, muscleFatigueHeatColor(-1f))
        assertEquals(PeakCrimson, muscleFatigueHeatColor(5f))
        assertEquals(AdaptationGreen, muscleFatigueHeatColor(Float.NaN))
        assertEquals(PeakCrimson, muscleFatigueHeatColor(Float.POSITIVE_INFINITY))
        assertEquals(AdaptationGreen, muscleFatigueHeatColor(Float.NEGATIVE_INFINITY))
    }

    @Test
    fun volumeScale_mapsDensityToThermalPalette() {
        assertEquals(InactiveMuscle, volumeIntensityHeatColor(0f))
        assertEquals(PeakCrimson, volumeIntensityHeatColor(1f))
        assertColorClose(WarmGold, volumeIntensityHeatColor(goldStop))
        assertColorClose(ThermalAmber, volumeIntensityHeatColor(amberStop))
        assertEquals(InactiveMuscle, volumeIntensityHeatColor(Float.NaN))
        assertEquals(InactiveMuscle, volumeIntensityHeatColor(-2f))
        assertEquals(PeakCrimson, volumeIntensityHeatColor(4f))
    }

    @Test
    fun colorFor_respectsModeHasDataAndNaNProtection() {
        val emptyData = MuscleMapData.empty(nowEpochMillis = 1000L)
        val chest = emptyData.detailFor(MuscleRegion.CHEST)
        assertEquals(
            InactiveMuscle,
            MuscleMapColors.colorFor(MuscleColorMode.FATIGUE, chest, hasTrainingData = false),
        )
        assertEquals(
            InactiveMuscle,
            MuscleMapColors.colorFor(MuscleColorMode.VOLUME, chest, hasTrainingData = false),
        )
        assertEquals(
            AdaptationGreen,
            MuscleMapColors.colorFor(MuscleColorMode.FATIGUE, chest, hasTrainingData = true),
        )
        assertEquals(
            InactiveMuscle,
            MuscleMapColors.colorFor(MuscleColorMode.VOLUME, chest, hasTrainingData = true),
        )

        val hot = chest.copy(fatigue = 1f, weeklySets = 20.0, mrv = 20)
        assertEquals(
            PeakCrimson,
            MuscleMapColors.colorFor(MuscleColorMode.FATIGUE, hot, hasTrainingData = true),
        )
        assertEquals(
            PeakCrimson,
            MuscleMapColors.colorFor(MuscleColorMode.VOLUME, hot, hasTrainingData = true),
        )

        val nan = chest.copy(fatigue = Float.NaN, weeklySets = Double.NaN, mrv = 20)
        assertEquals(
            AdaptationGreen,
            MuscleMapColors.colorFor(MuscleColorMode.FATIGUE, nan, hasTrainingData = true),
        )
        assertEquals(
            InactiveMuscle,
            MuscleMapColors.colorFor(MuscleColorMode.VOLUME, nan, hasTrainingData = true),
        )
        assertEquals(InactiveMuscle, MuscleMapColors.fatigueColor(Float.NaN, hasTrainingData = false))
        assertEquals(InactiveMuscle, MuscleMapColors.volumeColor(Double.NaN, 20, hasTrainingData = true))
        assertEquals(InactiveMuscle, MuscleMapColors.volumeColor(10.0, 0, hasTrainingData = true))
    }

    @Test
    fun legend_exposesFourStopsAndLabelsPerMode() {
        for (mode in MuscleColorMode.entries) {
            val stops = MuscleMapColors.legendStops(mode)
            val labels = MuscleMapColors.legendLabelsTr(mode)
            assertEquals(4, stops.size)
            assertEquals(4, labels.size)
            assertTrue(labels.all { it.isNotBlank() })
            assertTrue(stops.zipWithNext().all { (a, b) -> a != b })
        }
        assertEquals(AdaptationGreen, MuscleMapColors.legendStops(MuscleColorMode.FATIGUE).first())
        assertEquals(PeakCrimson, MuscleMapColors.legendStops(MuscleColorMode.FATIGUE).last())
        assertEquals(InactiveMuscle, MuscleMapColors.legendStops(MuscleColorMode.VOLUME).first())
        assertEquals(PeakCrimson, MuscleMapColors.legendStops(MuscleColorMode.VOLUME).last())
    }
}

package com.fatiguelab.app.domain.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartSeriesTest {

    @Test
    fun emptyOrOnlyInvalidValues_returnEmptySeries() {
        assertTrue(ChartSeries.normalize(emptyList()).isEmpty())
        assertTrue(ChartSeries.sparkline(emptyList()).isEmpty())
        assertTrue(
            ChartSeries.normalize(
                listOf(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY),
            ).isEmpty(),
        )
        assertTrue(
            ChartSeries.sparkline(
                listOf(null, Double.NaN, Double.POSITIVE_INFINITY),
            ).isEmpty(),
        )
    }

    @Test
    fun singlePoint_isPlacedInCenter() {
        val points = ChartSeries.normalize(listOf(42.0))
        assertEquals(1, points.size)
        assertEquals(0.5f, points.first().x, 0f)
        assertEquals(0.5f, points.first().y, 0f)
        assertEquals(listOf(0.5f), ChartSeries.sparkline(listOf(42.0)))
    }

    @Test
    fun nonFiniteValuesAreFilteredAndKeepOriginalXSpacing() {
        val points = ChartSeries.normalize(
            listOf(10.0, Double.NaN, 20.0, null, 15.0),
        )
        assertEquals(3, points.size)
        assertEquals(listOf(0, 2, 4), points.map { it.index })
        assertEquals(0f, points[0].x, 0f)
        assertEquals(0.5f, points[1].x, 0f)
        assertEquals(1f, points[2].x, 0f)
        assertEquals(0f, points[0].y, 0f)
        assertEquals(1f, points[1].y, 0f)
        assertEquals(0.5f, points[2].y, 0.0001f)
    }

    @Test
    fun equalValues_stayInVerticalMiddleWithoutDivisionByZero() {
        val points = ChartSeries.normalize(listOf(5.0, 5.0, 5.0))
        assertEquals(3, points.size)
        assertTrue(points.all { it.y == 0.5f })
        assertEquals(listOf(0f, 0.5f, 1f), points.map { it.x })
        assertEquals(listOf(5.0, 5.0), ChartSeries.finiteValues(listOf(5.0, Double.NaN, 5.0)))
    }
}

package com.fatiguelab.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fatiguelab.app.domain.analytics.ChartSeries
import com.fatiguelab.app.domain.strength.StandardThresholdMarker
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainer
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold

/**
 * Mini trend sparkline'ı (saf Compose `Canvas`).
 *
 * Boş seri → ince taban çizgisi; tek nokta → ortada nokta; `NaN`/`∞` değerler
 * [ChartSeries] tarafından ayıklanır.
 */
@Composable
fun SparklineChart(
    values: List<Double?>,
    modifier: Modifier = Modifier,
    lineColor: Color = RecoveryCyan,
    fillColor: Color = lineColor.copy(alpha = 0.14f),
    height: Dp = 44.dp,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val baseline = size.height - 1.dp.toPx()
        drawLine(
            color = LabGridBorder,
            start = Offset(0f, baseline),
            end = Offset(size.width, baseline),
            strokeWidth = 1.dp.toPx(),
        )
        val points = ChartSeries.normalize(values)
        if (points.isEmpty()) return@Canvas
        val padding = 4.dp.toPx()
        val usableHeight = (size.height - 2 * padding).coerceAtLeast(1f)
        fun offsetOf(x: Float, y: Float): Offset = Offset(
            x = x * size.width,
            y = padding + (1f - y) * usableHeight,
        )
        if (points.size == 1) {
            val point = offsetOf(points.first().x, points.first().y)
            drawCircle(color = lineColor, radius = 3.dp.toPx(), center = point)
            return@Canvas
        }
        val offsets = points.map { offsetOf(it.x, it.y) }
        val linePath = Path().apply {
            moveTo(offsets.first().x, offsets.first().y)
            for (index in 1 until offsets.size) {
                lineTo(offsets[index].x, offsets[index].y)
            }
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(offsets.last().x, size.height)
            lineTo(offsets.first().x, size.height)
            close()
        }
        drawPath(areaPath, fillColor)
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
        drawCircle(color = lineColor, radius = 2.5.dp.toPx(), center = offsets.last())
    }
}

/**
 * Kuvvet Gelişimi ekranının çizgi + alan grafiği (saf Compose `Canvas`).
 *
 * Boş seri, tek nokta, `NaN` ve non-finite değerler güvenli biçimde ele alınır;
 * hiç geçerli nokta yoksa yalnızca ızgara/taban çizgisi çizilir.
 */
@Composable
fun LineAreaChart(
    values: List<Double?>,
    modifier: Modifier = Modifier,
    lineColor: Color = RecoveryCyan,
    fillColor: Color = lineColor.copy(alpha = 0.16f),
    height: Dp = 170.dp,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val padding = 8.dp.toPx()
        val baseline = size.height - 1.dp.toPx()
        for (line in 0..3) {
            val y = padding + (size.height - 2 * padding) * (line / 3f)
            drawLine(
                color = LabGridBorder.copy(alpha = 0.65f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx(),
            )
        }
        drawLine(
            color = LabGridBorder,
            start = Offset(0f, baseline),
            end = Offset(size.width, baseline),
            strokeWidth = 1.dp.toPx(),
        )
        val points = ChartSeries.normalize(values)
        if (points.isEmpty()) return@Canvas
        val usableHeight = (size.height - 2 * padding).coerceAtLeast(1f)
        fun offsetOf(x: Float, y: Float): Offset = Offset(
            x = padding + x * (size.width - 2 * padding),
            y = padding + (1f - y) * usableHeight,
        )
        if (points.size == 1) {
            val point = offsetOf(points.first().x, points.first().y)
            drawCircle(color = lineColor.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = point)
            drawCircle(color = lineColor, radius = 5.dp.toPx(), center = point)
            return@Canvas
        }
        val offsets = points.map { offsetOf(it.x, it.y) }
        val linePath = Path().apply {
            moveTo(offsets.first().x, offsets.first().y)
            for (index in 1 until offsets.size) {
                lineTo(offsets[index].x, offsets[index].y)
            }
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(offsets.last().x, baseline)
            lineTo(offsets.first().x, baseline)
            close()
        }
        drawPath(areaPath, fillColor)
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
        for (offset in offsets) {
            drawCircle(
                color = lineColor,
                radius = if (offset == offsets.last()) 4.dp.toPx() else 2.5.dp.toPx(),
                center = offset,
            )
        }
    }
}

/**
 * MEV/MRV eşikli yatay gösterge çubuğu. Değer dolgusu, MEV (altın) ve MRV
 * (kırmızı) işaretçileriyle birlikte çizilir.
 */
@Composable
fun ThresholdBar(
    valueFraction: Float,
    mevFraction: Float,
    mrvFraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 12.dp,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = SlateContainer,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = corner,
        )
        val safeValue = valueFraction.coerceIn(0f, 1f)
        if (safeValue > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset.Zero,
                size = Size(size.width * safeValue, size.height),
                cornerRadius = corner,
            )
        }
        drawLine(
            color = WarmGold,
            start = Offset(size.width * mevFraction.coerceIn(0f, 1f), 0f),
            end = Offset(size.width * mevFraction.coerceIn(0f, 1f), size.height),
            strokeWidth = 2.dp.toPx(),
        )
        drawLine(
            color = PeakCrimson,
            start = Offset(size.width * mrvFraction.coerceIn(0f, 1f), 0f),
            end = Offset(size.width * mrvFraction.coerceIn(0f, 1f), size.height),
            strokeWidth = 2.dp.toPx(),
        )
    }
}

/**
 * Kuvvet Standartları seviye çubuğu: kullanıcı değeri + P25/P50/P75/P100
 * eşik işaretçileri (saf Compose `Canvas`).
 */
@Composable
fun StandardLevelBar(
    valueFraction: Float,
    markers: List<StandardThresholdMarker>,
    color: Color = RecoveryCyan,
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = SlateContainer,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = corner,
        )
        val safeValue = valueFraction.coerceIn(0f, 1f)
        if (safeValue > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset.Zero,
                size = Size(size.width * safeValue, size.height),
                cornerRadius = corner,
            )
        }
        for (marker in markers) {
            val x = size.width * marker.fraction.coerceIn(0f, 1f)
            drawLine(
                color = TitaniumGray.copy(alpha = 0.9f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}

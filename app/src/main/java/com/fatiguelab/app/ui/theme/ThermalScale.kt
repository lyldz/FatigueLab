package com.fatiguelab.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

private const val WARM_GOLD_STOP = 100f / 3f
private const val THERMAL_AMBER_STOP = 200f / 3f

/**
 * Kas yorgunluğunu (%0..%100) termal skalada bir renge dönüştürür.
 *
 * Aralık dışındaki değerler kırpılır. Renk geçişi üç duraklı, kesintisiz
 * bir gradyandır:
 *
 * InactiveMuscle (%0) → WarmGold (%33.3) → ThermalAmber (%66.7) → PeakCrimson (%100)
 */
fun fatigueHeatColor(fatiguePercent: Float): Color {
    val clamped = if (fatiguePercent.isNaN()) 0f else fatiguePercent.coerceIn(0f, 100f)

    return when {
        clamped <= 0f -> InactiveMuscle
        clamped <= WARM_GOLD_STOP ->
            lerp(InactiveMuscle, WarmGold, clamped / WARM_GOLD_STOP)

        clamped <= THERMAL_AMBER_STOP ->
            lerp(
                WarmGold,
                ThermalAmber,
                (clamped - WARM_GOLD_STOP) / (THERMAL_AMBER_STOP - WARM_GOLD_STOP),
            )

        clamped >= 100f -> PeakCrimson
        else ->
            lerp(
                ThermalAmber,
                PeakCrimson,
                (clamped - THERMAL_AMBER_STOP) / (100f - THERMAL_AMBER_STOP),
            )
    }
}

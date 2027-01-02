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

private const val MUSCLE_READY_STOP = 1f / 3f
private const val MUSCLE_AMBER_STOP = 2f / 3f

/**
 * Kas haritası yorgunluk rengi (`0f..1f`).
 *
 * Hazır/yeşil (AdaptationGreen, 0) → WarmGold (1/3) → ThermalAmber (2/3) →
 * yorgun/kırmızı (PeakCrimson, 1). NaN güvenli biçimde 0 kabul edilir.
 * [fatigueHeatColor] ile aynı duraklar ve termal palet kullanılır; yalnızca
 * "hazır" uç yeşil ile temsil edilir.
 */
fun muscleFatigueHeatColor(fatigue: Float): Color {
    val clamped = if (fatigue.isNaN()) 0f else fatigue.coerceIn(0f, 1f)
    return when {
        clamped <= 0f -> AdaptationGreen
        clamped <= MUSCLE_READY_STOP ->
            lerp(AdaptationGreen, WarmGold, clamped / MUSCLE_READY_STOP)

        clamped <= MUSCLE_AMBER_STOP ->
            lerp(
                WarmGold,
                ThermalAmber,
                (clamped - MUSCLE_READY_STOP) / (MUSCLE_AMBER_STOP - MUSCLE_READY_STOP),
            )

        clamped >= 1f -> PeakCrimson
        else ->
            lerp(
                ThermalAmber,
                PeakCrimson,
                (clamped - MUSCLE_AMBER_STOP) / (1f - MUSCLE_AMBER_STOP),
            )
    }
}

/**
 * Hacim/set yoğunluğu rengi (`0f..1f`): 0 → InactiveMuscle, ara tonlar →
 * WarmGold/ThermalAmber, 1 (MRV) → PeakCrimson. [fatigueHeatColor] ile aynı
 * termal skala kullanılır.
 */
fun volumeIntensityHeatColor(density: Float): Color {
    val clamped = if (density.isNaN()) 0f else density.coerceIn(0f, 1f)
    return fatigueHeatColor(clamped * 100f)
}

package com.fatiguelab.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.fatiguelab.app.domain.musclemap.MuscleColorMode
import com.fatiguelab.app.domain.musclemap.MuscleRegionDetail
import com.fatiguelab.app.domain.musclemap.MuscleMapAggregator

/**
 * Kas haritası renk modlarının tek kaynağı: hem Canvas çizimi hem legend
 * aynı fonksiyonları kullanır.
 */
object MuscleMapColors {
    fun colorFor(
        mode: MuscleColorMode,
        detail: MuscleRegionDetail,
        hasTrainingData: Boolean,
    ): Color = when (mode) {
        MuscleColorMode.FATIGUE -> fatigueColor(detail.fatigue, hasTrainingData)
        MuscleColorMode.VOLUME -> volumeColor(detail.weeklySets, detail.mrv, hasTrainingData)
    }

    fun fatigueColor(fatigue: Float, hasTrainingData: Boolean): Color {
        if (!hasTrainingData) return InactiveMuscle
        val sanitized = if (fatigue.isFinite()) fatigue.coerceIn(0f, 1f) else 0f
        return muscleFatigueHeatColor(sanitized)
    }

    fun volumeColor(weeklySets: Double, mrv: Int, hasTrainingData: Boolean): Color {
        if (!hasTrainingData) return InactiveMuscle
        val density = MuscleMapAggregator.volumeDensity(weeklySets, mrv)
        return volumeIntensityHeatColor(density)
    }

    /** Legend çubuğu için 0f..1f arası örnek renk durakları. */
    fun legendStops(mode: MuscleColorMode): List<Color> = when (mode) {
        MuscleColorMode.FATIGUE -> listOf(0f, 0.33f, 0.66f, 1f).map(::muscleFatigueHeatColor)
        MuscleColorMode.VOLUME -> listOf(0f, 0.33f, 0.66f, 1f).map(::volumeIntensityHeatColor)
    }

    fun legendLabelsTr(mode: MuscleColorMode): List<String> = when (mode) {
        MuscleColorMode.FATIGUE -> listOf("Hazır", "Hafif", "Yorgun", "Çok yorgun")
        MuscleColorMode.VOLUME -> listOf("0 set", "Düşük", "MEV/Yakın", "MRV+")
    }
}

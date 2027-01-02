package com.fatiguelab.app.domain.analytics

/** Grafik çizimi için normalize edilmiş (0f..1f) tek nokta. */
data class NormalizedChartPoint(
    /** Kaynak serideki özgün indeks; eksik değerler x ekseninde boşluk bırakır. */
    val index: Int,
    /** 0f..1f arası yatay konum. */
    val x: Float,
    /** 0f..1f arası dikey konum; 1f en yüksek değer. */
    val y: Float,
)

/**
 * Saf Compose `Canvas` grafiklerinin ortak, Android'siz ölçekleme yardımcıları.
 *
 * - `NaN`, `∞` ve `null` değerler seriden çıkarılır; hiç geçerli değer yoksa
 *   sonuç boştur (grafik taban çizgisi çizer).
 * - Tek geçerli nokta ortada (`x = 0,5`, `y = 0,5`) döner; nokta çizilir.
 * - Tüm değerler eşitse dikey orta (`y = 0,5`) kullanılır; sıfıra bölme yoktur.
 */
object ChartSeries {

    fun normalize(values: List<Double?>): List<NormalizedChartPoint> {
        val finite = values.mapIndexedNotNull { index, value ->
            val safe = value?.takeIf { it.isFinite() } ?: return@mapIndexedNotNull null
            index to safe
        }
        if (finite.isEmpty()) return emptyList()
        val min = finite.minOf { it.second }
        val max = finite.maxOf { it.second }
        val span = max - min
        val count = values.size
        return finite.map { (index, value) ->
            val x = if (count <= 1) 0.5f else index.toFloat() / (count - 1).toFloat()
            val y = if (!span.isFinite() || span <= 1e-12) {
                0.5f
            } else {
                ((value - min) / span).toFloat().coerceIn(0f, 1f)
            }
            NormalizedChartPoint(
                index = index,
                x = x.coerceIn(0f, 1f),
                y = y,
            )
        }
    }

    /** Mini sparkline için yalnızca dikey (0f..1f) değerler. */
    fun sparkline(values: List<Double?>): List<Float> = normalize(values).map { it.y }

    fun finiteValues(values: List<Double?>): List<Double> =
        values.mapNotNull { value -> value?.takeIf { it.isFinite() } }
}

package com.fatiguelab.app.widget

import com.fatiguelab.app.data.cache.FatigueWidgetMuscle
import com.fatiguelab.app.data.cache.FatigueWidgetSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Widget'ta çizilecek tek bir kas satırı (etiket, yüzde ve çubuk oranı). */
data class FatigueWidgetMuscleRow(
    val muscleGroup: String,
    val labelTr: String,
    /** 0..100 aralığına kırpılıp yuvarlanmış yüzde. */
    val fatiguePercent: Int,
    /** 0f..1f aralığında renk çubuğu oranı. */
    val barFraction: Float,
) {
    val percentText: String get() = "%$fatiguePercent"

    /** 4×2 geniş düzende kullanılan çubuk genişliği (dp). */
    val barWidthDp: Float
        get() = if (barFraction <= 0f) {
            0f
        } else {
            (barFraction * FatigueWidgetPresenter.MAX_BAR_WIDTH_DP)
                .coerceAtLeast(FatigueWidgetPresenter.MIN_BAR_WIDTH_DP)
        }
}

/** Widget'ın 2×2 (kompakt) veya 4×2 (geniş) sunum modeli. */
data class FatigueWidgetPresentation(
    val isEmpty: Boolean,
    val compact: Boolean,
    val title: String,
    val scoreText: String,
    val summaryText: String,
    val muscles: List<FatigueWidgetMuscleRow>,
    val updatedText: String,
    val emptyMessage: String = FatigueWidgetPresenter.EMPTY_MESSAGE,
)

/**
 * Widget sunum mantığı: saf Kotlin (Android/Compose bağımlılığı yoktur).
 *
 * - Veri yoksa tüm düzenlerde [EMPTY_MESSAGE] gösterilir.
 * - Genel hazırlık yüzdesi, tüm kas gruplarının ortalama yorgunluğunun
 *   tamamlayanıdır (`100 - ortalama yorgunluk`).
 * - Kas satırları yorgunluk yüzdesine göre azalan sırada; eşitlikte kas grubu
 *   adına göre kararlı sıralanır.
 * - 2×2 kompakt düzende en yorgun 2 kas, 4×2 geniş düzende en yorgun 5 kas
 *   gösterilir; ikisinde de son güncelleme saati bulunur.
 */
object FatigueWidgetPresenter {
    const val EMPTY_MESSAGE = "Henüz veri yok — uygulamayı açın"
    const val COMPACT_TITLE = "Genel Hazırlık"
    const val WIDE_TITLE = "En Yorgun Kaslar"
    const val COMPACT_MUSCLE_COUNT = 2
    const val WIDE_MUSCLE_COUNT = 5
    const val MAX_BAR_WIDTH_DP = 96f
    const val MIN_BAR_WIDTH_DP = 2f

    /** Widget genişliği bu eşiğin altındaysa 2×2 kompakt düzen kullanılır. */
    const val WIDE_LAYOUT_THRESHOLD_DP = 200f

    private val TR_LOCALE: Locale = Locale.forLanguageTag("tr-TR")

    private val MUSCLE_LABELS_TR: Map<String, String> = mapOf(
        "Chest" to "Göğüs",
        "Back" to "Sırt",
        "Shoulders" to "Omuz",
        "Arms" to "Kollar",
        "Legs" to "Bacaklar",
        "Core" to "Karın",
        "Other" to "Diğer",
    )

    fun labelFor(muscleGroup: String): String =
        MUSCLE_LABELS_TR[muscleGroup.trim()] ?: muscleGroup.trim()

    fun present(
        snapshot: FatigueWidgetSnapshot?,
        compact: Boolean,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = TR_LOCALE,
    ): FatigueWidgetPresentation {
        val updatedText = formatUpdatedAt(snapshot?.updatedAtEpochMillis ?: 0L, timeZone, locale)
        val sorted = snapshot?.muscles
            .orEmpty()
            .asSequence()
            .map { muscle ->
                FatigueWidgetMuscle(
                    muscleGroup = muscle.muscleGroup.trim(),
                    fatiguePercent = sanitize(muscle.fatiguePercent),
                )
            }
            .filter { it.muscleGroup.isNotEmpty() }
            .sortedWith(
                compareByDescending<FatigueWidgetMuscle> { it.fatiguePercent }
                    .thenBy { it.muscleGroup },
            )
            .toList()

        if (sorted.isEmpty()) {
            return FatigueWidgetPresentation(
                isEmpty = true,
                compact = compact,
                title = if (compact) COMPACT_TITLE else WIDE_TITLE,
                scoreText = "—",
                summaryText = "",
                muscles = emptyList(),
                updatedText = updatedText,
                emptyMessage = EMPTY_MESSAGE,
            )
        }

        val limit = if (compact) COMPACT_MUSCLE_COUNT else WIDE_MUSCLE_COUNT
        val rows = sorted.take(limit).map { muscle ->
            val percent = muscle.fatiguePercent.coerceIn(0f, 100f)
            FatigueWidgetMuscleRow(
                muscleGroup = muscle.muscleGroup,
                labelTr = labelFor(muscle.muscleGroup),
                fatiguePercent = percent.roundToInt().coerceIn(0, 100),
                barFraction = percent / 100f,
            )
        }
        val averageFatigue = sorted.sumOf { it.fatiguePercent.toDouble() } / sorted.size
        val readiness = (100.0 - averageFatigue).roundToInt().coerceIn(0, 100)

        return FatigueWidgetPresentation(
            isEmpty = false,
            compact = compact,
            title = if (compact) COMPACT_TITLE else WIDE_TITLE,
            scoreText = "%$readiness",
            summaryText = "Genel hazırlık %$readiness",
            muscles = rows,
            updatedText = updatedText,
        )
    }

    /** `Son güncelleme: 14:05` biçiminde yerel saat; geçersiz damgada `—`. */
    fun formatUpdatedAt(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = TR_LOCALE,
    ): String {
        if (epochMillis <= 0L) return "Son güncelleme: —"
        val formatter = SimpleDateFormat("HH:mm", locale)
        formatter.timeZone = timeZone
        return "Son güncelleme: ${formatter.format(Date(epochMillis))}"
    }

    private fun sanitize(raw: Float): Float {
        if (raw.isNaN()) return 0f
        return raw.coerceIn(0f, 100f)
    }
}

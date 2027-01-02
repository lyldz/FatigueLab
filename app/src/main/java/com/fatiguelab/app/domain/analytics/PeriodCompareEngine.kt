package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.PeriodComparison
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.VolumeAnalyticsEngine

/** Dönem vs Dönem ekranındaki hızlı süre seçicileri. */
enum class PeriodQuickSelect(val days: Int, val labelTr: String) {
    DAYS_7(7, "7 gün"),
    DAYS_14(14, "14 gün"),
    DAYS_28(28, "28 gün"),
    DAYS_84(84, "84 gün"),
}

/**
 * Dönem vs Dönem ekranının saf köprüsü: [VolumeAnalyticsEngine] üzerinden
 * seçili dönemi hemen önceki eş uzunluktaki dönemle (veya iki özel tarih
 * aralığıyla) karşılaştırır.
 */
class PeriodCompareEngine(
    private val volumeEngine: VolumeAnalyticsEngine = VolumeAnalyticsEngine(),
) {

    /** Son [days] günü (UTC gün sonu dahil) kapsayan aralık. */
    fun rangeForDays(nowEpochMillis: Long, days: Int): DateRange {
        val safeDays = days.coerceAtLeast(1)
        val endDay = OverviewEngine.utcDayIndex(nowEpochMillis.coerceAtLeast(0L))
        val startDay = endDay - safeDays + 1L
        return DateRange(
            startEpochMillis = startDay * DAY_MILLIS,
            endEpochMillis = endDay * DAY_MILLIS + (DAY_MILLIS - 1L),
        )
    }

    /** Hızlı seçici: seçili gün sayısı ile hemen önceki eş dönem. */
    fun compareQuick(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        days: Int,
    ): PeriodComparison {
        val currentRange = rangeForDays(nowEpochMillis, days)
        return volumeEngine.comparePreviousPeriod(sessions, currentRange)
    }

    /** İki özel tarih aralığını doğrudan karşılaştırır. */
    fun compareRanges(
        sessions: List<TrainingSessionInput>,
        currentRange: DateRange,
        previousRange: DateRange,
    ): PeriodComparison = volumeEngine.comparePeriods(sessions, currentRange, previousRange)

    companion object {
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
    }
}

package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.EffortEngine
import com.fatiguelab.app.domain.engine.EffortSource
import com.fatiguelab.app.domain.engine.SessionEffort
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.round

/** Antrenman Yükü ekranının zaman penceresi seçenekleri. */
enum class TrainingLoadWindow(val days: Int, val labelTr: String) {
    DAYS_7(7, "7 gün"),
    DAYS_28(28, "28 gün"),
    DAYS_84(84, "84 gün"),
}

/** Tek günün Foster CR-10 yükü. */
data class LoadDayPoint(
    val dayIndex: Long,
    /** UTC gün başlangıcı (epoch ms). */
    val dateEpochMillis: Long,
    val load: Int,
    val minutes: Double,
    val sessionCount: Int,
    val averageIntensityCr10: Double?,
)

/** Haftalık toplanmış Foster yükü. */
data class LoadWeekPoint(
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val label: String,
    val load: Int,
    val minutes: Double,
    val sessionCount: Int,
)

/** Oturum bazlı efor/yük satırı. */
data class SessionLoadItem(
    val sessionId: Long,
    val dateEpochMillis: Long,
    val intensityCr10: Double,
    val score: Int,
    val load: Int,
    val minutes: Double?,
    val source: EffortSource,
)

/** Antrenman Yükü ekranının özeti. */
data class TrainingLoadSummary(
    val window: TrainingLoadWindow,
    val range: DateRange,
    val sessionCount: Int,
    val totalLoad: Int,
    val totalMinutes: Double,
    val averageIntensityCr10: Double?,
    val averageLoadPerSession: Double?,
    val averageDailyLoad: Double,
    val averageWeeklyLoad: Double,
    val daily: List<LoadDayPoint>,
    val weekly: List<LoadWeekPoint>,
    val sessions: List<SessionLoadItem>,
    val hasData: Boolean,
)

/**
 * Antrenman Yükü ekranının saf hesaplama motoru.
 *
 * [EffortEngine] Foster CR-10 oturum yükünü (`dakika × CR-10 yoğunluk`) üretir;
 * süre kayıtlı değilse motor set başına 2,5 dakikalık güvenli tahmine düşer.
 * Günlük noktalar pencere açılınca her gün için (boş günler 0) üretilir;
 * haftalık noktalar aynı aralığı 7 günlük kovalara böler.
 */
class TrainingLoadEngine(
    private val effortEngine: EffortEngine = EffortEngine(),
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        window: TrainingLoadWindow,
    ): TrainingLoadSummary {
        val now = nowEpochMillis.coerceAtLeast(0L)
        val endDayIndex = OverviewEngine.utcDayIndex(now)
        val startDayIndex = endDayIndex - window.days + 1L
        val range = DateRange(
            startEpochMillis = startDayIndex * DAY_MILLIS,
            endEpochMillis = endDayIndex * DAY_MILLIS + (DAY_MILLIS - 1L),
        )
        val analysis = effortEngine.scoreAll(sessions)
        val sessionsInRange = sessions.filter { it.dateEpochMillis in range }
        val efforts: List<SessionEffort> = sessionsInRange
            .mapNotNull { analysis.bySessionId[it.sessionId] }
            .sortedByDescending { it.dateEpochMillis }

        val dailyBudget = List(window.days) { offset ->
            val dayIndex = startDayIndex + offset
            DayAccumulator(
                dayIndex = dayIndex,
                dateEpochMillis = dayIndex * DAY_MILLIS,
            )
        }
        val dailyByIndex = dailyBudget.associateBy { it.dayIndex }.toMutableMap()
        val bucketDays = 7
        val weekCount = ((window.days + bucketDays - 1) / bucketDays).coerceAtLeast(1)
        val weeklyBucketByIndex = List(weekCount) { index ->
            WeekAccumulator(
                startEpochMillis = (startDayIndex + index.toLong() * bucketDays) * DAY_MILLIS,
                endEpochMillis = (
                    minOf(startDayIndex + (index + 1L) * bucketDays - 1L, endDayIndex)
                    ) * DAY_MILLIS + (DAY_MILLIS - 1L),
            )
        }

        var totalLoad = 0
        var totalMinutes = 0.0
        var intensitySum = 0.0
        val sessionItems = ArrayList<SessionLoadItem>(efforts.size)
        for (effort in efforts) {
            val load = (effort.load ?: 0).coerceAtLeast(0)
            val minutes = (effort.minutes ?: 0.0).coerceAtLeast(0.0)
            val dayIndex = OverviewEngine.utcDayIndex(effort.dateEpochMillis)
            totalLoad += load
            totalMinutes += minutes
            if (effort.intensityCr10.isFinite()) {
                intensitySum += effort.intensityCr10
            }
            sessionItems.add(
                SessionLoadItem(
                    sessionId = effort.sessionId,
                    dateEpochMillis = effort.dateEpochMillis,
                    intensityCr10 = effort.intensityCr10,
                    score = effort.score,
                    load = load,
                    minutes = effort.minutes,
                    source = effort.source,
                ),
            )
            dailyByIndex[dayIndex]?.let { day ->
                day.load += load
                day.minutes += minutes
                day.sessionCount += 1
                if (effort.intensityCr10.isFinite()) {
                    day.intensitySum += effort.intensityCr10
                }
            }
            val weekIndex = ((dayIndex - startDayIndex) / bucketDays).toInt()
            if (weekIndex in weeklyBucketByIndex.indices) {
                val week = weeklyBucketByIndex[weekIndex]
                week.load += load
                week.minutes += minutes
                week.sessionCount += 1
            }
        }

        val daily = dailyByIndex.values.sortedBy { it.dayIndex }.map { day ->
            LoadDayPoint(
                dayIndex = day.dayIndex,
                dateEpochMillis = day.dateEpochMillis,
                load = day.load,
                minutes = round2(day.minutes),
                sessionCount = day.sessionCount,
                averageIntensityCr10 = if (day.sessionCount > 0) {
                    round2(day.intensitySum / day.sessionCount)
                } else {
                    null
                },
            )
        }
        val weekly = weeklyBucketByIndex.mapIndexed { index, week ->
            LoadWeekPoint(
                startEpochMillis = week.startEpochMillis,
                endEpochMillis = week.endEpochMillis,
                label = formatWeekLabel(week.startEpochMillis, index),
                load = week.load,
                minutes = round2(week.minutes),
                sessionCount = week.sessionCount,
            )
        }
        val sessionCount = efforts.size
        val weeks = maxOf(1, window.days / 7)
        return TrainingLoadSummary(
            window = window,
            range = range,
            sessionCount = sessionCount,
            totalLoad = totalLoad,
            totalMinutes = round2(totalMinutes),
            averageIntensityCr10 = if (sessionCount > 0) {
                round2(intensitySum / sessionCount)
            } else {
                null
            },
            averageLoadPerSession = if (sessionCount > 0) {
                round2(totalLoad.toDouble() / sessionCount)
            } else {
                null
            },
            averageDailyLoad = round2(totalLoad.toDouble() / window.days),
            averageWeeklyLoad = round2(totalLoad.toDouble() / weeks),
            daily = daily,
            weekly = weekly,
            sessions = sessionItems,
            hasData = sessionCount > 0,
        )
    }

    private class DayAccumulator(
        val dayIndex: Long,
        val dateEpochMillis: Long,
        var load: Int = 0,
        var minutes: Double = 0.0,
        var sessionCount: Int = 0,
        var intensitySum: Double = 0.0,
    )

    private class WeekAccumulator(
        val startEpochMillis: Long,
        val endEpochMillis: Long,
        var load: Int = 0,
        var minutes: Double = 0.0,
        var sessionCount: Int = 0,
    )

    companion object {
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

        private fun formatWeekLabel(startEpochMillis: Long, index: Int): String {
            val formatter = SimpleDateFormat("d MMM", Locale.forLanguageTag("tr-TR")).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return "H${index + 1} • ${formatter.format(Date(startEpochMillis))}"
        }
    }
}

private fun round2(value: Double): Double =
    if (!value.isFinite()) 0.0 else round(value * 100.0) / 100.0

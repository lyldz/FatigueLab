package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.EffortEngine
import com.fatiguelab.app.domain.engine.FatigueEngine
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.round

/** Genel Bakış ekranının 7 / 28 / 84 günlük pencere seçenekleri. */
enum class OverviewWindow(val days: Int, val labelTr: String) {
    DAYS_7(7, "7 gün"),
    DAYS_28(28, "28 gün"),
    DAYS_84(84, "84 gün"),
}

/** Grafikteki tek bir çubuk (7 günde günlük, 28/84 günde haftalık kova). */
data class OverviewBar(
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val label: String,
    val volumeKg: Double,
    val workingSets: Int,
    val sessionCount: Int,
)

/** Takvim şeridindeki tek bir gün. */
data class CalendarDayCell(
    val dayIndex: Long,
    /** UTC gün başlangıcı (epoch ms). */
    val dateEpochMillis: Long,
    val sessionCount: Int,
    val workingSets: Int,
    val active: Boolean,
)

/** En yorgun kas grubu özeti; dokununca Kas Haritası'na yönlendirilir. */
data class FatiguedMuscleSummary(
    val muscleGroup: String,
    val displayNameTr: String,
    /** 0f..100f arası yorgunluk yüzdesi. */
    val fatiguePercent: Float,
    /** 0f..100f arası toparlanma yüzdesi. */
    val recoveryPercent: Float,
    val region: MuscleRegion?,
)

/** Genel Bakış ekranının tek seferde hesaplanan özeti. */
data class OverviewSummary(
    val window: OverviewWindow,
    val range: DateRange,
    val activeDays: Int,
    val totalVolumeKg: Double,
    val totalWorkingSets: Int,
    val totalSessions: Int,
    val totalEffortScore: Int,
    val totalEffortLoad: Int,
    val averageEffortCr10: Double?,
    val bars: List<OverviewBar>,
    val calendarStrip: List<CalendarDayCell>,
    val mostFatigued: List<FatiguedMuscleSummary>,
    val hasData: Boolean,
) {
    val averageEffortScorePerSession: Double?
        get() = if (totalSessions > 0) totalEffortScore.toDouble() / totalSessions else null
}

/**
 * Genel Bakış ekranının saf hesaplama motoru.
 *
 * - Pencere: [nowEpochMillis] dahil son [OverviewWindow.days] gün (UTC gün
 *   sınırlarına hizalı çubuklar/takvim için gün indeksi kullanılır).
 * - Toplamlar: yalnız tamamlanmış çalışma setleri (`isCompleted && !isWarmup`).
 * - Efor: [EffortEngine] ile oturum başına 0..100 skor ve Foster yükü.
 * - Çubuklar: 7 gün → 7 günlük çubuk; 28 gün → 4 haftalık; 84 gün → 12
 *   haftalık kova. Tüm kova toplamları pencere toplamına eşittir.
 * - Takvim şeridi: son 14 gün (bugün dahil). Seçili pencere 7 gün olsa bile
 *   şerit 14 günü kapsar.
 * - En yorgun kaslar: [FatigueEngine] anlık görüntüsü, yorgunluk yüzdesine
 *   göre azalan sırada ilk [MAX_FATIGUED_MUSCLES].
 */
class OverviewEngine(
    private val effortEngine: EffortEngine = EffortEngine(),
    private val fatigueEngine: FatigueEngine = FatigueEngine(),
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        window: OverviewWindow,
        recoverySpeedMultiplier: Float = 1f,
    ): OverviewSummary {
        val now = nowEpochMillis.coerceAtLeast(0L)
        val endDayIndex = utcDayIndex(now)
        val startDayIndex = endDayIndex - window.days + 1L
        val range = DateRange(
            startEpochMillis = startDayIndex * DAY_MILLIS,
            endEpochMillis = endDayIndex * DAY_MILLIS + (DAY_MILLIS - 1L),
        )
        val sessionsInRange = sessions.filter { it.dateEpochMillis in range }
        val activeSessions = sessionsInRange.filter { session ->
            session.sets.any { it.isCompleted && !it.isWarmup }
        }

        var totalVolume = 0.0
        var totalWorkingSets = 0
        val volumeByDay = HashMap<Long, Double>()
        val setsCountByDay = HashMap<Long, Int>()
        val sessionsByDay = HashMap<Long, Int>()

        for (session in sessionsInRange) {
            val day = utcDayIndex(session.dateEpochMillis)
            sessionsByDay[day] = (sessionsByDay[day] ?: 0) + 1
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                val reps = set.reps.coerceAtLeast(0)
                val weight = if (set.weightKg.isFinite() && set.weightKg > 0.0) set.weightKg else 0.0
                val volume = weight * reps
                totalVolume += volume
                totalWorkingSets++
                volumeByDay[day] = (volumeByDay[day] ?: 0.0) + volume
                setsCountByDay[day] = (setsCountByDay[day] ?: 0) + 1
            }
        }

        val effortBySession = effortEngine.scoreAll(sessions).bySessionId
        var totalEffortScore = 0
        var totalEffortLoad = 0
        var intensitySum = 0.0
        var effortSessions = 0
        for (session in sessionsInRange) {
            val effort = effortBySession[session.sessionId] ?: continue
            totalEffortScore += effort.score
            totalEffortLoad += effort.load ?: 0
            intensitySum += effort.intensityCr10
            effortSessions++
        }

        val bars = buildBars(
            window = window,
            startDayIndex = startDayIndex,
            endDayIndex = endDayIndex,
            volumeByDay = volumeByDay,
            setsCountByDay = setsCountByDay,
            sessionsByDay = sessionsByDay,
        )
        // Takvim şeridi her zaman son 14 gündür; 7 günlük pencere seçilse bile
        // 8–14 gün önceki antrenmanlar şeritte görünür kalmalıdır.
        val calendarStartDay = endDayIndex - CALENDAR_DAYS + 1L
        val calendarSessionsByDay = HashMap<Long, Int>()
        val calendarSetsByDay = HashMap<Long, Int>()
        for (session in sessions) {
            val day = utcDayIndex(session.dateEpochMillis)
            if (day < calendarStartDay || day > endDayIndex) continue
            calendarSessionsByDay[day] = (calendarSessionsByDay[day] ?: 0) + 1
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                calendarSetsByDay[day] = (calendarSetsByDay[day] ?: 0) + 1
            }
        }
        val calendarStrip = buildCalendarStrip(
            endDayIndex = endDayIndex,
            sessionCountByDay = calendarSessionsByDay,
            setsCountByDay = calendarSetsByDay,
        )
        val fatigue = fatigueEngine.computeSnapshot(
            sessions = sessions,
            nowEpochMillis = now,
            recoverySpeedMultiplier = recoverySpeedMultiplier,
        )
        val mostFatigued = fatigue.muscles.values
            .filter { it.fatiguePercent > 0f && it.fatiguePercent.isFinite() }
            .sortedWith(
                compareByDescending<com.fatiguelab.app.domain.engine.MuscleFatigue> { it.fatiguePercent }
                    .thenBy { it.muscleGroup },
            )
            .take(MAX_FATIGUED_MUSCLES)
            .map { muscle ->
                val percent = muscle.fatiguePercent.coerceIn(0f, 100f)
                FatiguedMuscleSummary(
                    muscleGroup = muscle.muscleGroup,
                    displayNameTr = displayNameTr(muscle.muscleGroup),
                    fatiguePercent = round1f(percent),
                    recoveryPercent = round1f((100f - percent).coerceIn(0f, 100f)),
                    region = regionForGroup(muscle.muscleGroup),
                )
            }

        return OverviewSummary(
            window = window,
            range = range,
            activeDays = activeSessions.map { utcDayIndex(it.dateEpochMillis) }.distinct().size,
            totalVolumeKg = round2(totalVolume),
            totalWorkingSets = totalWorkingSets,
            totalSessions = sessionsInRange.size,
            totalEffortScore = totalEffortScore,
            totalEffortLoad = totalEffortLoad,
            averageEffortCr10 = if (effortSessions > 0) round2(intensitySum / effortSessions) else null,
            bars = bars,
            calendarStrip = calendarStrip,
            mostFatigued = mostFatigued,
            hasData = totalWorkingSets > 0,
        )
    }

    private fun buildBars(
        window: OverviewWindow,
        startDayIndex: Long,
        endDayIndex: Long,
        volumeByDay: Map<Long, Double>,
        setsCountByDay: Map<Long, Int>,
        sessionsByDay: Map<Long, Int>,
    ): List<OverviewBar> {
        val bucketDays = if (window == OverviewWindow.DAYS_7) 1 else 7
        val bucketCount = window.days / bucketDays
        val volume = DoubleArray(bucketCount)
        val sets = IntArray(bucketCount)
        val sessionCounts = IntArray(bucketCount)

        for ((day, value) in volumeByDay) {
            val index = bucketIndex(day, startDayIndex, bucketDays, bucketCount)
            if (index >= 0) volume[index] += value
        }
        for ((day, value) in setsCountByDay) {
            val index = bucketIndex(day, startDayIndex, bucketDays, bucketCount)
            if (index >= 0) sets[index] += value
        }
        for ((day, value) in sessionsByDay) {
            val index = bucketIndex(day, startDayIndex, bucketDays, bucketCount)
            if (index >= 0) sessionCounts[index] += value
        }

        return List(bucketCount) { index ->
            val bucketStartDay = startDayIndex + index.toLong() * bucketDays
            val bucketEndDay = (bucketStartDay + bucketDays - 1L).coerceAtMost(endDayIndex)
            val startMillis = bucketStartDay * DAY_MILLIS
            val endMillis = bucketEndDay * DAY_MILLIS + (DAY_MILLIS - 1L)
            OverviewBar(
                startEpochMillis = startMillis,
                endEpochMillis = endMillis,
                label = formatBarLabel(startMillis, bucketDays, index),
                volumeKg = round2(volume[index]),
                workingSets = sets[index],
                sessionCount = sessionCounts[index],
            )
        }
    }

    private fun buildCalendarStrip(
        endDayIndex: Long,
        sessionCountByDay: Map<Long, Int>,
        setsCountByDay: Map<Long, Int>,
    ): List<CalendarDayCell> {
        val startDay = endDayIndex - CALENDAR_DAYS + 1L
        return List(CALENDAR_DAYS) { offset ->
            val day = startDay + offset
            val workingSets = setsCountByDay[day] ?: 0
            val sessions = sessionCountByDay[day] ?: 0
            CalendarDayCell(
                dayIndex = day,
                dateEpochMillis = day * DAY_MILLIS,
                sessionCount = sessions,
                workingSets = workingSets,
                active = workingSets > 0,
            )
        }
    }

    private fun bucketIndex(
        dayIndex: Long,
        startDayIndex: Long,
        bucketDays: Int,
        bucketCount: Int,
    ): Int {
        val relative = dayIndex - startDayIndex
        if (relative < 0L) return -1
        val index = (relative / bucketDays).toInt()
        return if (index in 0 until bucketCount) index else -1
    }

    companion object {
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
        const val CALENDAR_DAYS: Int = 14
        const val MAX_FATIGUED_MUSCLES: Int = 4

        fun utcDayIndex(epochMillis: Long): Long =
            PersonalRecordEngine.utcDayIndex(epochMillis)

        fun displayNameTr(muscleGroup: String): String = when (muscleGroup) {
            MuscleGroups.CHEST -> "Göğüs"
            MuscleGroups.BACK -> "Sırt"
            MuscleGroups.SHOULDERS -> "Omuz"
            MuscleGroups.ARMS -> "Kollar"
            MuscleGroups.LEGS -> "Bacaklar"
            MuscleGroups.CORE -> "Karın"
            else -> "Diğer"
        }

        fun regionForGroup(muscleGroup: String): MuscleRegion? = when (muscleGroup) {
            MuscleGroups.CHEST -> MuscleRegion.CHEST
            MuscleGroups.BACK -> MuscleRegion.LATS
            MuscleGroups.SHOULDERS -> MuscleRegion.SHOULDERS_FRONT
            MuscleGroups.ARMS -> MuscleRegion.BICEPS
            MuscleGroups.LEGS -> MuscleRegion.QUADS
            MuscleGroups.CORE -> MuscleRegion.CORE
            else -> null
        }

        private fun formatBarLabel(
            startMillis: Long,
            bucketDays: Int,
            index: Int,
        ): String {
            val formatter = SimpleDateFormat("d MMM", Locale.forLanguageTag("tr-TR")).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val date = formatter.format(Date(startMillis))
            return if (bucketDays == 1) date else "H${index + 1} • $date"
        }
    }
}

private fun round2(value: Double): Double =
    if (!value.isFinite()) 0.0 else round(value * 100.0) / 100.0

private fun round1f(value: Float): Float =
    if (!value.isFinite()) 0f else (round(value * 10.0) / 10.0).toFloat()

package com.fatiguelab.app.domain.conditioning

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import kotlin.math.roundToInt

/** Yarış ve HIIT ekranlarının ortak tarih ayrıştırma/biçimlendirme yardımcıları. */
object ConditioningDate {
    private val INPUT_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val DISPLAY_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd.MM.uuuu")

    const val MIN_YEAR = 1900
    const val MAX_YEAR = 2200

    /**
     * `GG.AA.YYYY` veya `YYYY-MM-DD` biçimini UTC gün başı epoch millis'e çevirir.
     * Takvim dışı tarihler (ör. 31.02.2025), boş metin ve aralık dışı yıllar `null`.
     */
    fun parseToEpochMillis(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val date = parseLocalDate(text) ?: return null
        if (date.year !in MIN_YEAR..MAX_YEAR) return null
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun parseLocalDate(raw: String): LocalDate? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        return try {
            LocalDate.parse(text, INPUT_FORMAT)
        } catch (_: DateTimeParseException) {
            try {
                LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE)
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    /** Form alanı için `GG.AA.YYYY`; geçersiz/negatif değerde boş metin. */
    fun formatInput(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        return localDateUtc(epochMillis).format(INPUT_FORMAT)
    }

    fun formatDisplay(epochMillis: Long): String = localDateUtc(epochMillis).format(DISPLAY_FORMAT)

    fun todayEpochMillis(nowEpochMillis: Long): Long {
        val day = Math.floorDiv(nowEpochMillis, DAY_MILLIS) * DAY_MILLIS
        return day
    }

    private fun localDateUtc(epochMillis: Long): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneOffset.UTC).toLocalDate()

    private const val DAY_MILLIS = 86_400_000L
}

/** Races ekranının saf filtre/özet hesapları. */
object RacesPresenter {
    fun summarize(records: List<RaceRecord>): RacesSummary = RacesSummary(
        total = records.size,
        upcoming = records.count { !it.isCompleted },
        completed = records.count { it.isCompleted },
    )

    fun applyFilter(records: List<RaceRecord>, filter: RaceFilter): List<RaceRecord> {
        val sorted = records.sortedWith(
            compareByDescending<RaceRecord> { it.dateEpochMillis }.thenByDescending { it.id },
        )
        return when (filter) {
            RaceFilter.ALL -> sorted
            RaceFilter.UPCOMING -> sorted.filter { !it.isCompleted }
            RaceFilter.COMPLETED -> sorted.filter { it.isCompleted }
        }
    }
}

/** Races form doğrulamasının girdisi. */
data class RaceFormInput(
    val title: String = "",
    val category: RaceCategory = RaceCategory.OTHER,
    val dateText: String = "",
    val location: String = "",
    val resultText: String = "",
    val notes: String = "",
    val isCompleted: Boolean = false,
)

/** Doğrulanmış yarış formu; Room'a yazılmaya hazır. */
data class ValidatedRaceForm(
    val title: String,
    val category: RaceCategory,
    val dateEpochMillis: Long,
    val location: String?,
    val resultText: String?,
    val notes: String?,
    val isCompleted: Boolean,
)

sealed interface RaceValidation {
    data class Valid(val form: ValidatedRaceForm) : RaceValidation

    data class Invalid(val messageTr: String) : RaceValidation
}

object RaceFormValidator {
    fun validate(input: RaceFormInput): RaceValidation {
        val title = input.title.trim()
        if (title.isEmpty()) {
            return RaceValidation.Invalid("Yarış başlığı boş olamaz.")
        }
        val date = ConditioningDate.parseToEpochMillis(input.dateText)
            ?: return RaceValidation.Invalid("Geçerli bir tarih girin (GG.AA.YYYY).")
        return RaceValidation.Valid(
            ValidatedRaceForm(
                title = title,
                category = input.category,
                dateEpochMillis = date,
                location = input.location.trim().takeIf { it.isNotEmpty() },
                resultText = input.resultText.trim().takeIf { it.isNotEmpty() },
                notes = input.notes.trim().takeIf { it.isNotEmpty() },
                isCompleted = input.isCompleted,
            ),
        )
    }
}

/** HIIT form doğrulamasının girdisi. */
data class HiitFormInput(
    val title: String = "",
    val protocol: HiitProtocol = HiitProtocol.OTHER,
    val dateText: String = "",
    val durationMinutesText: String = "",
    val roundsText: String = "",
    val workSecondsText: String = "",
    val restSecondsText: String = "",
    val rpeText: String = "",
    val notes: String = "",
)

/** Doğrulanmış HIIT formu; Room'a yazılmaya hazır. */
data class ValidatedHiitForm(
    val title: String,
    val protocol: HiitProtocol,
    val dateEpochMillis: Long,
    val durationSeconds: Int,
    val rounds: Int,
    val workSeconds: Int,
    val restSeconds: Int,
    val rpe: Int?,
    val notes: String?,
)

sealed interface HiitValidation {
    data class Valid(val form: ValidatedHiitForm) : HiitValidation

    data class Invalid(val messageTr: String) : HiitValidation
}

object HiitFormValidator {
    const val MAX_DURATION_MINUTES = 1_440.0
    const val MAX_ROUNDS = 999
    const val MAX_INTERVAL_SECONDS = 86_400
    const val MIN_RPE = 1
    const val MAX_RPE = 10

    fun validate(input: HiitFormInput): HiitValidation {
        val title = input.title.trim()
        if (title.isEmpty()) {
            return HiitValidation.Invalid("HIIT oturum başlığı boş olamaz.")
        }
        val date = ConditioningDate.parseToEpochMillis(input.dateText)
            ?: return HiitValidation.Invalid("Geçerli bir tarih girin (GG.AA.YYYY).")

        val minutes = parseDecimal(input.durationMinutesText)
        if (minutes == null || !minutes.isFinite() || minutes <= 0.0 || minutes > MAX_DURATION_MINUTES) {
            return HiitValidation.Invalid("Süre 0'dan büyük ve en fazla 1440 dakika olmalı.")
        }
        val durationSeconds = (minutes * 60.0).roundToInt().coerceAtLeast(1)

        val rounds = input.roundsText.trim().toIntOrNull()
        if (rounds == null || rounds !in 1..MAX_ROUNDS) {
            return HiitValidation.Invalid("Tur sayısı 1 ile 999 arasında bir tam sayı olmalı.")
        }

        val workSeconds = parseIntervalSeconds(input.workSecondsText, allowBlank = true)
            ?: return HiitValidation.Invalid("Çalışma süresi 0 ile 86400 saniye arasında olmalı.")
        val restSeconds = parseIntervalSeconds(input.restSecondsText, allowBlank = true)
            ?: return HiitValidation.Invalid("Dinlenme süresi 0 ile 86400 saniye arasında olmalı.")

        val rpeText = input.rpeText.trim()
        val rpe = if (rpeText.isEmpty()) {
            null
        } else {
            val parsed = rpeText.toIntOrNull()
            if (parsed == null || parsed !in MIN_RPE..MAX_RPE) {
                return HiitValidation.Invalid("RPE değeri 1 ile 10 arasında bir tam sayı olmalı veya boş bırakılmalı.")
            }
            parsed
        }

        return HiitValidation.Valid(
            ValidatedHiitForm(
                title = title,
                protocol = input.protocol,
                dateEpochMillis = date,
                durationSeconds = durationSeconds,
                rounds = rounds,
                workSeconds = workSeconds,
                restSeconds = restSeconds,
                rpe = rpe,
                notes = input.notes.trim().takeIf { it.isNotEmpty() },
            ),
        )
    }

    private fun parseDecimal(raw: String): Double? {
        val text = raw.trim().replace(',', '.')
        if (text.isEmpty()) return null
        return text.toDoubleOrNull()
    }

    private fun parseIntervalSeconds(raw: String, allowBlank: Boolean): Int? {
        val text = raw.trim()
        if (text.isEmpty()) return if (allowBlank) 0 else null
        val parsed = text.toIntOrNull() ?: return null
        return parsed.takeIf { it in 0..MAX_INTERVAL_SECONDS }
    }
}

/** HIIT haftalık özet + grafik serisi hesaplayıcısı (Android'siz, saf). */
object HiitWeeklyCalculator {
    const val DAY_MILLIS = 86_400_000L
    const val WEEK_DAYS = 7

    fun weekStartEpochMillis(nowEpochMillis: Long): Long {
        val todayStart = Math.floorDiv(nowEpochMillis, DAY_MILLIS) * DAY_MILLIS
        return todayStart - (WEEK_DAYS - 1) * DAY_MILLIS
    }

    /**
     * Son 7 günün (bugün dahil) oturumlarını özetler. `NaN`/`∞`/negatif süre ve
     * RPE değerleri seriden ayıklanır; geçerli RPE yoksa ortalama `null` döner.
     */
    fun build(sessions: List<HiitSession>, nowEpochMillis: Long): HiitWeeklySummary {
        val start = weekStartEpochMillis(nowEpochMillis)
        val inWeek = sessions
            .filter { it.dateEpochMillis in start..nowEpochMillis }
            .sortedWith(compareBy<HiitSession> { it.dateEpochMillis }.thenBy { it.id })
        val durationSeries = sanitizeSeries(inWeek.map { it.durationSeconds / 60.0 })
        val rpeSeries = sanitizeSeries(inWeek.map { it.rpe?.toDouble() })
        val validDurations = durationSeries.mapNotNull { it }
        val validRpe = rpeSeries.mapNotNull { it }.filter { it > 0.0 }
        val totalMinutes = validDurations.sum().takeIf { it.isFinite() } ?: 0.0
        val averageRpe = if (validRpe.isEmpty()) {
            null
        } else {
            validRpe.average().takeIf { it.isFinite() }
        }
        val chart = inWeek.mapIndexed { index, session ->
            HiitChartPoint(
                sessionId = session.id,
                dateEpochMillis = session.dateEpochMillis,
                durationMinutes = durationSeries[index],
                rpe = rpeSeries[index],
            )
        }
        return HiitWeeklySummary(
            weekStartEpochMillis = start,
            sessionCount = inWeek.size,
            totalMinutes = totalMinutes,
            averageRpe = averageRpe,
            chart = chart,
        )
    }

    /** `NaN`, `∞`, negatif ve `null` değerleri `null`'a çevirir (eksik nokta bırakır). */
    fun sanitizeSeries(values: List<Double?>): List<Double?> = values.map { value ->
        value?.takeIf { it.isFinite() && it >= 0.0 }
    }
}

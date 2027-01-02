package com.fatiguelab.app.ui.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** UI'da tutarlı Türkçe tarih/sayı biçimlendirmesi. */
object UiFormat {
    val TR_LOCALE: Locale = Locale.forLanguageTag("tr-TR")

    fun dateShort(epochMillis: Long): String =
        format(epochMillis, "d MMM", TimeZone.getDefault())

    fun dateShortUtc(epochMillis: Long): String =
        format(epochMillis, "d MMM", TimeZone.getTimeZone("UTC"))

    fun dateLong(epochMillis: Long): String =
        format(epochMillis, "d MMM yyyy", TimeZone.getDefault())

    fun dateLongUtc(epochMillis: Long): String =
        format(epochMillis, "d MMM yyyy", TimeZone.getTimeZone("UTC"))

    fun dateTimeShort(epochMillis: Long): String =
        format(epochMillis, "d MMM yyyy HH:mm", TimeZone.getDefault())

    fun weekdayShortUtc(epochMillis: Long): String =
        format(epochMillis, "EEE", TimeZone.getTimeZone("UTC"))

    fun dayOfMonthUtc(epochMillis: Long): String =
        format(epochMillis, "d", TimeZone.getTimeZone("UTC"))

    fun dayOfMonth(epochMillis: Long): String =
        format(epochMillis, "d", TimeZone.getDefault())

    fun monthShort(epochMillis: Long): String =
        format(epochMillis, "MMM", TimeZone.getDefault())

    fun weekdayShort(epochMillis: Long): String =
        format(epochMillis, "EEE", TimeZone.getDefault())

    private fun format(epochMillis: Long, pattern: String, timeZone: TimeZone): String {
        val formatter = SimpleDateFormat(pattern, TR_LOCALE)
        formatter.timeZone = timeZone
        return formatter.format(Date(epochMillis))
    }

    /** Örn. 1234.5 → "1.234,5"; tam sayıysa ondalık göstermez. */
    fun number(value: Double, maxFractionDigits: Int = 1): String {
        if (!value.isFinite()) return "0"
        val format = NumberFormat.getNumberInstance(TR_LOCALE).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = maxFractionDigits
        }
        return format.format(value)
    }

    fun kg(value: Double): String = "${number(value, 1)} kg"

    fun cr10(value: Double?): String = if (value == null || !value.isFinite()) "–" else number(value, 1)

    /** İşaretli tam sayı: "+12", "-4", "0". */
    fun signedInt(value: Int): String = when {
        value > 0 -> "+$value"
        value < 0 -> value.toString()
        else -> "0"
    }

    /** İşaretli ondalık: "+1,5 kg", "-250 kg", "0 kg". */
    fun signedKg(value: Double): String {
        if (!value.isFinite() || abs(value) < 0.005) return "0 kg"
        val sign = if (value > 0) "+" else "-"
        return "$sign${kg(abs(value))}"
    }

    fun signedPercent(value: Double): String {
        if (!value.isFinite() || abs(value) < 0.05) return "%0"
        val sign = if (value > 0) "+" else "-"
        return "$sign%${number(abs(value), 1)}"
    }

    fun signedNumber(value: Double): String {
        if (!value.isFinite() || abs(value) < 0.005) return "0"
        val sign = if (value > 0) "+" else "-"
        return "$sign${number(abs(value), 1)}"
    }
}

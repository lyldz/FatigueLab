package com.fatiguelab.app.domain.model

/**
 * Aktif programın mevcut konumu: faz / hafta / gün ve gün adı.
 *
 * [rawLabel] örnek: `"Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi"`.
 */
data class ProgramPosition(
    val programName: String = DEFAULT_PROGRAM_NAME,
    val phase: Int = 1,
    val week: Int = 1,
    val day: Int = 1,
    val dayName: String? = null,
) {
    val baseLabel: String
        get() = formatLabel(phase = phase, week = week, day = day)

    /** Ham etiket; gün adı varsa `"Faz X • Hafta Y • Gün Z — Gün Adı"` biçimindedir. */
    val rawLabel: String
        get() = formatLabel(phase = phase, week = week, day = day, dayName = dayName)

    companion object {
        const val DEFAULT_PROGRAM_NAME = "Aktif Program"
        const val WEEKS_PER_PHASE = 4

        fun formatLabel(phase: Int, week: Int, day: Int, dayName: String? = null): String {
            val base = "Faz ${phase.coerceAtLeast(1)} • Hafta ${week.coerceAtLeast(1)} • Gün ${day.coerceAtLeast(1)}"
            val cleanDayName = dayName?.trim().orEmpty()
            return if (cleanDayName.isEmpty()) base else "$base — $cleanDayName"
        }

        /** Hafta numarasından (4 haftalık mezosikl) faz türetir: 1-4 → Faz 1, 5-8 → Faz 2. */
        fun phaseForWeek(week: Int): Int {
            val safeWeek = week.coerceAtLeast(1)
            return ((safeWeek - 1) / WEEKS_PER_PHASE) + 1
        }
    }
}

/** Program başlıklarından veya son antrenman kaydından çıkan konum ipucu. */
data class WorkoutPositionHint(
    val programName: String? = null,
    val phase: Int? = null,
    val week: Int? = null,
    val dayInWeek: Int? = null,
    val dayName: String? = null,
)

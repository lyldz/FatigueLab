package com.fatiguelab.app.data.remote

import com.fatiguelab.app.domain.model.ProgramPosition
import com.fatiguelab.app.domain.model.WorkoutPositionHint

/** Program metninden çıkarılan başlık bilgileri. */
data class ParsedProgramHeadings(
    val phase: Int? = null,
    val week: Int? = null,
    val day: Int? = null,
    val dayName: String? = null,
    val programName: String? = null,
)

/**
 * Liftoscript program metninden ve antrenman geçmişi başlıklarından
 * **Faz / Hafta / Gün** konumunu çıkarır.
 *
 * Desteklenen başlık biçimleri (büyük/küçük harf duyarsız, İngilizce + Türkçe):
 * - `# Phase 2`, `# Faz 2`, `## 2. Faz`
 * - `# Week 5`, `# Hafta 5`, `## 5. Hafta`
 * - `## Day 4`, `## Gün 4`, `### 4. Gün`, `dayInWeek: 4`
 * - `## Day 4 — Alt & Üst Vücut Hipertrofi` (gün adı tire/iki nokta sonrası)
 * - Geçmiş kaydı başlığı: `program: "..." / dayName: "..." / week: 5 / dayInWeek: 4`
 * - Aynı satırda birden fazla alan: `# Week 5 • Phase 2`
 *
 * Eksik alanlar güvenli varsayılanlara düşer: hafta 1, gün 1; faz açıkça
 * verilmemişse haftadan türetilir (4 haftalık mezosikl: hafta 5 → Faz 2).
 */
class LiftosaurProgramParser {

    /**
     * Aktif konumu üretir. [latestWorkout] (son antrenman kaydı veya
     * `/workout/next`) varsa hafta/gün/gün adı için program başlıklarına göre
     * önceliklidir.
     */
    fun parsePosition(
        programText: String?,
        programName: String? = null,
        latestWorkout: WorkoutPositionHint? = null,
    ): ProgramPosition {
        val headings = parseHeadings(programText)

        val week = sanitizePositive(latestWorkout?.week)
            ?: sanitizePositive(headings.week)
            ?: 1
        val day = sanitizePositive(latestWorkout?.dayInWeek)
            ?: sanitizePositive(headings.day)
            ?: 1
        val phase = sanitizePositive(latestWorkout?.phase)
            ?: sanitizePositive(headings.phase)
            ?: ProgramPosition.phaseForWeek(week)
        val dayName = listOfNotNull(latestWorkout?.dayName, headings.dayName)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        val name = listOfNotNull(programName, latestWorkout?.programName, headings.programName)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: ProgramPosition.DEFAULT_PROGRAM_NAME

        return ProgramPosition(
            programName = name,
            phase = phase,
            week = week,
            day = day,
            dayName = dayName,
        )
    }

    /** Program metnindeki başlıklardan ilk görülen Faz/Hafta/Gün değerlerini çıkarır. */
    fun parseHeadings(programText: String?): ParsedProgramHeadings {
        if (programText.isNullOrBlank()) return ParsedProgramHeadings()

        var phase: Int? = null
        var week: Int? = null
        var day: Int? = null
        var dayName: String? = null
        var programName: String? = null

        val lines = programText.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("//")) continue

            // `dayName: "..."` ve `program: "..."` metadata satırları
            parseDayNameMetadata(line)?.let { if (dayName.isNullOrBlank()) dayName = it }
            parseProgramMetadata(line)?.let { if (programName.isNullOrBlank()) programName = it }

            val heading = headingTextOf(line) ?: continue

            if (phase == null) {
                phase = extractFirstInt(heading, PHASE_PATTERNS)
            }
            if (week == null) {
                week = extractFirstInt(heading, WEEK_PATTERNS)
            }
            if (day == null) {
                val dayMatch = findFirstMatch(heading, DAY_PATTERNS)
                if (dayMatch != null) {
                    val value = dayMatch.groupValues[1].toIntOrNull()
                    if (value != null && value > 0) {
                        day = value
                        if (dayName.isNullOrBlank()) {
                            dayName = extractDayName(heading, dayMatch.range.last)
                        }
                    }
                }
            }
        }

        return ParsedProgramHeadings(
            phase = phase,
            week = week,
            day = day,
            dayName = dayName,
            programName = programName,
        )
    }

    /** Geçmiş kaydı başlığından (`... / program: "..." / week: 5 / dayInWeek: 4 ...`) konum ipucu çıkarır. */
    fun parseHistoryHeader(historyText: String): WorkoutPositionHint {
        if (historyText.isBlank()) return WorkoutPositionHint()
        val header = historyText.substringBefore("exercises:", missingDelimiterValue = historyText)

        var programName: String? = null
        var dayName: String? = null
        var week: Int? = null
        var dayInWeek: Int? = null
        var day: Int? = null
        var phase: Int? = null

        val metadataRegex = Regex(
            """(?i)\b(dayInWeek|dayName|program|week|day|phase|faz)\s*:\s*("[^"]*"|[^\s/]+)""",
        )
        for (match in metadataRegex.findAll(header)) {
            val key = match.groupValues[1].lowercase()
            val rawValue = match.groupValues[2].trim().trim('"')
            when (key) {
                "dayinweek" -> dayInWeek = rawValue.toIntOrNull()
                "dayname" -> dayName = rawValue.takeIf { it.isNotBlank() }
                "program" -> programName = rawValue.takeIf { it.isNotBlank() }
                "week" -> week = rawValue.toIntOrNull()
                "day" -> day = rawValue.toIntOrNull()
                "phase", "faz" -> phase = rawValue.toIntOrNull()
            }
        }

        return WorkoutPositionHint(
            programName = programName,
            phase = phase,
            week = week,
            dayInWeek = dayInWeek ?: day,
            dayName = dayName,
        )
    }

    /** `"Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi"` biçiminde etiket üretir. */
    fun formatLabel(phase: Int, week: Int, day: Int, dayName: String? = null): String =
        ProgramPosition.formatLabel(phase = phase, week = week, day = day, dayName = dayName)

    private fun headingTextOf(line: String): String? {
        if (line.startsWith("#")) {
            return line.trimStart('#').trim().takeIf { it.isNotEmpty() }
        }
        if ('/' in line) return null
        return if (HEADING_KEYWORDS.containsMatchIn(line)) line else null
    }

    private fun extractDayName(heading: String, numberEndIndex: Int): String? {
        if (numberEndIndex + 1 >= heading.length) return null
        val remainder = heading.substring(numberEndIndex + 1)
            .trim()
            .trimStart('-', '–', '—', ':', '|', '/', '•', '.', '(', ')', ' ')
            .trimEnd()
        if (remainder.isEmpty()) return null
        if (HEADING_KEYWORDS_PREFIX.containsMatchIn(remainder)) return null
        return remainder
    }

    private fun parseDayNameMetadata(line: String): String? {
        val match = Regex("""(?i)\bdayName\s*[:=]\s*"([^"]*)"""").find(line) ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
    }

    private fun parseProgramMetadata(line: String): String? {
        val match = Regex("""(?i)\bprogram\s*[:=]\s*"([^"]*)"""").find(line) ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
    }

    private fun extractFirstInt(text: String, patterns: List<Regex>): Int? {
        val match = findFirstMatch(text, patterns) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
    }

    private fun findFirstMatch(text: String, patterns: List<Regex>): MatchResult? {
        for (pattern in patterns) {
            val match = pattern.find(text)
            if (match != null && match.groupValues[1].toIntOrNull() != null) return match
        }
        return null
    }

    private fun sanitizePositive(value: Int?): Int? = value?.takeIf { it > 0 }

    companion object {
        private val PHASE_PATTERNS = listOf(
            Regex("""(?i)\b(?:phase|faz)\s*[:#=-]?\s*(\d{1,3})\b"""),
            Regex("""(?i)\b(\d{1,3})\.?\s*(?:phase|faz)\b"""),
        )
        private val WEEK_PATTERNS = listOf(
            Regex("""(?i)\b(?:week|hafta)\s*[:#=-]?\s*(\d{1,3})\b"""),
            Regex("""(?i)\b(\d{1,3})\.?\s*(?:week|hafta)\b"""),
        )
        private val DAY_PATTERNS = listOf(
            Regex("""(?i)\bdayInWeek\s*[:=]\s*(\d{1,3})\b"""),
            Regex("""(?i)\b(?:day|gün)\s*[:#=-]?\s*(\d{1,3})\b"""),
            Regex("""(?i)\b(\d{1,3})\.?\s*(?:day|gün)\b"""),
        )
        private val HEADING_KEYWORDS = Regex(
            """(?i)(?:^|\s)(?:#+\s*)?(?:phase|faz|week|hafta|dayInWeek|day|gün)\b.*\d|\b(?:phase|faz|week|hafta|dayInWeek|day|gün)\s*[:=#-]\s*\d""",
        )
        private val HEADING_KEYWORDS_PREFIX = Regex(
            """(?i)^(?:dayInWeek|phase|faz|week|hafta|day|gün)\b""",
        )
    }
}

package com.fatiguelab.app.data.remote

import com.fatiguelab.app.domain.model.LiftosaurHistoryRecord
import com.fatiguelab.app.domain.model.WeightMath
import com.fatiguelab.app.domain.model.WorkoutHistoryExercise
import com.fatiguelab.app.domain.model.WorkoutHistoryRecord
import com.fatiguelab.app.domain.model.WorkoutHistorySet
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Liftoscript Workouts (geçmiş kaydı `text`) biçimini ayrıştırır:
 *
 * ```
 * 2026-03-01T10:00:00Z / program: "5/3/1" / dayName: "Squat Day" / week: 1 / dayInWeek: 1 / duration: 3600s / exercises: {
 *   Squat, Barbell / 3x5 185lb @8 / warmup: 1x5 95lb / target: 3x5 185lb 120s
 *   Leg Press / 3x10 200kg
 * }
 * ```
 *
 * Ağırlıklar kg'a çevrilir (`lb` → kg), RPE `@8.5` biçiminden okunur, ısınma
 * setleri `isWarmup = true` olarak işaretlenir. Hatalı/eksik bölümler tüm
 * kaydı düşürmez; güvenli biçimde atlanır.
 */
class LiftosaurHistoryParser {

    fun parse(record: LiftosaurHistoryRecord): WorkoutHistoryRecord =
        parse(remoteId = record.id, text = record.text)

    fun parse(remoteId: String, text: String): WorkoutHistoryRecord {
        if (text.isBlank()) {
            return WorkoutHistoryRecord(remoteId = remoteId, rawText = text)
        }

        val exercisesOpen = EXERCISES_OPEN_REGEX.find(text)
        val headerPart: String
        val bodyPart: String
        if (exercisesOpen != null) {
            headerPart = text.substring(0, exercisesOpen.range.first)
            val afterOpen = text.substring(exercisesOpen.range.last + 1)
            val closeIndex = afterOpen.lastIndexOf('}')
            bodyPart = if (closeIndex >= 0) afterOpen.substring(0, closeIndex) else afterOpen
        } else {
            // `exercises: {` yoksa: gövde tamamen egzersiz satırı olabilir.
            headerPart = ""
            bodyPart = text
        }

        val header = parseHeader(headerPart)
        val exercises = parseExercises(bodyPart)

        return WorkoutHistoryRecord(
            remoteId = remoteId,
            dateEpochMillis = header.dateEpochMillis ?: 0L,
            dateRaw = header.dateRaw,
            programName = header.programName,
            dayName = header.dayName,
            week = header.week,
            dayInWeek = header.dayInWeek,
            durationSeconds = header.durationSeconds,
            exercises = exercises,
            rawText = text,
        )
    }

    /** Başlık bölümünü (tarih + `anahtar: değer` alanları) ayrıştırır. */
    private fun parseHeader(headerPart: String): ParsedHeader {
        if (headerPart.isBlank()) return ParsedHeader()
        val sections = splitSections(headerPart, '/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (sections.isEmpty()) return ParsedHeader()

        var dateRaw: String? = null
        var programName: String? = null
        var dayName: String? = null
        var week: Int? = null
        var dayInWeek: Int? = null
        var durationSeconds: Long? = null

        sections.forEachIndexed { index, section ->
            val colon = section.indexOf(':')
            val key = if (colon > 0) section.substring(0, colon).trim().lowercase() else ""
            val isMetadata = colon > 0 && META_KEY_REGEX.matches(section.substring(0, colon).trim())
            if (!isMetadata && index == 0) {
                dateRaw = section
                return@forEachIndexed
            }
            if (!isMetadata) return@forEachIndexed
            val value = unquote(section.substring(colon + 1).trim())
            when (key) {
                "program" -> programName = value.takeIf { it.isNotBlank() }
                "dayname" -> dayName = value.takeIf { it.isNotBlank() }
                "week" -> week = value.trim().toIntOrNull()?.takeIf { it > 0 }
                "dayinweek" -> dayInWeek = value.trim().toIntOrNull()?.takeIf { it > 0 }
                "day" -> if (dayInWeek == null) {
                    dayInWeek = value.trim().toIntOrNull()?.takeIf { it > 0 }
                }
                "duration" -> durationSeconds = parseDurationSeconds(value)
                else -> Unit
            }
        }

        // Metin sırası farklıysa (ör. tarih ilk değilse) tarih adayını yine yakala.
        if (dateRaw == null) {
            dateRaw = sections.firstOrNull { parseDateEpochMillis(it) != null }
        }

        return ParsedHeader(
            dateEpochMillis = parseDateEpochMillis(dateRaw),
            dateRaw = dateRaw,
            programName = programName,
            dayName = dayName,
            week = week,
            dayInWeek = dayInWeek,
            durationSeconds = durationSeconds,
        )
    }

    private fun parseExercises(bodyPart: String): List<WorkoutHistoryExercise> {
        if (bodyPart.isBlank()) return emptyList()
        val exercises = ArrayList<WorkoutHistoryExercise>()

        for (rawLine in bodyPart.split('\n')) {
            val line = stripLineComment(rawLine).trim()
            if (line.isEmpty()) continue

            val sections = splitSections(line, '/')
            if (sections.size < 2) continue
            val exerciseHeader = sections.firstOrNull()?.trim().orEmpty()
            if (exerciseHeader.isEmpty()) continue

            val (name, equipment) = parseExerciseHeader(exerciseHeader)
            if (name.isEmpty()) continue

            val sets = ArrayList<WorkoutHistorySet>()
            var nextOrder = 0
            for (section in sections.drop(1)) {
                val trimmed = section.trim()
                if (trimmed.isEmpty()) continue

                val propertyMatch = PROPERTY_SECTION_REGEX.matchEntire(trimmed)
                if (propertyMatch != null) {
                    val keyword = propertyMatch.groupValues[1].lowercase()
                    val value = propertyMatch.groupValues[2].trim()
                    if (keyword == "warmup") {
                        val parsed = parseSetList(value, isWarmup = true, startOrder = nextOrder)
                        sets.addAll(parsed)
                        nextOrder += parsed.size
                    }
                    // target / timer / progress / notes gibi diğer alanlar yok sayılır.
                } else {
                    val parsed = parseSetList(trimmed, isWarmup = false, startOrder = nextOrder)
                    sets.addAll(parsed)
                    nextOrder += parsed.size
                }
            }

            exercises.add(
                WorkoutHistoryExercise(
                    name = name,
                    equipment = equipment,
                    sets = sets,
                ),
            )
        }
        return exercises
    }

    private fun parseExerciseHeader(header: String): Pair<String, String?> {
        val commaIndex = header.indexOf(',')
        return if (commaIndex >= 0) {
            val name = header.substring(0, commaIndex).trim()
            val equipment = header.substring(commaIndex + 1).trim().takeIf { it.isNotEmpty() }
            name to equipment
        } else {
            header.trim() to null
        }
    }

    private fun parseSetList(value: String, isWarmup: Boolean, startOrder: Int): List<WorkoutHistorySet> {
        if (value.isBlank()) return emptyList()
        val result = ArrayList<WorkoutHistorySet>()
        var order = startOrder
        for (token in splitSections(value, ',')) {
            val sets = parseSetToken(token.trim(), isWarmup = isWarmup, startOrder = order)
            if (sets.isEmpty()) continue
            result.addAll(sets)
            order += sets.size
        }
        return result
    }

    /**
     * Bir set ifadesini ayrıştırır. Liftoscript'te `3x5 185lb` → 3 set × 5 tekrar
     * anlamına gelir; bu yüzden ilk sayı set adedi, ikinci sayı tekrardır.
     * Set aralığı `3x5-8` ise üst tekrar (8) alınır. Tek taraflı
     * `1x5|3` (completedReps|completedRepsLeft) için iki taraf toplanır (8).
     * Aynı ifadeden [count] adet set üretilir. Tamamlanan set bölümü `target:`
     * planlanan değerlerinin önündedir; hedef bölümü çalışma seti sayılmaz.
     */
    private fun parseSetToken(token: String, isWarmup: Boolean, startOrder: Int): List<WorkoutHistorySet> {
        if (token.isBlank()) return emptyList()
        val labelStripped = token.replace(SET_LABEL_REGEX, " ").trim()
        if (labelStripped.isEmpty()) return emptyList()

        val repsMatch = REPS_REGEX.find(labelStripped)
        val weightMatch = WEIGHT_REGEX.find(labelStripped)
        val rpeMatch = RPE_REGEX.find(labelStripped)
        val timerMatch = TIMER_REGEX.find(labelStripped)

        val count = repsMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, MAX_SET_COUNT) ?: 1
        val repsText = repsMatch?.groupValues?.getOrNull(4)?.takeIf { it.isNotEmpty() }
            ?: repsMatch?.groupValues?.getOrNull(2)
        val unilateralOtherSide = repsMatch?.groupValues?.getOrNull(3)?.toIntOrNull()
        val baseReps = repsText?.toIntOrNull()
        val reps = if (baseReps != null && unilateralOtherSide != null) {
            baseReps + unilateralOtherSide
        } else {
            baseReps
        }
        val weightRaw = weightMatch?.value?.trim()
        val weightKg = weightRaw?.let { WeightMath.parseWeightToKg(it) } ?: 0.0
        val rpe = rpeMatch?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0.0 }

        if (reps == null && weightMatch == null && timerMatch == null) return emptyList()
        // Yalnızca "?" veya anlamsız işaretlerden oluşan setler atlanır.
        if ((reps ?: 0) <= 0 && weightKg <= 0.0 && timerMatch == null) return emptyList()

        val safeReps = (reps ?: 0).coerceAtLeast(0)
        val roundedWeight = WeightMath.round2(weightKg)
        return List(count) { index ->
            WorkoutHistorySet(
                reps = safeReps,
                weightKg = roundedWeight,
                weightRaw = weightRaw,
                rpe = rpe,
                isWarmup = isWarmup,
                setOrder = startOrder + index,
            )
        }
    }

    private fun stripLineComment(line: String): String {
        val commentIndex = line.indexOf("//")
        return if (commentIndex >= 0) line.substring(0, commentIndex) else line
    }

    /** Tırnak ve parantez içindeki ayırıcıları yok sayarak böler. */
    private fun splitSections(text: String, separator: Char): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var parenDepth = 0
        var inQuotes = false
        for (ch in text) {
            when {
                ch == '"' -> {
                    inQuotes = !inQuotes
                    current.append(ch)
                }

                inQuotes -> current.append(ch)
                ch == '(' -> {
                    parenDepth++
                    current.append(ch)
                }

                ch == ')' -> {
                    if (parenDepth > 0) parenDepth--
                    current.append(ch)
                }

                ch == separator && parenDepth == 0 -> {
                    result.add(current.toString())
                    current.clear()
                }

                else -> current.append(ch)
            }
        }
        result.add(current.toString())
        return result
    }

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
    }

    private fun parseDurationSeconds(raw: String): Long? =
        raw.trim().removeSuffix("s").removeSuffix("S").trim().toLongOrNull()?.takeIf { it >= 0 }

    companion object {
        private val EXERCISES_OPEN_REGEX = Regex("""(?i)\bexercises\s*:\s*\{""")
        private val META_KEY_REGEX = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")
        private val PROPERTY_SECTION_REGEX = Regex("""^([A-Za-z_][A-Za-z0-9_]*)\s*:\s*(.*)$""")
        private val REPS_REGEX = Regex("""(?i)(\d+)\s*x\s*(\d+)(?:\s*\|\s*(\d+))?(?:\s*-\s*(\d+))?(?!\d)(?!\s*s\b)""")
        private val WEIGHT_REGEX = Regex("""(?i)([+-]?\d+(?:\.\d+)?)\s*(?:lb|kg)\+?""")
        private val RPE_REGEX = Regex("""@\s*(\d+(?:\.\d+)?)""")
        private val TIMER_REGEX = Regex("""(?i)\b\d+\s*s\b""")
        private val SET_LABEL_REGEX = Regex("""\([^)]*\)""")
        private const val MAX_SET_COUNT = 50

        /**
         * Liftosaur tarih biçimlerini epoch millis'e çevirir:
         * ISO-8601 (`2026-03-01T10:00:00Z`), boşluklu ofsetli
         * (`2025-03-01 10:00:00 +00:00`), ofsetsiz yerel saat (UTC kabul edilir)
         * ve yalnızca tarih (`2026-03-01`). Ayrıştırılamazsa `null`.
         */
        fun parseDateEpochMillis(raw: String?): Long? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            text.toLongOrNull()?.let { return it }

            try {
                return Instant.parse(text).toEpochMilli()
            } catch (_: Exception) {
                // diğer biçimleri dene
            }

            val normalized = text
                .replace(
                    Regex("""^(\d{4}-\d{2}-\d{2})\s+(\d{2}:\d{2}(?::\d{2})?)"""),
                    "$1T$2",
                )
                .replace(Regex("""\s+([+-]\d{2}:?\d{2}|Z)$"""), "$1")
                .replace(Regex("""([+-]\d{2})(\d{2})$"""), "$1:$2")

            try {
                return OffsetDateTime.parse(normalized).toInstant().toEpochMilli()
            } catch (_: Exception) {
                // ofsetsiz olabilir
            }

            val localPatterns = listOf(
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"),
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
                DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            )
            for (formatter in localPatterns) {
                try {
                    val local = LocalDateTime.parse(text, formatter)
                    return local.toInstant(ZoneOffset.UTC).toEpochMilli()
                } catch (_: Exception) {
                    // sonraki biçim
                }
            }

            try {
                return LocalDate.parse(text.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            } catch (_: Exception) {
                return null
            }
        }
    }

    private data class ParsedHeader(
        val dateEpochMillis: Long? = null,
        val dateRaw: String? = null,
        val programName: String? = null,
        val dayName: String? = null,
        val week: Int? = null,
        val dayInWeek: Int? = null,
        val durationSeconds: Long? = null,
    )
}

package com.fatiguelab.app.data.importer

import com.fatiguelab.app.data.remote.LiftosaurHistoryParser
import com.fatiguelab.app.domain.model.WeightMath
import com.fatiguelab.app.domain.model.WeightUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Ayrıştırılmış Liftosaur JSON seti (çalışma veya ısınma). */
data class ParsedLiftosaurSet(
    val reps: Int,
    val weightKg: Double,
    val rpe: Double?,
    val isAmrap: Boolean = false,
    val isWarmup: Boolean = false,
)

/** Ayrıştırılmış Liftosaur JSON egzersizi. */
data class ParsedLiftosaurExercise(
    val name: String,
    val equipment: String? = null,
    val sets: List<ParsedLiftosaurSet> = emptyList(),
    val warmupSets: List<ParsedLiftosaurSet> = emptyList(),
    /** `settings.exercises[id].meta` üzerinden çözülen birincil kas grubu. */
    val muscleGroup: String? = null,
    val secondaryMuscleGroups: List<String> = emptyList(),
    /** `ExerciseMapper` için anatomik kas adı → çarpan haritası. */
    val muscleOverrides: Map<String, Double> = emptyMap(),
)

/** Ayrıştırılmış Liftosaur antrenman geçmişi kaydı. */
data class ParsedLiftosaurRecord(
    val id: String? = null,
    val dateEpochMillis: Long,
    val programName: String? = null,
    val dayName: String? = null,
    val week: Int? = null,
    val dayInWeek: Int? = null,
    val durationSeconds: Long? = null,
    val exercises: List<ParsedLiftosaurExercise> = emptyList(),
)

sealed interface LiftosaurJsonParseResult {
    data class Parsed(val records: List<ParsedLiftosaurRecord>) : LiftosaurJsonParseResult

    data class Invalid(val messageTr: String) : LiftosaurJsonParseResult
}

/**
 * Barbellistics `MUSCLE_TO_GROUP` ve `liftoMuscleFromMeta` mantığının Kotlin
 * uyarlaması: Liftosaur özel egzersizlerinin anatomik kas adlarını 7 gösterim
 * grubuna eşler.
 */
object LiftosaurMuscleMeta {
    /** Kaynak: `marceauboul/barbellistics` v0.2.18 `app.js` (`MUSCLE_TO_GROUP`, MIT). */
    val MUSCLE_TO_GROUP: Map<String, String> = mapOf(
        "Pectoralis Major Clavicular Head" to "Chest",
        "Pectoralis Major Sternal Head" to "Chest",
        "Serratus Anterior" to "Chest",
        "Latissimus Dorsi" to "Back",
        "Trapezius Upper Fibers" to "Back",
        "Trapezius Middle Fibers" to "Back",
        "Trapezius Lower Fibers" to "Back",
        "Erector Spinae" to "Back",
        "Teres Major" to "Back",
        "Teres Minor" to "Back",
        "Infraspinatus" to "Back",
        "Quadriceps" to "Legs",
        "Hamstrings" to "Legs",
        "Gluteus Maximus" to "Legs",
        "Gluteus Medius" to "Legs",
        "Gastrocnemius" to "Legs",
        "Soleus" to "Legs",
        "Adductor Magnus" to "Legs",
        "Adductor Longus" to "Legs",
        "Adductor Brevis" to "Legs",
        "Tensor Fasciae Latae" to "Legs",
        "Iliopsoas" to "Legs",
        "Sartorius" to "Legs",
        "Tibialis Anterior" to "Legs",
        "Pectineous" to "Legs",
        "Deltoid Anterior" to "Shoulders",
        "Deltoid Lateral" to "Shoulders",
        "Deltoid Posterior" to "Shoulders",
        "Levator Scapulae" to "Shoulders",
        "Biceps Brachii" to "Arms",
        "Brachialis" to "Arms",
        "Brachioradialis" to "Arms",
        "Triceps Brachii" to "Arms",
        "Wrist Flexors" to "Arms",
        "Wrist Extensors" to "Arms",
        "Rectus Abdominis" to "Core",
        "Obliques" to "Core",
        "Sternocleidomastoid" to "Shoulders",
        "Splenius" to "Back",
    )

    data class MuscleGroupResult(
        val primary: String,
        val secondaryGroups: List<String>,
    )

    /** `meta.targetMuscles` / `meta.synergistMuscles` → birincil + ikincil gruplar. */
    fun muscleFromMeta(meta: JsonObject?): MuscleGroupResult? {
        if (meta == null) return null
        val targets = stringArray(meta, "targetMuscles")
        val synergists = stringArray(meta, "synergistMuscles")
        val tally = LinkedHashMap<String, Int>()
        for (muscle in targets) {
            val group = MUSCLE_TO_GROUP[muscle.trim()] ?: continue
            tally[group] = (tally[group] ?: 0) + 1
        }
        var primary: String? = null
        var best = 0
        for ((group, count) in tally) {
            if (count > best) {
                best = count
                primary = group
            }
        }
        if (primary == null) return null
        val secondary = LinkedHashSet<String>()
        for ((group, _) in tally) {
            if (group != primary) secondary.add(group)
        }
        for (muscle in synergists) {
            val group = MUSCLE_TO_GROUP[muscle.trim()] ?: continue
            if (group != primary) secondary.add(group)
        }
        return MuscleGroupResult(primary = primary, secondaryGroups = secondary.toList())
    }

    /**
     * Özel egzersiz meta kaslarını `ExerciseMapper`'ın beklediği
     * `kas adı → çarpan` haritasına çevirir (hedef 1.0, yardımcı 0.5).
     */
    fun muscleOverrides(meta: JsonObject?): Map<String, Double> {
        if (meta == null) return emptyMap()
        val overrides = LinkedHashMap<String, Double>()
        for (muscle in stringArray(meta, "targetMuscles")) {
            val name = muscle.trim()
            if (name.isNotEmpty()) overrides[name] = 1.0
        }
        for (muscle in stringArray(meta, "synergistMuscles")) {
            val name = muscle.trim()
            if (name.isNotEmpty()) overrides.putIfAbsent(name, 0.5)
        }
        return overrides
    }

    private fun stringArray(obj: JsonObject, key: String): List<String> {
        val array = obj[key] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val primitive = element as? JsonPrimitive ?: return@mapNotNull null
            if (primitive is JsonNull) return@mapNotNull null
            primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }
    }
}

/**
 * Çevrimdışı Liftosaur JSON yedeğini ayrıştırır.
 *
 * Desteklenen kök biçimler: çıplak geçmiş dizisi, `{ history: [...] }`,
 * `{ records: [...] }`, `{ storage: { history/records, settings } }`.
 * `parseLiftosaurJSON` / `liftoSetsFromJSON` / `liftoMuscleFromMeta`
 * davranışları `marceauboul/barbellistics` v0.2.18 (MIT) referansına göre
 * uyarlanmıştır.
 */
object LiftosaurJsonParser {
    /** Güvenli üst sınır: 10 MiB; aşan dosyalar okunmadan Türkçe hatayla reddedilir. */
    const val MAX_JSON_BYTES: Int = 10 * 1024 * 1024

    const val ERR_EMPTY = "Dosya boş. Lütfen bir Liftosaur JSON yedeği seçin."
    const val ERR_TOO_LARGE = "Dosya çok büyük (en fazla 10 MB desteklenir)."
    const val ERR_INVALID_JSON = "Geçersiz JSON dosyası. Dosyanın bozuk olmadığından emin olup tekrar deneyin."
    const val ERR_UNRECOGNIZED = "Liftosaur JSON biçimi tanınmadı. 'history' veya 'records' dizisi bekleniyordu."
    const val ERR_NO_RECORDS = "Dosyada içe aktarılacak antrenman kaydı bulunamadı."
    const val ERR_NO_VALID_DATA = "Dosyadaki kayıtlarda geçerli antrenman verisi bulunamadı."

    fun parse(text: String): LiftosaurJsonParseResult {
        if (text.isBlank()) return LiftosaurJsonParseResult.Invalid(ERR_EMPTY)
        if (text.toByteArray(Charsets.UTF_8).size > MAX_JSON_BYTES) {
            return LiftosaurJsonParseResult.Invalid(ERR_TOO_LARGE)
        }
        val trimmed = text.trim().removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return LiftosaurJsonParseResult.Invalid(ERR_EMPTY)

        val root: JsonElement = try {
            Json.parseToJsonElement(trimmed)
        } catch (_: Exception) {
            return LiftosaurJsonParseResult.Invalid(ERR_INVALID_JSON)
        }

        val rootObj = root as? JsonObject
        val historyArray = when {
            root is JsonArray -> root
            rootObj != null -> (rootObj["history"] as? JsonArray)
                ?: (rootObj["records"] as? JsonArray)
                ?: ((rootObj["storage"] as? JsonObject)?.get("history") as? JsonArray)
                ?: ((rootObj["storage"] as? JsonObject)?.get("records") as? JsonArray)

            else -> null
        }
        if (historyArray == null) {
            return LiftosaurJsonParseResult.Invalid(
                if (rootObj == null && root !is JsonArray) ERR_UNRECOGNIZED else ERR_NO_RECORDS,
            )
        }
        if (historyArray.isEmpty()) return LiftosaurJsonParseResult.Invalid(ERR_NO_RECORDS)

        val settings = (rootObj?.get("settings") as? JsonObject)
            ?: ((rootObj?.get("storage") as? JsonObject)?.get("settings") as? JsonObject)
            ?: JsonObject(emptyMap())
        val defaultUnit = parseUnit(settings.stringOrNull("units") ?: settings.stringOrNull("unit"))
            ?: WeightUnit.LB
        val customMap = (settings["exercises"] as? JsonObject) ?: JsonObject(emptyMap())

        val records = ArrayList<ParsedLiftosaurRecord>()
        for (item in historyArray) {
            val recordObj = item as? JsonObject ?: continue
            val date = parseDateValue(recordObj["date"]) ?: parseDateValue(recordObj["startTime"]) ?: continue
            val startTime = parseDateValue(recordObj["startTime"])
            val endTime = parseDateValue(recordObj["endTime"])
            val duration = when {
                endTime != null && startTime != null && endTime > startTime ->
                    ((endTime - startTime) / 1000L).coerceAtLeast(0L)

                else -> recordObj.doubleValue("duration")?.takeIf { it.isFinite() && it >= 0.0 }?.toLong()
            }
            val entries = (recordObj["entries"] as? JsonArray)
                ?: (recordObj["exercises"] as? JsonArray)
                ?: JsonArray(emptyList())
            val exercises = ArrayList<ParsedLiftosaurExercise>()
            for (entryElement in entries) {
                val entry = entryElement as? JsonObject ?: continue
                val exerciseObj = entry["exercise"] as? JsonObject ?: continue
                val exId = exerciseObj.stringOrNull("id").orEmpty()
                val customObj = customMap[exId] as? JsonObject
                val isCustom = customObj != null || exerciseObj.stringOrNull("vtype") == "custom_exercise"
                val name = customObj?.stringOrNull("name")?.takeIf { it.isNotBlank() }
                    ?: exerciseObj.stringOrNull("name")?.takeIf { it.isNotBlank() }
                    ?: liftoExerciseName(exId)
                val equipment = exerciseObj.stringOrNull("equipment")?.takeIf { it.isNotBlank() }?.let(::liftoTitleCase)
                val sets = parseSets(entry["sets"] as? JsonArray, defaultUnit, isWarmup = false)
                val warmupSets = parseSets(entry["warmupSets"] as? JsonArray, defaultUnit, isWarmup = true)
                if (sets.isEmpty() && warmupSets.isEmpty()) continue
                val meta = (customObj?.get("meta") as? JsonObject)
                    ?: (exerciseObj["meta"] as? JsonObject)
                val muscleGroup = if (isCustom) LiftosaurMuscleMeta.muscleFromMeta(meta) else null
                exercises.add(
                    ParsedLiftosaurExercise(
                        name = name,
                        equipment = equipment,
                        sets = sets,
                        warmupSets = warmupSets,
                        muscleGroup = muscleGroup?.primary,
                        secondaryMuscleGroups = muscleGroup?.secondaryGroups.orEmpty(),
                        muscleOverrides = if (isCustom) LiftosaurMuscleMeta.muscleOverrides(meta) else emptyMap(),
                    ),
                )
            }
            if (exercises.isEmpty()) continue
            records.add(
                ParsedLiftosaurRecord(
                    id = recordObj.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() },
                    dateEpochMillis = date,
                    programName = recordObj.stringOrNull("programName")?.takeIf { it.isNotBlank() }
                        ?: recordObj.stringOrNull("program")?.takeIf { it.isNotBlank() },
                    dayName = recordObj.stringOrNull("dayName")?.takeIf { it.isNotBlank() },
                    week = recordObj.intValue("week")?.takeIf { it > 0 },
                    dayInWeek = recordObj.intValue("dayInWeek")?.takeIf { it > 0 },
                    durationSeconds = duration,
                    exercises = exercises,
                ),
            )
        }
        if (records.isEmpty()) return LiftosaurJsonParseResult.Invalid(ERR_NO_VALID_DATA)
        return LiftosaurJsonParseResult.Parsed(records)
    }

    /**
     * `liftoSetsFromJSON` uyarlaması:
     * - `isCompleted == false` setler atlanır.
     * - `completedReps` > `reps`, `completedWeight` > `weight`, `completedRpe` > `rpe`.
     * - Tek taraflı (`isUnilateral`) sette `completedRepsLeft` varsa iki taraf toplanır.
     * - Ağırlık `{ value, unit }` nesnesinden kg'a çevrilir.
     */
    private fun parseSets(
        rawSets: JsonArray?,
        defaultUnit: WeightUnit,
        isWarmup: Boolean,
    ): List<ParsedLiftosaurSet> {
        if (rawSets == null) return emptyList()
        val result = ArrayList<ParsedLiftosaurSet>()
        for (element in rawSets) {
            val set = element as? JsonObject ?: continue
            if (set.booleanValue("isCompleted") == false) continue
            val completedReps = set.intValue("completedReps")
            val plannedReps = set.intValue("reps")
            var reps: Int? = completedReps ?: plannedReps
            if (reps == null) continue
            val isUnilateral = set.booleanValue("isUnilateral") == true
            val completedRepsLeft = set.intValue("completedRepsLeft")
            if (isUnilateral && completedRepsLeft != null) {
                reps = (completedReps ?: 0) + completedRepsLeft
            }
            val weightObj = weightObject(set, "completedWeight") ?: weightObject(set, "weight")
            val weightValue = weightObj?.doubleValue("value")?.takeIf { it.isFinite() } ?: 0.0
            val unit = parseUnit(weightObj?.stringOrNull("unit")) ?: defaultUnit
            val weightKg = WeightMath.round2(WeightMath.toKg(weightValue.coerceAtLeast(0.0), unit))
                .takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
            val rpe = set.doubleValue("completedRpe") ?: set.doubleValue("rpe")
            result.add(
                ParsedLiftosaurSet(
                    reps = reps.coerceAtLeast(0),
                    weightKg = weightKg,
                    rpe = rpe?.takeIf { it.isFinite() && it > 0.0 },
                    isAmrap = set.booleanValue("isAmrap") == true,
                    isWarmup = isWarmup,
                ),
            )
        }
        return result
    }

    private fun weightObject(set: JsonObject, key: String): JsonObject? {
        val obj = set[key] as? JsonObject ?: return null
        val value = obj["value"] ?: return null
        if (value is JsonNull) return null
        if (value !is JsonPrimitive) return null
        return obj
    }

    private fun parseUnit(raw: String?): WeightUnit? = when (raw?.trim()?.lowercase()) {
        "kg", "kgs", "kilogram" -> WeightUnit.KG
        "lb", "lbs", "pound" -> WeightUnit.LB
        else -> null
    }

    private fun parseDateValue(element: JsonElement?): Long? {
        if (element == null || element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val content = primitive.contentOrNull?.trim().orEmpty()
        if (content.isEmpty()) return null
        val numeric = content.toLongOrNull()
        if (numeric != null) {
            if (numeric <= 0L) return null
            return if (numeric >= 100_000_000_000L) numeric else numeric * 1000L
        }
        return LiftosaurHistoryParser.parseDateEpochMillis(content)
    }

    /**
     * Kaynak `liftoExerciseName`: bilinen ad yoksa camelCase id'yi başlığa çevirir.
     *
     * Liftosaur'un yerleşik tekil-kelime kimlikleri (`squat`, `deadlift`, `dip`…)
     * camelCase kuralına takılmadığı için yalnızca bu adlar için salt-okunur bir
     * katalog eşlemesi kullanılır. API/JSON'daki açık `exercise.name` veya
     * `settings.exercises[id].name` alanları her zaman bu eşlemeden önce gelir;
     * dolayısıyla özgün İngilizce ad asla ezilmez.
     */
    private fun liftoExerciseName(id: String): String {
        val trimmed = id.trim()
        if (trimmed.isEmpty()) return "Unknown"
        BUILT_IN_EXERCISE_NAMES[trimmed]?.let { return it }
        if (CAMEL_CASE_REGEX.containsMatchIn(trimmed)) return liftoTitleCase(trimmed)
        return "Custom exercise"
    }

    /** Sık kullanılan Liftosaur yerleşik tekil-kelime egzersiz kimlikleri. */
    private val BUILT_IN_EXERCISE_NAMES: Map<String, String> = mapOf(
        "squat" to "Squat",
        "deadlift" to "Deadlift",
        "dip" to "Dip",
        "lunge" to "Lunge",
        "plank" to "Plank",
        "shrug" to "Shrug",
        "crunch" to "Crunch",
        "pullover" to "Pullover",
        "burpee" to "Burpee",
        "clean" to "Clean",
        "snatch" to "Snatch",
        "thruster" to "Thruster",
    )

    private fun liftoTitleCase(raw: String): String {
        val spaced = raw
            .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
            .replace(Regex("[_\\-]+"), " ")
            .trim()
        if (spaced.isEmpty()) return raw
        return spaced.split(Regex("\\s+")).joinToString(" ") { word ->
            word.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
        }
    }

    private val CAMEL_CASE_REGEX = Regex("[a-z][A-Z]")
}

/** İçe aktarma kimliği üretimi / dosya içi tekilleştirme anahtarı. */
object LiftosaurRecordIds {
    fun dedupeId(record: ParsedLiftosaurRecord): String {
        val explicit = record.id?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        val dateKey = Instant.ofEpochMilli(record.dateEpochMillis)
            .atZone(ZoneOffset.UTC)
            .toLocalDateTime()
            .withNano(0)
            .format(DATE_KEY_FORMAT)
        return "json|$dateKey|${record.dayName.orEmpty()}|${record.programName.orEmpty()}"
    }

    private val DATE_KEY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
}

private fun JsonObject.stringOrNull(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    val primitive = element as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    return primitive.contentOrNull
}

private fun JsonObject.booleanValue(key: String): Boolean? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return (element as? JsonPrimitive)?.booleanOrNull
}

private fun JsonObject.doubleValue(key: String): Double? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    val primitive = element as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    return primitive.doubleOrNull ?: primitive.contentOrNull?.trim()?.toDoubleOrNull()
}

private fun JsonObject.intValue(key: String): Int? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    val primitive = element as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    return primitive.intOrNull
        ?: primitive.contentOrNull?.trim()?.toIntOrNull()
        ?: primitive.contentOrNull?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()
}

package com.fatiguelab.app.domain.engine

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.max
import kotlin.math.round

enum class Sex {
    MALE,
    FEMALE,
    ;

    val key: String
        get() = if (this == MALE) "male" else "female"

    companion object {
        fun fromString(raw: String?): Sex? = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "male", "m", "erkek" -> MALE
            "female", "f", "kadın", "kadin", "kız", "kiz" -> FEMALE
            else -> null
        }
    }
}

enum class StrengthLevel {
    BEGINNER,
    NOVICE,
    INTERMEDIATE,
    ADVANCED,
    ELITE,
}

/** Yaş katsayısı uygulanmış (P100 hariç) kg eşikleri. */
data class StrengthThresholds(
    val p25: Int,
    val p50: Int,
    val p75: Int,
    val p100: Int?,
)

/** Strength Standards JSON asset'inin lisans/kaynak meta verisi. */
data class StrengthStandardsMetadata(
    val name: String,
    val source: String,
    val sourceUrl: String,
    val sourceVersion: String,
    val sourceFiles: List<String>,
    val license: String,
    val copyright: String,
    val notice: String,
    val unit: String,
    val p100AgeAdjusted: Boolean,
)

data class StrengthStandardResult(
    val exercise: String,
    val requestedExerciseName: String,
    val sex: Sex,
    val ageBand: String,
    val weightClassKg: Int,
    val ageMultiplier: Double,
    /** Kullanıcının ham e1RM'i (kg). */
    val e1rmKg: Double,
    /** Seviye hesabında kullanılan değer; Weighted Pull-Up/Dip için +vücut ağırlığı. */
    val adjustedE1rmKg: Double,
    val thresholds: StrengthThresholds,
    val level: StrengthLevel,
    val nextLevel: StrengthLevel?,
    /** Sonraki seviye eşiğine kalan kg; en üst seviyede `null`. */
    val kgToNextLevel: Double?,
    /**
     * Mevcut seviye bandının tabanından sonraki seviye eşiğine ilerleme
     * yüzdesi (0..100). Örn. Novice bandı `[p25, p50)` ise `(değer - p25) /
     * (p50 - p25) × 100`; Beginner bandı `[0, p25)`. Elite'te 100.
     */
    val progressToNextLevelPercent: Double,
    /** Referans çubuk konumu: `değer / max(p100 ?: p75×1.35, değer, 1) × 100`. */
    val barPositionPercent: Double,
)

@Serializable
private data class StrengthStandardsAsset(
    val meta: StrengthStandardsMetaDto = StrengthStandardsMetaDto(),
    @SerialName("age_multipliers")
    val ageMultipliers: Map<String, Map<String, Double>> = emptyMap(),
    @SerialName("strength_standards")
    val strengthStandards: Map<String, Map<String, Map<String, List<Int?>>>> = emptyMap(),
)

@Serializable
private data class StrengthStandardsMetaDto(
    val name: String = "",
    val source: String = "",
    @SerialName("source_url") val sourceUrl: String = "",
    @SerialName("source_version") val sourceVersion: String = "",
    @SerialName("source_files") val sourceFiles: List<String> = emptyList(),
    val license: String = "",
    val copyright: String = "",
    val notice: String = "",
    val unit: String = "kg",
    @SerialName("weight_classes") val weightClasses: Map<String, List<Int>> = emptyMap(),
    @SerialName("p100_age_adjusted") val p100AgeAdjusted: Boolean = false,
)

/**
 * Barbellistics (MIT, v0.2.18) kuvvet standartları motoru.
 *
 * `app/src/main/assets/strength_standards.json` içindeki gerçek tablolar
 * (`008_strength_standards.sql` + `012_adjust_strength_standards.sql` birleşimi)
 * üzerinden cinsiyet, yaş, vücut ağırlığı ve e1RM'e göre seviye, sonraki
 * seviyeye kalan kg ve ilerleme yüzdesi hesaplar.
 *
 * Kurallar (Barbellistics `app.js` ile aynı):
 * - Yaş bantları: 20-29, 30-39, 40-49, 50-59, 60-69, 70+ (`age < 20` → 20-29).
 * - Vücut ağırlığı sınıfları: erkek `[59,66,74,83,93,105,120,121]`,
 *   kadın `[47,52,57,63,69,76,84,85]`; kullanıcı ilk `bw ≤ sınıf` bandına
 *   girer, en ağır sınıfın üstü son sınıfa düşer.
 * - Yaş katsayısı P25/P50/P75'e uygulanır ve tam kg'a yuvarlanır; **P100
 *   yaş katsayısından etkilenmez**.
 * - `Weighted Pull-Up` ve `Weighted Dip` standartları eklenen ağırlık değil
 *   toplam (vücut ağırlığı + ek ağırlık) üzerinden kıyaslanır.
 * - Seviye: `< p25` Beginner, `< p50` Novice, `< p75` Intermediate,
 *   `>= p100` Elite, aksi hâlde Advanced.
 */
class StrengthStandardsEngine private constructor(
    private val asset: StrengthStandardsAsset,
) {
    private val standardsByLift: Map<String, Map<String, Map<Int, List<Int?>>>> =
        asset.strengthStandards.mapValues { (_, bySex) ->
            bySex.mapValues { (_, byClass) ->
                byClass.mapNotNull { (rawClass, values) ->
                    rawClass.toIntOrNull()?.let { it to values }
                }.toMap()
            }
        }

    private val canonicalLifts: List<String> = ALL_STANDARD_LIFTS.filter { standardsByLift.containsKey(it) }

    val metadata: StrengthStandardsMetadata = StrengthStandardsMetadata(
        name = asset.meta.name,
        source = asset.meta.source,
        sourceUrl = asset.meta.sourceUrl,
        sourceVersion = asset.meta.sourceVersion,
        sourceFiles = asset.meta.sourceFiles,
        license = asset.meta.license,
        copyright = asset.meta.copyright,
        notice = asset.meta.notice,
        unit = asset.meta.unit,
        p100AgeAdjusted = asset.meta.p100AgeAdjusted,
    )

    val ageMultipliers: Map<String, Map<String, Double>> = asset.ageMultipliers

    val liftCount: Int get() = canonicalLifts.size

    val rowCount: Int
        get() = standardsByLift.values.sumOf { bySex ->
            bySex.values.sumOf { byClass -> byClass.values.sumOf { row -> if (row.size >= 3) 1 else 0 } }
        }

    fun availableLifts(): List<String> = canonicalLifts

    /** Liftosaur/kullanıcı egzersiz adını normatif standart adına eşler. */
    fun resolveLiftName(exerciseName: String): String? {
        val trimmed = exerciseName.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        EXERCISE_TO_STANDARD[lower]?.let { if (standardsByLift.containsKey(it)) return it }
        val base = trimmed.substringBefore(',').trim().lowercase(Locale.ROOT)
        if (base.isNotEmpty() && base != lower) {
            EXERCISE_TO_STANDARD[base]?.let { if (standardsByLift.containsKey(it)) return it }
        }
        if (standardsByLift.containsKey(trimmed)) return trimmed
        return canonicalLifts.firstOrNull { it.equals(trimmed, ignoreCase = true) }
    }

    fun ageBandFor(age: Int?): String = when {
        age == null || age < 20 -> "20-29"
        age < 30 -> "20-29"
        age < 40 -> "30-39"
        age < 50 -> "40-49"
        age < 60 -> "50-59"
        age < 70 -> "60-69"
        else -> "70+"
    }

    fun ageMultiplierFor(sex: Sex, ageBand: String): Double =
        ageMultipliers[sex.key]?.get(ageBand) ?: 1.0

    /** Vücut ağırlığı için kilo sınıfını döndürür; geçersiz ağırlıkta `null`. */
    fun weightClassFor(sex: Sex, bodyWeightKg: Double): Int? {
        if (!bodyWeightKg.isFinite() || bodyWeightKg <= 0.0) return null
        val classes = weightClassesFor(sex)
        if (classes.isEmpty()) return null
        return classes.firstOrNull { bodyWeightKg <= it } ?: classes.last()
    }

    fun adjustedThresholds(
        exerciseName: String,
        sex: Sex,
        age: Int?,
        bodyWeightKg: Double,
    ): StrengthThresholds? {
        val lift = resolveLiftName(exerciseName) ?: return null
        val weightClass = weightClassFor(sex, bodyWeightKg) ?: return null
        val raw = standardsByLift[lift]?.get(sex.key)?.get(weightClass) ?: return null
        val p25Raw = raw.getOrNull(0) ?: return null
        val p50Raw = raw.getOrNull(1) ?: return null
        val p75Raw = raw.getOrNull(2) ?: return null
        val p100Raw = raw.getOrNull(3)
        val multiplier = ageMultiplierFor(sex, ageBandFor(age))
        return StrengthThresholds(
            p25 = roundToInt(p25Raw * multiplier),
            p50 = roundToInt(p50Raw * multiplier),
            p75 = roundToInt(p75Raw * multiplier),
            // P100 yaş katsayısından bağımsızdır (Barbellistics getAdjustedStandards).
            p100 = p100Raw?.let { round(it.toDouble()).toInt() },
        )
    }

    /**
     * Profil ve e1RM'e göre seviye/ilerleme sonucunu hesaplar.
     * Egzersiz tanınmıyorsa, vücut ağırlığı veya e1RM geçersizse `null`.
     */
    fun evaluate(
        exerciseName: String,
        sex: Sex,
        age: Int?,
        bodyWeightKg: Double,
        e1rmKg: Double,
        includeBodyweight: Boolean = true,
    ): StrengthStandardResult? {
        val lift = resolveLiftName(exerciseName) ?: return null
        val thresholds = adjustedThresholds(lift, sex, age, bodyWeightKg) ?: return null
        if (!e1rmKg.isFinite() || e1rmKg <= 0.0) return null
        val adjustedValue = if (includeBodyweight && lift in BODYWEIGHT_ADDED_LIFTS) {
            e1rmKg + bodyWeightKg
        } else {
            e1rmKg
        }
        if (!adjustedValue.isFinite()) return null
        val weightClass = weightClassFor(sex, bodyWeightKg) ?: return null
        return buildResult(
            lift = lift,
            requestedExerciseName = exerciseName,
            sex = sex,
            ageBand = ageBandFor(age),
            weightClassKg = weightClass,
            ageMultiplier = ageMultiplierFor(sex, ageBandFor(age)),
            e1rmKg = e1rmKg,
            adjustedE1rmKg = adjustedValue,
            thresholds = thresholds,
        )
    }

    /** Squat + Bench + Deadlift e1RM toplamı için birleşik standart sonucu. */
    fun evaluateBig3Total(
        sex: Sex,
        age: Int?,
        bodyWeightKg: Double,
        squatE1RmKg: Double,
        benchPressE1RmKg: Double,
        deadliftE1RmKg: Double,
    ): StrengthStandardResult? {
        val squat = adjustedThresholds("Back Squat", sex, age, bodyWeightKg) ?: return null
        val bench = adjustedThresholds("Bench Press", sex, age, bodyWeightKg) ?: return null
        val deadlift = adjustedThresholds("Deadlift", sex, age, bodyWeightKg) ?: return null
        val values = listOf(squatE1RmKg, benchPressE1RmKg, deadliftE1RmKg)
        if (values.any { !it.isFinite() || it <= 0.0 }) return null
        val total = values.sum()
        val thresholds = StrengthThresholds(
            p25 = squat.p25 + bench.p25 + deadlift.p25,
            p50 = squat.p50 + bench.p50 + deadlift.p50,
            p75 = squat.p75 + bench.p75 + deadlift.p75,
            p100 = if (squat.p100 != null && bench.p100 != null && deadlift.p100 != null) {
                squat.p100 + bench.p100 + deadlift.p100
            } else {
                null
            },
        )
        val weightClass = weightClassFor(sex, bodyWeightKg) ?: return null
        return buildResult(
            lift = BIG3_TOTAL_LABEL,
            requestedExerciseName = BIG3_TOTAL_LABEL,
            sex = sex,
            ageBand = ageBandFor(age),
            weightClassKg = weightClass,
            ageMultiplier = ageMultiplierFor(sex, ageBandFor(age)),
            e1rmKg = total,
            adjustedE1rmKg = total,
            thresholds = thresholds,
        )
    }

    fun levelFor(valueKg: Double, thresholds: StrengthThresholds): StrengthLevel = when {
        valueKg < thresholds.p25 -> StrengthLevel.BEGINNER
        valueKg < thresholds.p50 -> StrengthLevel.NOVICE
        valueKg < thresholds.p75 -> StrengthLevel.INTERMEDIATE
        thresholds.p100 != null && valueKg >= thresholds.p100 -> StrengthLevel.ELITE
        else -> StrengthLevel.ADVANCED
    }

    private fun buildResult(
        lift: String,
        requestedExerciseName: String,
        sex: Sex,
        ageBand: String,
        weightClassKg: Int,
        ageMultiplier: Double,
        e1rmKg: Double,
        adjustedE1rmKg: Double,
        thresholds: StrengthThresholds,
    ): StrengthStandardResult {
        val level = levelFor(adjustedE1rmKg, thresholds)
        val nextThresholds = buildList {
            add(StrengthLevel.NOVICE to thresholds.p25)
            add(StrengthLevel.INTERMEDIATE to thresholds.p50)
            add(StrengthLevel.ADVANCED to thresholds.p75)
            thresholds.p100?.let { add(StrengthLevel.ELITE to it) }
        }
        val next = nextThresholds.firstOrNull { adjustedE1rmKg < it.second }
        val floor = when (level) {
            StrengthLevel.BEGINNER -> 0.0
            StrengthLevel.NOVICE -> thresholds.p25.toDouble()
            StrengthLevel.INTERMEDIATE -> thresholds.p50.toDouble()
            StrengthLevel.ADVANCED -> thresholds.p75.toDouble()
            StrengthLevel.ELITE -> (thresholds.p100 ?: thresholds.p75).toDouble()
        }
        val progress = if (next == null) {
            100.0
        } else {
            val ceiling = next.second.toDouble()
            val span = ceiling - floor
            if (span <= 0.0) 100.0 else ((adjustedE1rmKg - floor) / span * 100.0).coerceIn(0.0, 100.0)
        }
        val barMax = max(
            thresholds.p100?.toDouble() ?: (thresholds.p75 * 1.35),
            max(adjustedE1rmKg, 1.0),
        )
        val barPosition = if (barMax > 0.0) {
            (adjustedE1rmKg / barMax * 100.0).coerceIn(0.0, 100.0)
        } else {
            0.0
        }
        return StrengthStandardResult(
            exercise = lift,
            requestedExerciseName = requestedExerciseName,
            sex = sex,
            ageBand = ageBand,
            weightClassKg = weightClassKg,
            ageMultiplier = ageMultiplier,
            e1rmKg = e1rmKg,
            adjustedE1rmKg = adjustedE1rmKg,
            thresholds = thresholds,
            level = level,
            nextLevel = next?.first,
            kgToNextLevel = next?.let { it.second - adjustedE1rmKg },
            progressToNextLevelPercent = progress,
            barPositionPercent = barPosition,
        )
    }

    private fun weightClassesFor(sex: Sex): List<Int> {
        val fromMeta = asset.meta.weightClasses[sex.key]
        if (!fromMeta.isNullOrEmpty()) return fromMeta
        return DEFAULT_WEIGHT_CLASSES[sex.key].orEmpty()
    }

    companion object {
        const val ASSET_NAME: String = "strength_standards.json"
        const val BIG3_TOTAL_LABEL: String = "Big 3 Total"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = false
        }

        private fun roundToInt(value: Double): Int = round(value).toInt()

        private val DEFAULT_WEIGHT_CLASSES = mapOf(
            "male" to listOf(59, 66, 74, 83, 93, 105, 120, 121),
            "female" to listOf(47, 52, 57, 63, 69, 76, 84, 85),
        )

        private val BODYWEIGHT_ADDED_LIFTS = setOf("Weighted Pull-Up", "Weighted Dip")

        private val ALL_STANDARD_LIFTS = listOf(
            "Back Squat",
            "Bench Press",
            "Deadlift",
            "Front Squat",
            "Leg Press",
            "Hip Thrust",
            "Sumo Deadlift",
            "Romanian Deadlift",
            "Incline Bench Press",
            "Close-Grip Bench Press",
            "Dumbbell Bench Press",
            "Barbell Row",
            "Pendlay Row",
            "Lat Pulldown",
            "Weighted Pull-Up",
            "Overhead Press",
            "Dumbbell Shoulder Press",
            "Barbell Curl",
            "Weighted Dip",
        )

        private val EXERCISE_TO_STANDARD_RAW: Map<String, String> = mapOf(
            "Squat" to "Back Squat",
            "Back Squat" to "Back Squat",
            "Barbell Squat" to "Back Squat",
            "Low Bar Squat" to "Back Squat",
            "High Bar Squat" to "Back Squat",
            "Barbell Back Squat" to "Back Squat",
            "Bench Press" to "Bench Press",
            "Flat Bench Press" to "Bench Press",
            "Barbell Bench Press" to "Bench Press",
            "Flat Barbell Bench Press" to "Bench Press",
            "Deadlift" to "Deadlift",
            "Conventional Deadlift" to "Deadlift",
            "Barbell Deadlift" to "Deadlift",
            "Overhead Press" to "Overhead Press",
            "OHP" to "Overhead Press",
            "Military Press" to "Overhead Press",
            "Standing Press" to "Overhead Press",
            "Barbell Overhead Press" to "Overhead Press",
            "Shoulder Press" to "Overhead Press",
            "Standing Barbell Overhead Press" to "Overhead Press",
            "Front Squat" to "Front Squat",
            "Barbell Front Squat" to "Front Squat",
            "Sumo Deadlift" to "Sumo Deadlift",
            "Barbell Sumo Deadlift" to "Sumo Deadlift",
            "Romanian Deadlift" to "Romanian Deadlift",
            "RDL" to "Romanian Deadlift",
            "Barbell Romanian Deadlift" to "Romanian Deadlift",
            "Barbell Row" to "Barbell Row",
            "Bent Over Row" to "Barbell Row",
            "Bent Over Barbell Row" to "Barbell Row",
            "Barbell Bent Over Row" to "Barbell Row",
            "Incline Bench Press" to "Incline Bench Press",
            "Incline Barbell Bench Press" to "Incline Bench Press",
            "Hip Thrust" to "Hip Thrust",
            "Barbell Hip Thrust" to "Hip Thrust",
            "Barbell Curl" to "Barbell Curl",
            "Curl" to "Barbell Curl",
            "EZ Bar Curl" to "Barbell Curl",
            "Close Grip Bench Press" to "Close-Grip Bench Press",
            "Close-Grip Bench Press" to "Close-Grip Bench Press",
            "Close Grip Barbell Bench Press" to "Close-Grip Bench Press",
            "Pendlay Row" to "Pendlay Row",
            "Barbell Pendlay Row" to "Pendlay Row",
            "Leg Press" to "Leg Press",
            "Machine Leg Press" to "Leg Press",
            "Lat Pulldown" to "Lat Pulldown",
            "Cable Lat Pulldown" to "Lat Pulldown",
            "Machine Lat Pulldown" to "Lat Pulldown",
            "Dumbbell Bench Press" to "Dumbbell Bench Press",
            "DB Bench Press" to "Dumbbell Bench Press",
            "Dumbbell Flat Bench Press" to "Dumbbell Bench Press",
            "Dumbbell Shoulder Press" to "Dumbbell Shoulder Press",
            "DB Shoulder Press" to "Dumbbell Shoulder Press",
            "Dumbbell Overhead Press" to "Dumbbell Shoulder Press",
            "Seated Dumbbell Shoulder Press" to "Dumbbell Shoulder Press",
            "Pull Up" to "Weighted Pull-Up",
            "Weighted Pull Up" to "Weighted Pull-Up",
            "Weighted Pull-Up" to "Weighted Pull-Up",
            "Pull Ups" to "Weighted Pull-Up",
            "Chin Up" to "Weighted Pull-Up",
            "Chin Ups" to "Weighted Pull-Up",
            "Weighted Chin Up" to "Weighted Pull-Up",
            "Dip" to "Weighted Dip",
            "Weighted Dip" to "Weighted Dip",
            "Weighted Dips" to "Weighted Dip",
            "Dips" to "Weighted Dip",
            "Tricep Dip" to "Weighted Dip",
            "Tricep Dips" to "Weighted Dip",
        )

        private val EXERCISE_TO_STANDARD: Map<String, String> =
            EXERCISE_TO_STANDARD_RAW.entries.associate { (alias, canonical) ->
                alias.trim().lowercase(Locale.ROOT) to canonical
            }

        fun fromJson(jsonText: String): StrengthStandardsEngine {
            val asset = json.decodeFromString(StrengthStandardsAsset.serializer(), jsonText)
            return StrengthStandardsEngine(asset)
        }

        /**
         * Bozuk veya boş JSON'da istisna fırlatmadan boş tablo döndürür;
         * [evaluate] bu durumda `null` verir.
         */
        fun fromJsonOrEmpty(jsonText: String): StrengthStandardsEngine =
            runCatching { fromJson(jsonText) }.getOrElse {
                StrengthStandardsEngine(StrengthStandardsAsset())
            }

        fun fromAsset(context: Context): StrengthStandardsEngine {
            val text = runCatching {
                context.applicationContext.assets
                    .open(ASSET_NAME)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            }.getOrNull() ?: return fromJsonOrEmpty("")
            return fromJsonOrEmpty(text)
        }
    }
}

package com.fatiguelab.app.data.repository

import com.fatiguelab.app.data.local.ExerciseMappingOverrideEntity
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.model.ExerciseMappingResult
import com.fatiguelab.app.domain.model.MappingSource
import java.util.Locale
import kotlin.math.abs

/**
 * Liftosaur egzersiz adlarını openGym katalog kimliklerine eşler.
 *
 * Öncelik sırası:
 * 1. Kullanıcının manuel [ExerciseMappingOverrideEntity] eşleşmesi
 * 2. `exercise_map.json` statik haritası (büyük/küçük harf duyarsız + normalize)
 * 3. `opengym_exercises.json` içinde doğrudan `nameEn` / `nameTr` eşleşmesi
 * 4. Liftosaur API `muscle overrides` (`muscleMultipliers`) verisinden otomatik fallback
 * 5. Eşleşmeyenler için güvenli `Unmapped` sonucu
 *
 * [overrideLookup] varsayılan olarak boş döner; üretimde Room
 * `ExerciseMappingOverrideDao::getByNormalizedName` bağlanır.
 */
class ExerciseMapper(
    catalog: List<Exercise>,
    staticMappings: Map<String, String> = emptyMap(),
    private val overrideLookup: suspend (normalizedLiftosaurName: String) -> ExerciseMappingOverrideEntity? = { null },
) {
    private val byId: Map<String, Exercise> = catalog.associateBy { it.id }

    /** Kanonik (varyant olmayan) kayıtlar önce, sonra id sırası. */
    private val orderedCatalog: List<Exercise> = catalog.sortedWith(
        compareBy<Exercise> { if (it.variantOf == null) 0 else 1 }.thenBy { it.id },
    )

    private val staticIndex: Map<String, String> = LinkedHashMap<String, String>().apply {
        staticMappings.entries
            .sortedBy { normalizeExerciseName(it.key) }
            .forEach { (name, openGymId) ->
                val key = normalizeExerciseName(name)
                if (key.isNotEmpty() && openGymId.isNotBlank()) putIfAbsent(key, openGymId.trim())
            }
    }

    private val byNameEn: Map<String, Exercise> = LinkedHashMap<String, Exercise>().apply {
        for (exercise in orderedCatalog) {
            val key = normalizeExerciseName(exercise.nameEn)
            if (key.isNotEmpty()) putIfAbsent(key, exercise)
        }
    }

    private val byNameTr: Map<String, Exercise> = LinkedHashMap<String, Exercise>().apply {
        for (exercise in orderedCatalog) {
            val key = normalizeExerciseName(exercise.nameTr)
            if (key.isNotEmpty()) putIfAbsent(key, exercise)
        }
    }

    val catalogSize: Int get() = orderedCatalog.size

    fun exerciseById(openGymId: String): Exercise? = byId[openGymId.trim()]

    /**
     * Manuel override'ı [overrideLookup] üzerinden sorgulayarak eşleştirir.
     * [muscleOverrides] Liftosaur `muscleMultipliers` haritasıdır (kas → çarpan).
     */
    suspend fun map(
        liftosaurName: String,
        muscleOverrides: Map<String, Double>? = null,
    ): ExerciseMappingResult {
        val trimmed = liftosaurName.trim()
        val normalized = normalizeExerciseName(trimmed)
        val override = if (normalized.isEmpty()) null else overrideLookup(normalized)
        return mapWithOverride(trimmed, override, muscleOverrides)
    }

    /** Saf (suspend olmayan) eşleştirme; verilen override'ı doğrudan kullanır. */
    fun mapWithOverride(
        liftosaurName: String,
        override: ExerciseMappingOverrideEntity?,
        muscleOverrides: Map<String, Double>? = null,
    ): ExerciseMappingResult {
        val trimmed = liftosaurName.trim()
        if (trimmed.isEmpty()) {
            return ExerciseMappingResult.Unmapped(
                liftosaurName = liftosaurName,
                reason = "Egzersiz adı boş olduğu için eşleştirilemedi.",
            )
        }
        val normalized = normalizeExerciseName(trimmed)
        val baseName = normalizeExerciseName(trimmed.substringBefore(','))

        // 1) Manuel override
        override?.let { entity ->
            byId[entity.openGymId.trim()]?.let { exercise ->
                return ExerciseMappingResult.Mapped(
                    liftosaurName = trimmed,
                    openGymId = exercise.id,
                    exercise = exercise,
                    source = MappingSource.MANUAL_OVERRIDE,
                )
            }
        }

        // 2) Statik harita (exercise_map.json)
        val staticId = staticIndex[normalized] ?: staticIndex[baseName]
        if (staticId != null) {
            byId[staticId]?.let { exercise ->
                return ExerciseMappingResult.Mapped(
                    liftosaurName = trimmed,
                    openGymId = exercise.id,
                    exercise = exercise,
                    source = MappingSource.STATIC_MAP,
                )
            }
        }

        // 3) Katalogda doğrudan ad eşleşmesi (nameEn / nameTr)
        directNameMatch(normalized)?.let { exercise ->
            return ExerciseMappingResult.Mapped(
                liftosaurName = trimmed,
                openGymId = exercise.id,
                exercise = exercise,
                source = MappingSource.DIRECT_NAME,
            )
        }
        if (baseName.isNotEmpty() && baseName != normalized) {
            directNameMatch(baseName)?.let { exercise ->
                return ExerciseMappingResult.Mapped(
                    liftosaurName = trimmed,
                    openGymId = exercise.id,
                    exercise = exercise,
                    source = MappingSource.DIRECT_NAME,
                )
            }
        }

        // 4) Liftosaur muscle overrides fallback
        if (!muscleOverrides.isNullOrEmpty()) {
            val muscleMatch = matchByMuscleOverrides(trimmed, muscleOverrides)
            if (muscleMatch is ExerciseMappingResult.Mapped) return muscleMatch
        }

        // 5) Güvenli Unmapped
        return ExerciseMappingResult.Unmapped(
            liftosaurName = trimmed,
            reason = "Bu egzersiz için güvenli bir openGym eşleşmesi bulunamadı.",
        )
    }

    private fun directNameMatch(normalized: String): Exercise? {
        if (normalized.isEmpty()) return null
        return byNameEn[normalized] ?: byNameTr[normalized]
    }

    private fun matchByMuscleOverrides(
        liftosaurName: String,
        muscleOverrides: Map<String, Double>,
    ): ExerciseMappingResult {
        val weightedTargets = LinkedHashMap<String, Double>()
        for ((rawMuscle, rawWeight) in muscleOverrides) {
            if (rawMuscle.isBlank() || rawWeight.isNaN() || rawWeight.isInfinite() || rawWeight <= 0.0) {
                continue
            }
            for (muscle in expandLiftosaurMuscle(rawMuscle)) {
                val previous = weightedTargets[muscle]
                if (previous == null || rawWeight > previous) weightedTargets[muscle] = rawWeight
            }
        }
        if (weightedTargets.isEmpty()) {
            return ExerciseMappingResult.Unmapped(
                liftosaurName = liftosaurName,
                reason = "Kullanılabilir kas eşleşmesi verisi yok.",
            )
        }

        var bestExercise: Exercise? = null
        var bestScore = 0.0
        var bestCanonical = false

        for (exercise in orderedCatalog) {
            val primary = exercise.primaryMuscles.map(::normalizeCatalogMuscle).toSet()
            val secondary = exercise.secondaryMuscles.map(::normalizeCatalogMuscle).toSet()
            var score = 0.0
            for ((muscle, weight) in weightedTargets) {
                when {
                    muscle in primary -> score += weight * 2.0
                    muscle in secondary -> score += weight * 0.5
                }
            }
            if (score <= 0.0) continue
            if (exercise.category.equals("strength", ignoreCase = true)) {
                score += 0.1
            }

            val isCanonical = exercise.variantOf == null
            val better = when {
                bestExercise == null -> true
                score > bestScore + EPSILON -> true
                abs(score - bestScore) <= EPSILON && isCanonical && !bestCanonical -> true
                abs(score - bestScore) <= EPSILON && isCanonical == bestCanonical &&
                    exercise.id < bestExercise.id -> true

                else -> false
            }
            if (better) {
                bestExercise = exercise
                bestScore = score
                bestCanonical = isCanonical
            }
        }

        val match = bestExercise
        return if (match != null) {
            ExerciseMappingResult.Mapped(
                liftosaurName = liftosaurName,
                openGymId = match.id,
                exercise = match,
                source = MappingSource.LIFTOSAUR_MUSCLE_OVERRIDE,
            )
        } else {
            ExerciseMappingResult.Unmapped(
                liftosaurName = liftosaurName,
                reason = "Kas eşleşmeleri katalogdaki hiçbir egzersizle örtüşmedi.",
            )
        }
    }

    companion object {
        private const val EPSILON = 1e-9
        private val INTO_WORDS_REGEX = Regex("([a-z0-9])([A-Z])")
        private val NON_ALPHANUMERIC_REGEX = Regex("[^\\p{L}\\p{N}]+")
        private val MULTI_SPACE_REGEX = Regex("\\s+")

        /**
         * Egzersiz adını karşılaştırma için normalize eder:
         * küçük harf, noktalama/işaretler boşluğa, çoklu boşluk tek boşluğa.
         * Örn. `"  Pull-Up "` → `"pull up"`.
         */
        fun normalizeExerciseName(raw: String): String {
            if (raw.isBlank()) return ""
            return raw.trim()
                .lowercase(Locale.ROOT)
                .replace(NON_ALPHANUMERIC_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        }

        private fun basicMuscleKey(raw: String): String = raw.trim()
            .replace(INTO_WORDS_REGEX, "$1 $2")
            .lowercase(Locale.ROOT)
            .replace(NON_ALPHANUMERIC_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        /** Katalogdaki kas adını standart sözlüğe indirger. */
        fun normalizeCatalogMuscle(raw: String): String = when (val key = basicMuscleKey(raw)) {
            "abs", "abdominals", "core", "lower abs" -> "abdominals"
            "pectorals", "pecs", "upper chest" -> "chest"
            "quadriceps" -> "quads"
            "trapezius" -> "traps"
            "latissimus dorsi" -> "lats"
            "inner thighs", "groin" -> "adductors"
            "soleus" -> "calves"
            "wrist flexors", "wrist extensors" -> "wrists"
            "grip muscles" -> "forearms"
            "sternocleidomastoid" -> "neck"
            "ankle stabilizers" -> "ankles"
            "back" -> "upper back"
            else -> key
        }

        /** Liftosaur kas adını openGym katalog kaslarına genişletir. */
        private fun expandLiftosaurMuscle(raw: String): List<String> {
            val key = basicMuscleKey(raw)
            LIFTOSAUR_MUSCLE_TO_CATALOG[key]?.let { return it }
            return when (key) {
                "shoulders", "shoulder", "delts", "delt" ->
                    listOf("front delts", "side delts", "rear delts")

                "back" -> listOf("lats", "upper back", "lower back", "traps")
                "legs", "leg" -> listOf("quads", "hamstrings", "glutes", "calves", "adductors", "abductors")
                "arms", "arm" -> listOf("biceps", "triceps", "forearms")
                "core" -> listOf("abdominals", "obliques")
                "rear delt" -> listOf("rear delts")
                "front delt" -> listOf("front delts")
                "side delt", "lateral delt", "lateral delts" -> listOf("side delts")
                else -> listOf(normalizeCatalogMuscle(key)).filter { it.isNotEmpty() }
            }
        }

        /**
         * Liftosaur `availableMuscles` anatomik adları → openGym katalog kasları.
         * Özel egzersiz `muscleMultipliers` bu adlarla gelir.
         */
        private val LIFTOSAUR_MUSCLE_TO_CATALOG: Map<String, List<String>> = mapOf(
            "adductor brevis" to listOf("adductors"),
            "adductor longus" to listOf("adductors"),
            "adductor magnus" to listOf("adductors"),
            "biceps brachii" to listOf("biceps"),
            "brachialis" to listOf("brachialis", "biceps"),
            "brachioradialis" to listOf("forearms"),
            "deltoid anterior" to listOf("front delts"),
            "deltoid lateral" to listOf("side delts"),
            "deltoid posterior" to listOf("rear delts"),
            "erector spinae" to listOf("lower back", "spine"),
            "gastrocnemius" to listOf("calves"),
            "gluteus maximus" to listOf("glutes"),
            "gluteus medius" to listOf("glutes", "abductors"),
            "hamstrings" to listOf("hamstrings"),
            "iliopsoas" to listOf("hip flexors"),
            "infraspinatus" to listOf("rotator cuff"),
            "latissimus dorsi" to listOf("lats"),
            "levator scapulae" to listOf("levator scapulae", "neck"),
            "obliques" to listOf("obliques"),
            "pectineous" to listOf("adductors", "hip flexors"),
            "pectoralis major clavicular head" to listOf("chest"),
            "pectoralis major sternal head" to listOf("chest"),
            "quadriceps" to listOf("quads"),
            "rectus abdominis" to listOf("abdominals"),
            "sartorius" to listOf("hip flexors", "quads"),
            "serratus anterior" to listOf("serratus anterior"),
            "soleus" to listOf("calves"),
            "splenius" to listOf("neck"),
            "sternocleidomastoid" to listOf("neck"),
            "tensor fasciae latae" to listOf("abductors"),
            "teres major" to listOf("lats"),
            "teres minor" to listOf("rotator cuff"),
            "tibialis anterior" to listOf("shins"),
            "trapezius lower fibers" to listOf("traps"),
            "trapezius middle fibers" to listOf("traps", "upper back"),
            "trapezius upper fibers" to listOf("traps"),
            "triceps brachii" to listOf("triceps"),
            "wrist extensors" to listOf("wrists", "forearms"),
            "wrist flexors" to listOf("wrists", "forearms"),
        )
    }
}

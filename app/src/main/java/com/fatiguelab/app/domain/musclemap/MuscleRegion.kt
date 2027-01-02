package com.fatiguelab.app.domain.musclemap

import com.fatiguelab.app.domain.engine.MuscleGroups
import java.util.Locale

/**
 * Kas haritasındaki anatomik kas bölgesi.
 *
 * [svgId] upstream Jsplice/MuscleMap vektör verisindeki kas kimliğidir
 * (`FOREARMS` yazımı upstream veriyle birebir korunur). Her bölge FatigueLab'in
 * mevcut yedi ana kas grubundan ([MuscleGroup]) birine eşlenir; yorgunluk ve
 * hacim motorları grup bazında çalıştığı için detay paneli bu grubun
 * istatistiklerini kullanır.
 *
 * [catalogMuscles] openGym katalogundaki kas adlarını bu anatomik bölgeye
 * bağlar (Türkçe/İngilizce egzersiz listesi için).
 */
enum class MuscleRegion(
    val svgId: String,
    val muscleGroup: String,
    val displayNameTr: String,
    val displayNameEn: String,
    val catalogMuscles: Set<String>,
) {
    CHEST(
        svgId = "CHEST",
        muscleGroup = MuscleGroups.CHEST,
        displayNameTr = "Göğüs",
        displayNameEn = "Chest",
        catalogMuscles = setOf("chest", "pecs", "pectorals", "upper chest"),
    ),
    TRAPEZIUS(
        svgId = "TRAPEZIUS",
        muscleGroup = MuscleGroups.BACK,
        displayNameTr = "Trapez",
        displayNameEn = "Trapezius",
        catalogMuscles = setOf("traps", "trapezius", "levator scapulae", "upper back", "neck"),
    ),
    SHOULDERS_FRONT(
        svgId = "SHOULDERS_FRONT",
        muscleGroup = MuscleGroups.SHOULDERS,
        displayNameTr = "Ön Omuz",
        displayNameEn = "Front Delts",
        catalogMuscles = setOf("front delts", "front shoulder", "shoulders"),
    ),
    SHOULDERS_SIDE(
        svgId = "SHOULDERS_SIDE",
        muscleGroup = MuscleGroups.SHOULDERS,
        displayNameTr = "Yan Omuz",
        displayNameEn = "Side Delts",
        catalogMuscles = setOf("side delts", "side shoulder", "shoulders"),
    ),
    SHOULDERS_REAR(
        svgId = "SHOULDERS_REAR",
        muscleGroup = MuscleGroups.SHOULDERS,
        displayNameTr = "Arka Omuz",
        displayNameEn = "Rear Delts",
        catalogMuscles = setOf("rear delts", "rear shoulder", "shoulders"),
    ),
    BICEPS(
        svgId = "BICEPS",
        muscleGroup = MuscleGroups.ARMS,
        displayNameTr = "Biceps",
        displayNameEn = "Biceps",
        catalogMuscles = setOf("biceps", "brachialis"),
    ),
    TRICEPS(
        svgId = "TRICEPS",
        muscleGroup = MuscleGroups.ARMS,
        displayNameTr = "Triceps",
        displayNameEn = "Triceps",
        catalogMuscles = setOf("triceps"),
    ),
    FOREARS(
        svgId = "FOREARMS",
        muscleGroup = MuscleGroups.ARMS,
        displayNameTr = "Ön Kol",
        displayNameEn = "Forearms",
        catalogMuscles = setOf("forearms", "wrists", "hands", "grip muscles"),
    ),
    OBLIQUES(
        svgId = "OBLIQUES",
        muscleGroup = MuscleGroups.CORE,
        displayNameTr = "Yan Karın",
        displayNameEn = "Obliques",
        catalogMuscles = setOf("obliques", "serratus anterior"),
    ),
    CORE(
        svgId = "CORE",
        muscleGroup = MuscleGroups.CORE,
        displayNameTr = "Karın",
        displayNameEn = "Core",
        catalogMuscles = setOf("abdominals", "abs", "core", "hip flexors", "lower abs"),
    ),
    ADDUCTORS(
        svgId = "ADDUCTORS",
        muscleGroup = MuscleGroups.LEGS,
        displayNameTr = "İç Bacak",
        displayNameEn = "Adductors",
        catalogMuscles = setOf("adductors", "inner thighs", "groin"),
    ),
    QUADS(
        svgId = "QUADS",
        muscleGroup = MuscleGroups.LEGS,
        displayNameTr = "Ön Bacak",
        displayNameEn = "Quads",
        catalogMuscles = setOf("quads", "quadriceps"),
    ),
    ABDUCTORS(
        svgId = "ABDUCTORS",
        muscleGroup = MuscleGroups.LEGS,
        displayNameTr = "Dış Kalça",
        displayNameEn = "Abductors",
        catalogMuscles = setOf("abductors"),
    ),
    CALVES(
        svgId = "CALVES",
        muscleGroup = MuscleGroups.LEGS,
        displayNameTr = "Baldır",
        displayNameEn = "Calves",
        catalogMuscles = setOf("calves", "shins", "tibialis anterior", "ankle stabilizers", "ankles", "feet"),
    ),
    RHOMBOIDS(
        svgId = "RHOMBOIDS",
        muscleGroup = MuscleGroups.BACK,
        displayNameTr = "Romboidler",
        displayNameEn = "Rhomboids",
        catalogMuscles = setOf("rhomboids", "upper back", "middle back"),
    ),
    LATS(
        svgId = "LATS",
        muscleGroup = MuscleGroups.BACK,
        displayNameTr = "Kanat",
        displayNameEn = "Lats",
        catalogMuscles = setOf("lats", "latissimus dorsi", "teres major"),
    ),
    BACK_LOWER(
        svgId = "BACK_LOWER",
        muscleGroup = MuscleGroups.BACK,
        displayNameTr = "Alt Sırt",
        displayNameEn = "Lower Back",
        catalogMuscles = setOf("spine", "lower back", "erector spinae"),
    ),
    GLUTES(
        svgId = "GLUTES",
        muscleGroup = MuscleGroups.LEGS,
        displayNameTr = "Kalça",
        displayNameEn = "Glutes",
        catalogMuscles = setOf("glutes", "gluteus maximus", "hip extensors"),
    ),
    HAMSTRINGS(
        svgId = "HAMSTRINGS",
        muscleGroup = MuscleGroups.LEGS,
        displayNameTr = "Arka Bacak",
        displayNameEn = "Hamstrings",
        catalogMuscles = setOf("hamstrings"),
    ),
    ;

    /** Türkçe adın küçük harfli biçimi (Türkçe İ/ı kurallarıyla). */
    val normalizedNameTr: String get() = displayNameTr.lowercase(TURKISH_LOCALE)
    val normalizedNameEn: String get() = displayNameEn.lowercase(Locale.ROOT)

    companion object {
        private val TURKISH_LOCALE = Locale.forLanguageTag("tr-TR")

        private val bySvgId: Map<String, MuscleRegion> = MuscleRegion.entries.associateBy { it.svgId.uppercase(Locale.ROOT) }
        private val byCatalogMuscle: Map<String, List<MuscleRegion>> = buildMap {
            for (region in MuscleRegion.entries) {
                for (muscle in region.catalogMuscles) {
                    val key = normalizeCatalogMuscle(muscle)
                    put(key, (get(key).orEmpty() + region).distinct())
                }
            }
        }

        fun fromSvgId(svgId: String): MuscleRegion? =
            bySvgId[svgId.trim().uppercase(Locale.ROOT)]

        /** openGym kas adını bir veya daha fazla anatomik bölgeye çevirir. */
        fun forCatalogMuscle(rawMuscle: String): Set<MuscleRegion> {
            val key = normalizeCatalogMuscle(rawMuscle)
            if (key.isEmpty()) return emptySet()
            return byCatalogMuscle[key].orEmpty().toSet()
        }

        /** Verilen openGym kas listesindeki tüm bölgeler (sıra korunur). */
        fun forCatalogMuscles(rawMuscles: List<String>): List<MuscleRegion> {
            val result = LinkedHashSet<MuscleRegion>()
            rawMuscles.forEach { result.addAll(forCatalogMuscle(it)) }
            return result.toList()
        }

        /** Bir MuscleGroup'a bağlı tüm anatomik bölgeler; `Other` için boş. */
        fun forMuscleGroup(muscleGroup: String): List<MuscleRegion> =
            MuscleRegion.entries.filter { it.muscleGroup.equals(muscleGroup, ignoreCase = true) }

        fun normalizeCatalogMuscle(raw: String): String =
            raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

        /** Tüm SVG kas kimlikleri; kapsama testleri için. */
        val allSvgIds: Set<String> get() = bySvgId.keys
    }
}

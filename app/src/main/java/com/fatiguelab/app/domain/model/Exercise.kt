package com.fatiguelab.app.domain.model

/**
 * openGym kataloğundan gelen egzersiz modeli.
 *
 * `nameTr` her zaman doldurulur (çeviri yoksa `nameEn`'e düşer); UI'da Türkçe ad
 * ana başlık, [secondaryName] ise altında küçük İngilizce ad olarak gösterilir.
 */
data class Exercise(
    val id: String,
    val nameEn: String,
    val nameTr: String,
    val bodyPart: String,
    val equipment: String,
    val category: String,
    val primaryMuscles: List<String>,
    val secondaryMuscles: List<String>,
    val instructionsTr: List<String>,
    /** openGym'deki female/male çizim varyantıysa temel egzersizin kimliği. */
    val variantOf: String? = null,
) {
    val displayName: String get() = nameTr.ifBlank { nameEn }

    val secondaryName: String get() = nameEn
}

/** Katalog meta verisi (lisans/kaynak/istatistikler). */
data class CatalogMeta(
    val source: String = "",
    val sourceUrl: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val copyright: String = "",
    val notice: String = "",
    val generatedBy: String = "",
    val upstreamCommit: String? = null,
    val exerciseCount: Int = 0,
    val translatedNameCount: Int = 0,
    val translatedInstructionCount: Int = 0,
)

data class OpenGymCatalog(
    val meta: CatalogMeta? = null,
    val exercises: List<Exercise> = emptyList(),
)

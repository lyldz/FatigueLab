package com.fatiguelab.app.data.local

import com.fatiguelab.app.domain.model.CatalogMeta
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.model.OpenGymCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

@Serializable
data class OpenGymCatalogMetaDto(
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

@Serializable
data class OpenGymExerciseDto(
    val id: String,
    val nameEn: String = "",
    val nameTr: String = "",
    val bodyPart: String = "",
    val equipment: String = "",
    val category: String = "",
    val primaryMuscles: List<String> = emptyList(),
    val secondaryMuscles: List<String> = emptyList(),
    val instructionsTr: List<String> = emptyList(),
    val variantOf: String? = null,
)

@Serializable
data class OpenGymCatalogDto(
    val meta: OpenGymCatalogMetaDto? = null,
    val exercises: List<OpenGymExerciseDto> = emptyList(),
)

fun OpenGymExerciseDto.toEntity(): ExerciseEntity = ExerciseEntity(
    id = id,
    nameEn = nameEn,
    nameTr = nameTr.ifBlank { nameEn },
    bodyPart = bodyPart,
    equipment = equipment,
    category = category,
    primaryMuscles = primaryMuscles,
    secondaryMuscles = secondaryMuscles,
    instructionsTr = instructionsTr,
    variantOf = variantOf,
)

fun OpenGymExerciseDto.toDomain(): Exercise = Exercise(
    id = id,
    nameEn = nameEn,
    nameTr = nameTr.ifBlank { nameEn },
    bodyPart = bodyPart,
    equipment = equipment,
    category = category,
    primaryMuscles = primaryMuscles,
    secondaryMuscles = secondaryMuscles,
    instructionsTr = instructionsTr,
    variantOf = variantOf,
)

fun ExerciseEntity.toDomain(): Exercise = Exercise(
    id = id,
    nameEn = nameEn,
    nameTr = nameTr.ifBlank { nameEn },
    bodyPart = bodyPart,
    equipment = equipment,
    category = category,
    primaryMuscles = primaryMuscles,
    secondaryMuscles = secondaryMuscles,
    instructionsTr = instructionsTr,
    variantOf = variantOf,
)

fun Exercise.toEntity(): ExerciseEntity = ExerciseEntity(
    id = id,
    nameEn = nameEn,
    nameTr = nameTr.ifBlank { nameEn },
    bodyPart = bodyPart,
    equipment = equipment,
    category = category,
    primaryMuscles = primaryMuscles,
    secondaryMuscles = secondaryMuscles,
    instructionsTr = instructionsTr,
    variantOf = variantOf,
)

fun OpenGymCatalogMetaDto.toDomain(): CatalogMeta = CatalogMeta(
    source = source,
    sourceUrl = sourceUrl,
    license = license,
    licenseUrl = licenseUrl,
    copyright = copyright,
    notice = notice,
    generatedBy = generatedBy,
    upstreamCommit = upstreamCommit,
    exerciseCount = exerciseCount,
    translatedNameCount = translatedNameCount,
    translatedInstructionCount = translatedInstructionCount,
)

/** `assets/opengym_exercises.json` dosyasını okuyan saf JVM uyumlu ayrıştırıcı. */
object OpenGymCatalogParser {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun parseCatalog(jsonText: String): OpenGymCatalog {
        val element = json.parseToJsonElement(jsonText)
        return when (element) {
            is JsonArray -> {
                val exercises = json.decodeFromJsonElement(
                    ListSerializer(OpenGymExerciseDto.serializer()),
                    element,
                )
                OpenGymCatalog(meta = null, exercises = exercises.map { it.toDomain() })
            }

            is JsonObject -> {
                val dto = json.decodeFromJsonElement(OpenGymCatalogDto.serializer(), element)
                OpenGymCatalog(
                    meta = dto.meta?.toDomain(),
                    exercises = dto.exercises.map { it.toDomain() },
                )
            }

            else -> throw SerializationException("Beklenmeyen openGym katalog biçimi.")
        }
    }

    fun parseExercises(jsonText: String): List<ExerciseEntity> {
        val element = json.parseToJsonElement(jsonText)
        return when (element) {
            is JsonArray -> json.decodeFromJsonElement(
                ListSerializer(OpenGymExerciseDto.serializer()),
                element,
            ).map { it.toEntity() }

            is JsonObject -> json.decodeFromJsonElement(OpenGymCatalogDto.serializer(), element)
                .exercises
                .map { it.toEntity() }

            else -> throw SerializationException("Beklenmeyen openGym katalog biçimi.")
        }
    }

    fun parseDomainExercises(jsonText: String): List<Exercise> = parseCatalog(jsonText).exercises
}

package com.fatiguelab.app.data.remote

import com.fatiguelab.app.domain.model.LiftosaurExerciseData
import com.fatiguelab.app.domain.model.LiftosaurHistoryPage
import com.fatiguelab.app.domain.model.LiftosaurHistoryRecord
import com.fatiguelab.app.domain.model.LiftosaurNextWorkout
import com.fatiguelab.app.domain.model.LiftosaurProgram
import com.fatiguelab.app.domain.model.LiftosaurProgramSummary
import com.fatiguelab.app.domain.model.WeightMath
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * ID / cursor gibi alanlar API sürümüne göre sayı ya da metin gelebilir;
 * bu serializer ikisini de güvenli biçimde String'e çevirir.
 */
object FlexibleStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.fatiguelab.FlexibleString", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }

    override fun deserialize(decoder: Decoder): String {
        val input = decoder as? JsonDecoder ?: return decoder.decodeString()
        return when (val element = input.decodeJsonElement()) {
            is JsonNull -> ""
            is JsonPrimitive -> element.content
            else -> element.toString()
        }
    }
}

@Serializable
data class LiftosaurErrorDto(
    val code: String = "",
    val message: String = "",
    val details: JsonElement? = null,
)

/**
 * Liftosaur API `{ "data": ... }` zarfı. Hata durumunda `{ "error": {...} }`
 * de aynı zarf üzerinden okunabilir.
 */
@Serializable
data class LiftosaurEnvelope<T>(
    val data: T? = null,
    val error: LiftosaurErrorDto? = null,
)

// --- Programs ---

@Serializable
data class ProgramDto(
    @Serializable(with = FlexibleStringSerializer::class)
    val id: String = "",
    val name: String = "",
    val text: String = "",
    val isCurrent: Boolean = false,
    // Olası küçük alan varyasyonları
    val programText: String? = null,
    val current: Boolean? = null,
) {
    fun toDomain(): LiftosaurProgram = LiftosaurProgram(
        id = id,
        name = name,
        text = text.ifBlank { programText.orEmpty() },
        isCurrent = isCurrent || current == true,
    )
}

@Serializable
data class ProgramSummaryDto(
    @Serializable(with = FlexibleStringSerializer::class)
    val id: String = "",
    val name: String = "",
    val isCurrent: Boolean = false,
    val current: Boolean? = null,
) {
    fun toDomain(): LiftosaurProgramSummary = LiftosaurProgramSummary(
        id = id,
        name = name,
        isCurrent = isCurrent || current == true,
    )
}

@Serializable
data class ProgramsDataDto(
    val programs: List<ProgramSummaryDto> = emptyList(),
)

// --- History ---

@Serializable
data class HistorySetDto(
    val exerciseName: String? = null,
    val name: String? = null,
    val weightKg: JsonElement? = null,
    val weight: JsonElement? = null,
    val reps: Int? = null,
    val rpe: JsonElement? = null,
    val timestampEpochMillis: Long? = null,
    val isWarmup: Boolean = false,
)

@Serializable
data class HistoryRecordDto(
    @Serializable(with = FlexibleStringSerializer::class)
    val id: String = "",
    val text: String = "",
    val date: String? = null,
    val programName: String? = null,
    val dayName: String? = null,
    val week: Int? = null,
    val dayInWeek: Int? = null,
    val sets: List<HistorySetDto> = emptyList(),
) {
    fun toDomain(): LiftosaurHistoryRecord = LiftosaurHistoryRecord(id = id, text = text)
}

@Serializable
data class HistoryDataDto(
    val records: List<HistoryRecordDto> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: JsonElement? = null,
    val next_cursor: JsonElement? = null,
) {
    fun nextCursorString(): String? = cursorString(nextCursor) ?: cursorString(next_cursor)

    fun toDomain(): LiftosaurHistoryPage = LiftosaurHistoryPage(
        records = records.map { it.toDomain() },
        hasMore = hasMore,
        nextCursor = nextCursorString(),
    )
}

internal fun cursorString(element: JsonElement?): String? = when (element) {
    null -> null
    is JsonNull -> null
    is JsonPrimitive -> element.content.trim().takeIf { it.isNotEmpty() && it != "null" }
    else -> element.toString().trim().takeIf { it.isNotEmpty() }
}

// --- Exercise data (1RM + muscle overrides) ---

@Serializable
data class ExerciseDataDto(
    val key: String = "",
    val exerciseName: String? = null,
    val name: String? = null,
    val rm1: JsonElement? = null,
    val rounding: JsonElement? = null,
    val notes: String? = null,
    val muscleMultipliers: Map<String, JsonElement>? = null,
    val muscleOverrides: Map<String, JsonElement>? = null,
    val isUnilateral: Boolean? = null,
) {
    fun toDomain(): LiftosaurExerciseData {
        val rawRm1 = rm1?.let { elementText(it) }
        val multipliers = parseMultipliers(muscleMultipliers ?: muscleOverrides)
        return LiftosaurExerciseData(
            key = key,
            exerciseName = exerciseName?.takeIf { it.isNotBlank() } ?: name.orEmpty(),
            rm1Kg = WeightMath.parseWeightToKg(rawRm1),
            rm1Raw = rawRm1,
            rounding = rounding?.let { elementDouble(it) },
            notes = notes,
            muscleMultipliers = multipliers,
            isUnilateral = isUnilateral,
        )
    }
}

@Serializable
data class ExerciseDataListDto(
    val exerciseData: List<ExerciseDataDto> = emptyList(),
    // Olası varyasyon: alan adı `exercises` olabilir
    val exercises: List<ExerciseDataDto> = emptyList(),
) {
    fun all(): List<ExerciseDataDto> =
        if (exerciseData.isNotEmpty()) exerciseData else exercises
}

// --- Next workout (aktif konum) ---

@Serializable
data class DayDataDto(
    val day: Int? = null,
    val week: Int? = null,
    val dayInWeek: Int? = null,
)

@Serializable
data class NextWorkoutDto(
    val programId: String? = null,
    val programName: String? = null,
    val dayName: String? = null,
    val dayData: DayDataDto? = null,
    val day: Int? = null,
    val week: Int? = null,
    val dayInWeek: Int? = null,
) {
    fun toDomain(): LiftosaurNextWorkout = LiftosaurNextWorkout(
        programId = programId,
        programName = programName,
        dayName = dayName,
        day = dayData?.day ?: day,
        week = dayData?.week ?: week,
        dayInWeek = dayData?.dayInWeek ?: dayInWeek,
    )
}

@Serializable
data class NextWorkoutDataDto(
    val workout: NextWorkoutDto? = null,
)

// --- Yardımcılar ---

private fun elementText(element: JsonElement): String? = when (element) {
    is JsonNull -> null
    is JsonPrimitive -> element.content.trim().takeIf { it.isNotEmpty() }
    else -> element.toString().trim().takeIf { it.isNotEmpty() }
}

private fun elementDouble(element: JsonElement): Double? = when (element) {
    is JsonNull -> null
    is JsonPrimitive -> element.doubleOrNull
        ?: element.content.trim().toDoubleOrNull()
    else -> null
}

private fun parseMultipliers(source: Map<String, JsonElement>?): Map<String, Double> {
    if (source == null) return emptyMap()
    val result = LinkedHashMap<String, Double>()
    for ((muscle, value) in source) {
        val name = muscle.trim()
        if (name.isEmpty()) continue
        val multiplier = when (val primitive = value) {
            is JsonPrimitive -> primitive.doubleOrNull
                ?: primitive.content.trim().toDoubleOrNull()
                ?: primitive.booleanOrNull?.let { if (it) 1.0 else 0.0 }
            else -> null
        } ?: continue
        result[name] = multiplier
    }
    return result
}

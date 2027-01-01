package com.fatiguelab.app.data.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class ExerciseMapDto(
    val meta: JsonElement? = null,
    val mappings: Map<String, String> = emptyMap(),
)

/**
 * `assets/exercise_map.json` dosyasını okur.
 *
 * Beklenen biçim: `{ "meta": {...}, "mappings": { "Squat": "0043", ... } }`.
 * Geriye dönük uyumluluk için doğrudan `{ "Squat": "0043", ... }` biçimi de
 * desteklenir.
 */
object ExerciseMapParser {
    const val ASSET_NAME = "exercise_map.json"

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    fun parse(jsonText: String): Map<String, String> {
        val root = json.parseToJsonElement(jsonText)
        val obj = root as? JsonObject ?: return emptyMap()
        val mappingsElement = obj["mappings"] as? JsonObject
        val source: JsonObject = mappingsElement ?: obj

        val result = LinkedHashMap<String, String>()
        for ((key, value) in source) {
            if (source === obj && key == "meta") continue
            val primitive = value as? JsonPrimitive ?: continue
            val target = primitive.contentOrNull?.trim().orEmpty()
            if (key.isNotBlank() && target.isNotEmpty()) {
                result[key] = target
            }
        }
        return result
    }
}

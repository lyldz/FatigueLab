package com.fatiguelab.app.data.local

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Room için `List<String>` ↔ JSON metni dönüştürücüleri.
 * Bozuk/eski veride güvenli biçimde boş listeye düşer.
 */
class StringListConverters {
    @TypeConverter
    fun fromList(value: List<String>?): String =
        json.encodeToString(ListSerializer(String.serializer()), value ?: emptyList())

    @TypeConverter
    fun toList(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), value)
        }.getOrDefault(emptyList())
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
    }
}

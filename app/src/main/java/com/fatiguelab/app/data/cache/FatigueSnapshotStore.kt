package com.fatiguelab.app.data.cache

import android.content.Context
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Ana ekran widget'ının okuyacağı hafif yorgunluk anlık görüntüsü.
 *
 * Widget bu modeli doğrudan küçük JSON dosyasından okur; Room veya ağ çağrısı
 * yapmaz. [muscles] yalnızca kas grubu adı ve `0..100` aralığına kırpılmış
 * yorgunluk yüzdesini taşır.
 */
@Serializable
data class FatigueWidgetMuscle(
    val muscleGroup: String,
    val fatiguePercent: Float,
)

/** Widget dosyasının kararlı JSON biçimi. */
@Serializable
data class FatigueWidgetSnapshot(
    val updatedAtEpochMillis: Long = 0L,
    val muscles: List<FatigueWidgetMuscle> = emptyList(),
) {
    companion object {
        /** Motordaki tam anlık görüntüyü widget için hafif modele indirger. */
        fun from(snapshot: FatigueSnapshot, savedAtEpochMillis: Long): FatigueWidgetSnapshot =
            FatigueWidgetSnapshot(
                updatedAtEpochMillis = savedAtEpochMillis.coerceAtLeast(0L),
                muscles = snapshot.muscles.values.map { muscle ->
                    FatigueWidgetMuscle(
                        muscleGroup = muscle.muscleGroup,
                        fatiguePercent = sanitizePercent(muscle.fatiguePercent),
                    )
                },
            )

        fun sanitizePercent(raw: Float): Float {
            if (raw.isNaN()) return 0f
            return raw.coerceIn(0f, 100f)
        }
    }
}

/** Widget snapshot'ının JSON serileştirici/ayrıştırıcısı (saf Kotlin). */
object FatigueWidgetSnapshotCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: FatigueWidgetSnapshot): String =
        json.encodeToString(FatigueWidgetSnapshot.serializer(), snapshot)

    /** Boş, bozuk veya geçersiz JSON'da güvenli `null` döner. */
    fun decode(raw: String?): FatigueWidgetSnapshot? {
        if (raw.isNullOrBlank()) return null
        val decoded = runCatching {
            json.decodeFromString(FatigueWidgetSnapshot.serializer(), raw)
        }.getOrNull() ?: return null
        return decoded.copy(
            updatedAtEpochMillis = decoded.updatedAtEpochMillis.coerceAtLeast(0L),
            muscles = decoded.muscles
                .asSequence()
                .map { muscle ->
                    FatigueWidgetMuscle(
                        muscleGroup = muscle.muscleGroup.trim(),
                        fatiguePercent = FatigueWidgetSnapshot.sanitizePercent(muscle.fatiguePercent),
                    )
                }
                .filter { it.muscleGroup.isNotEmpty() }
                .toList(),
        )
    }
}

/**
 * Widget özetini uygulamanın özel dosya dizinindeki küçük JSON dosyasında
 * (`fatigue_widget_snapshot.json`) tutar.
 *
 * - Yalnızca cihaz içi dosya I/O'sı yapar; ağ veya Room erişimi yoktur.
 * - Yazma işlemi geçici dosya + yeniden adlandırma ile atomik yapılmaya çalışılır;
 *   herhangi bir dosya hatasında `false` döner ve ana akışı düşürmez.
 * - Bozuk/eksik dosyada [load] güvenli `null` döner.
 */
class FatigueSnapshotStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, FILE_NAME),
    )

    @Synchronized
    fun save(
        snapshot: FatigueSnapshot,
        savedAtEpochMillis: Long = clock(),
    ): Boolean = write(FatigueWidgetSnapshot.from(snapshot, savedAtEpochMillis))

    @Synchronized
    fun saveWidgetSnapshot(snapshot: FatigueWidgetSnapshot): Boolean = write(snapshot)

    @Synchronized
    fun load(): FatigueWidgetSnapshot? {
        val raw = runCatching {
            if (!file.exists()) return null
            file.readText(Charsets.UTF_8)
        }.getOrNull() ?: return null
        return FatigueWidgetSnapshotCodec.decode(raw)
    }

    @Synchronized
    fun clear() {
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    private fun write(snapshot: FatigueWidgetSnapshot): Boolean {
        val encoded = FatigueWidgetSnapshotCodec.encode(snapshot)
        return runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(encoded, Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!temp.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                temp.delete()
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        const val FILE_NAME = "fatigue_widget_snapshot.json"
    }
}

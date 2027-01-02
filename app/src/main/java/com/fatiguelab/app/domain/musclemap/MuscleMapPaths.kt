package com.fatiguelab.app.domain.musclemap

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.min

/** Görünüm cinsiyeti. */
enum class MuscleMapGender(val assetValue: String) {
    MALE("male"),
    FEMALE("female"),
    ;

    companion object {
        fun fromAssetValue(raw: String): MuscleMapGender? =
            entries.firstOrNull { it.assetValue.equals(raw.trim(), ignoreCase = true) }
    }
}

/** Görünüm yönü. */
enum class MuscleMapSide(val assetValue: String) {
    FRONT("front"),
    BACK("back"),
    ;

    companion object {
        fun fromAssetValue(raw: String): MuscleMapSide? =
            entries.firstOrNull { it.assetValue.equals(raw.trim(), ignoreCase = true) }
    }
}

/** Dört vücut görünümünden biri. */
data class MuscleMapViewKey(
    val gender: MuscleMapGender = MuscleMapGender.MALE,
    val side: MuscleMapSide = MuscleMapSide.FRONT,
) {
    val assetKey: String get() = "${gender.assetValue}-${side.assetValue}"

    companion object {
        val ALL: List<MuscleMapViewKey> = listOf(
            MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.FRONT),
            MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.BACK),
            MuscleMapViewKey(MuscleMapGender.FEMALE, MuscleMapSide.FRONT),
            MuscleMapViewKey(MuscleMapGender.FEMALE, MuscleMapSide.BACK),
        )

        fun fromAssetKey(raw: String): MuscleMapViewKey? {
            val parts = raw.trim().split('-')
            if (parts.size != 2) return null
            val gender = MuscleMapGender.fromAssetValue(parts[0]) ?: return null
            val side = MuscleMapSide.fromAssetValue(parts[1]) ?: return null
            return MuscleMapViewKey(gender, side)
        }
    }
}

@Serializable
data class MuscleMapMeta(
    val source: String = "",
    val sourceUrl: String = "",
    val adaptedVia: String = "",
    val adaptedViaUrl: String = "",
    val muscleMapRevision: String = "",
    val license: String = "",
    val copyright: String = "",
    val notice: String = "",
    val generatedBy: String = "",
    val viewCount: Int = 0,
    val pathCount: Int = 0,
    val uniqueMuscleCount: Int = 0,
)

@Serializable
data class MusclePathAsset(
    val id: String,
    val path: String,
)

@Serializable
data class MuscleViewAsset(
    val key: String,
    val gender: String = "",
    val side: String = "",
    val viewBox: List<Float> = emptyList(),
    val outline: String = "",
    val muscles: List<MusclePathAsset> = emptyList(),
)

@Serializable
data class MuscleMapPathsDto(
    val meta: MuscleMapMeta = MuscleMapMeta(),
    val views: List<MuscleViewAsset> = emptyList(),
)

/** viewBox dikdörtgeni (SVG kullanıcı birimi). */
data class SvgRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val isValid: Boolean get() = width > 0f && height > 0f && left.isFinite() && top.isFinite()
}

/** Tek bir kas path'inin ayrıştırılmış hali. */
class MusclePathGeometry(
    val svgId: String,
    val region: MuscleRegion,
    val sourcePath: String,
    val svgPath: SvgPath,
)

/** Bir vücut görünümünün outline + kas path geometrisi. */
class MuscleViewGeometry(
    val key: MuscleMapViewKey,
    val viewBox: SvgRect,
    val outline: SvgPath,
    val muscles: List<MusclePathGeometry>,
) {
    /** Bu görünümde çizilebilen anatomik bölgeler (sıra asset sırası). */
    val regions: List<MuscleRegion> get() = muscles.map { it.region }.distinct()

    fun containsRegion(region: MuscleRegion): Boolean = muscles.any { it.region == region }

    fun pathsFor(region: MuscleRegion): List<MusclePathGeometry> =
        muscles.filter { it.region == region }
}

/** Ayrıştırılmış kas haritası varlığı. */
class MuscleMapPaths(
    val meta: MuscleMapMeta,
    val views: Map<MuscleMapViewKey, MuscleViewGeometry>,
) {
    fun viewFor(key: MuscleMapViewKey): MuscleViewGeometry? = views[key]

    fun viewFor(gender: MuscleMapGender, side: MuscleMapSide): MuscleViewGeometry? =
        views[MuscleMapViewKey(gender, side)]

    val totalMusclePaths: Int get() = views.values.sumOf { it.muscles.size }
    val uniqueRegions: Set<MuscleRegion> get() = views.values.flatMap { it.regions }.toSet()
    val totalOutlines: Int get() = views.size
}

/**
 * `assets/muscle_map_paths.json` dosyasını ayrıştırır ve doğrular.
 *
 * Her kas path'i [MuscleRegion] modeline eşlenmek zorundadır; eşlenmeyen bir
 * SVG kimliği verinin sessizce kaybolmasını önlemek için hata fırlatır.
 */
object MuscleMapPathsParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    fun parse(rawJson: String): MuscleMapPaths {
        val dto = json.decodeFromString(MuscleMapPathsDto.serializer(), rawJson)
        require(dto.views.isNotEmpty()) { "Kas haritası varlığı görünüm içermiyor" }
        val views = LinkedHashMap<MuscleMapViewKey, MuscleViewGeometry>()
        for (viewAsset in dto.views) {
            val key = MuscleMapViewKey.fromAssetKey(viewAsset.key)
                ?: throw IllegalArgumentException("Geçersiz görünüm anahtarı: ${viewAsset.key}")
            require(key !in views) { "Kopya görünüm anahtarı: ${viewAsset.key}" }
            require(viewAsset.viewBox.size == 4) {
                "${viewAsset.key}: viewBox 4 değer içermeli"
            }
            val rect = SvgRect(
                left = viewAsset.viewBox[0],
                top = viewAsset.viewBox[1],
                width = viewAsset.viewBox[2],
                height = viewAsset.viewBox[3],
            )
            require(rect.isValid) { "${viewAsset.key}: geçersiz viewBox ${viewAsset.viewBox}" }
            val outline = SvgPath.parse(viewAsset.outline)
            require(viewAsset.muscles.isNotEmpty()) { "${viewAsset.key}: kas yolu yok" }
            val muscles = viewAsset.muscles.map { muscleAsset ->
                val id = muscleAsset.id.trim()
                val region = MuscleRegion.fromSvgId(id)
                    ?: throw IllegalArgumentException("Eşlenmemiş SVG kas kimliği: $id (${viewAsset.key})")
                MusclePathGeometry(
                    svgId = region.svgId,
                    region = region,
                    sourcePath = muscleAsset.path,
                    svgPath = SvgPath.parse(muscleAsset.path),
                )
            }
            views[key] = MuscleViewGeometry(
                key = key,
                viewBox = rect,
                outline = outline,
                muscles = muscles,
            )
        }
        return MuscleMapPaths(meta = dto.meta, views = views)
    }
}

/** viewBox → ekran (piksel) dönüşümü; en-boy oranını korur ve ortalar. */
data class MuscleMapViewport(
    val viewBox: SvgRect,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
) {
    fun toScreenX(x: Float): Float = x * scale + offsetX
    fun toScreenY(y: Float): Float = y * scale + offsetY
    fun toViewBoxX(screenX: Float): Float = (screenX - offsetX) / scale
    fun toViewBoxY(screenY: Float): Float = (screenY - offsetY) / scale

    fun toViewBox(screenX: Float, screenY: Float): SvgPoint =
        SvgPoint(toViewBoxX(screenX), toViewBoxY(screenY))

    companion object {
        fun fit(
            viewBox: SvgRect,
            canvasWidth: Float,
            canvasHeight: Float,
            paddingPx: Float = 0f,
        ): MuscleMapViewport {
            val safeWidth = max(1f, canvasWidth)
            val safeHeight = max(1f, canvasHeight)
            val padding = paddingPx.coerceAtLeast(0f)
            val availableWidth = max(1f, safeWidth - 2f * padding)
            val availableHeight = max(1f, safeHeight - 2f * padding)
            val scale = if (viewBox.isValid) {
                min(availableWidth / viewBox.width, availableHeight / viewBox.height)
            } else {
                1f
            }
            val renderedWidth = viewBox.width * scale
            val renderedHeight = viewBox.height * scale
            val offsetX = padding + (availableWidth - renderedWidth) / 2f - viewBox.left * scale
            val offsetY = padding + (availableHeight - renderedHeight) / 2f - viewBox.top * scale
            return MuscleMapViewport(viewBox, scale, offsetX, offsetY)
        }
    }
}

/**
 * Path tabanlı kas seçimi (hit-test).
 *
 * 1. Dokunulan noktayı içeren tüm path'ler arasından en küçük sınır kutusuna
 *    sahip olan seçilir (örtüşen küçük kaslar büyük kasların altında kalmaz).
 * 2. Hiçbir path noktayı içermiyorsa [tolerancePx] yarıçapındaki en yakın
 *    path'e düşülür; böylece küçük/ince kaslar da erişilebilir kalır.
 */
object MuscleMapHitTester {
    fun hitTest(
        view: MuscleViewGeometry,
        viewport: MuscleMapViewport,
        touchX: Float,
        touchY: Float,
        tolerancePx: Float = 0f,
    ): MuscleRegion? {
        if (!touchX.isFinite() || !touchY.isFinite() || !viewport.scale.isFinite() || viewport.scale <= 0f) {
            return null
        }
        val point = viewport.toViewBox(touchX, touchY)
        val toleranceUnits = if (tolerancePx.isFinite() && tolerancePx > 0f) tolerancePx / viewport.scale else 0f
        return hitTestInViewBox(view, point.x, point.y, toleranceUnits)
    }

    fun hitTestInViewBox(
        view: MuscleViewGeometry,
        x: Float,
        y: Float,
        toleranceUnits: Float = 0f,
    ): MuscleRegion? {
        if (!x.isFinite() || !y.isFinite()) return null
        val exact = view.muscles.withIndex().filter { (_, muscle) ->
            muscle.svgPath.contains(x, y)
        }
        if (exact.isNotEmpty()) {
            return exact.minWithOrNull(
                compareBy<IndexedValue<MusclePathGeometry>> { it.value.svgPath.bounds.area }
                    .thenByDescending { it.index },
            )?.value?.region
        }
        val tolerance = if (toleranceUnits.isFinite() && toleranceUnits > 0f) toleranceUnits else 0f
        val nearby = view.muscles.withIndex()
            .map { indexed -> indexed to indexed.value.svgPath.distanceTo(x, y) }
            .filter { (_, distance) -> distance <= tolerance + 1e-4f }
        if (nearby.isEmpty()) return null
        return nearby.minWithOrNull(
            compareBy<Pair<IndexedValue<MusclePathGeometry>, Float>> { it.second }
                .thenBy { it.first.value.svgPath.bounds.area }
                .thenByDescending { it.first.index },
        )?.first?.value?.region
    }
}

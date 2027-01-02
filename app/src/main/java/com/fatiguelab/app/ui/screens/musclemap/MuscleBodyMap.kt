package com.fatiguelab.app.ui.screens.musclemap

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fatiguelab.app.domain.musclemap.MuscleColorMode
import com.fatiguelab.app.domain.musclemap.MuscleMapData
import com.fatiguelab.app.domain.musclemap.MuscleMapGender
import com.fatiguelab.app.domain.musclemap.MuscleMapHitTester
import com.fatiguelab.app.domain.musclemap.MuscleMapPaths
import com.fatiguelab.app.domain.musclemap.MuscleMapViewKey
import com.fatiguelab.app.domain.musclemap.MuscleMapViewport
import com.fatiguelab.app.domain.musclemap.MuscleMapSide
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import com.fatiguelab.app.domain.musclemap.MuscleViewGeometry
import com.fatiguelab.app.domain.musclemap.SvgPath
import com.fatiguelab.app.domain.musclemap.SvgPathCommand
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.InactiveMuscle
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.MuscleMapColors
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainerLow

/**
 * WebView kullanmadan Jetpack Compose `Canvas` üzerinde çizilen kas haritası.
 *
 * - Vektör yolları [SvgPath] ile ayrıştırılıp Compose [Path]'e dönüştürülür;
 *   viewBox en-boy oranı korunarak ölçeklenir (her yoğunlukta keskin).
 * - Erkek/kadın ve ön/arka görünüm geçişi [VIEW_TRANSITION_MS] (250 ms)
 *   süren `Crossfade` ile yumuşak yapılır; renk değişimleri 250 ms'de
 *   `animateColorAsState` ile GPU dostu biçimde harmanlanır.
 * - Dokunma [MuscleMapHitTester] ile path tabanlıdır: örtüşen bölgelerde en
 *   küçük path seçilir, `hitTolerancePx` (12 dp) yarıçapında tolerans tanır.
 * - Seçili kas termal renk dolgusu üzerine belirgin çift konturla çizilir.
 */
@Composable
fun MuscleBodyMap(
    paths: MuscleMapPaths,
    viewKey: MuscleMapViewKey,
    colorMode: MuscleColorMode,
    data: MuscleMapData,
    selectedRegion: MuscleRegion?,
    onSelectRegion: (MuscleRegion?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Crossfade(
        targetState = viewKey,
        animationSpec = tween(durationMillis = VIEW_TRANSITION_MS),
        label = "muscleBodyMapView",
        modifier = modifier,
    ) { animatedKey ->
        val geometry = paths.viewFor(animatedKey)
        if (geometry != null) {
            MuscleViewCanvas(
                geometry = geometry,
                colorMode = colorMode,
                data = data,
                selectedRegion = selectedRegion?.takeIf { geometry.containsRegion(it) },
                onSelectRegion = onSelectRegion,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MuscleViewCanvas(
    geometry: MuscleViewGeometry,
    colorMode: MuscleColorMode,
    data: MuscleMapData,
    selectedRegion: MuscleRegion?,
    onSelectRegion: (MuscleRegion?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outlinePath = remember(geometry) { geometry.outline.toComposePath() }
    val musclePaths = remember(geometry) {
        geometry.muscles.map { muscle -> muscle to muscle.svgPath.toComposePath() }
    }
    val regionColors: Map<MuscleRegion, Color> = geometry.regions.associateWith { region ->
        val target = MuscleMapColors.colorFor(
            mode = colorMode,
            detail = data.detailFor(region),
            hasTrainingData = data.hasTrainingData,
        )
        val animated by animateColorAsState(
            targetValue = target,
            animationSpec = tween(durationMillis = COLOR_TRANSITION_MS),
            label = "muscleColor_${region.name}",
        )
        animated
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val hitTolerancePx = with(density) { HIT_TOLERANCE_DP.dp.toPx() }
    val viewDescription = buildString {
        append(
            when (geometry.key.gender) {
                MuscleMapGender.MALE -> "Erkek"
                MuscleMapGender.FEMALE -> "Kadın"
            },
        )
        append(
            when (geometry.key.side) {
                MuscleMapSide.FRONT -> " ön"
                MuscleMapSide.BACK -> " arka"
            },
        )
        append(" vücut kas haritası")
        append(". Seçili kas: ")
        append(selectedRegion?.displayNameTr ?: "yok")
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(DeepSlateSurface)
            .border(1.dp, LabGridBorder, RoundedCornerShape(20.dp)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .semantics {
                    contentDescription = viewDescription
                }
                .pointerInput(geometry, canvasSize, hitTolerancePx) {
                    detectTapGestures { offset ->
                        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@detectTapGestures
                        val viewport = MuscleMapViewport.fit(
                            viewBox = geometry.viewBox,
                            canvasWidth = canvasSize.width.toFloat(),
                            canvasHeight = canvasSize.height.toFloat(),
                        )
                        val hit = MuscleMapHitTester.hitTest(
                            view = geometry,
                            viewport = viewport,
                            touchX = offset.x,
                            touchY = offset.y,
                            tolerancePx = hitTolerancePx,
                        )
                        onSelectRegion(hit)
                    }
                },
        ) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val viewport = MuscleMapViewport.fit(
                viewBox = geometry.viewBox,
                canvasWidth = size.width,
                canvasHeight = size.height,
            )
            if (viewport.scale <= 0f || !viewport.scale.isFinite()) return@Canvas
            val unit = 1f / viewport.scale
            withTransform({
                translate(left = viewport.offsetX, top = viewport.offsetY)
                scale(scaleX = viewport.scale, scaleY = viewport.scale, pivot = Offset.Zero)
            }) {
                // Vücut silueti: koyu zemin + ince sınır.
                drawPath(path = outlinePath, color = SlateContainerLow, style = Fill)
                drawPath(
                    path = outlinePath,
                    color = LabGridBorder,
                    style = Stroke(width = 1.5.dp.toPx() * unit, join = StrokeJoin.Round),
                )
                // Kas bölgeleri (asset sırası: alttan üste).
                for ((muscle, path) in musclePaths) {
                    val fill = regionColors[muscle.region] ?: InactiveMuscle
                    drawPath(path = path, color = fill, style = Fill)
                    drawPath(
                        path = path,
                        color = ObsidianBg.copy(alpha = 0.45f),
                        style = Stroke(width = 0.75.dp.toPx() * unit, join = StrokeJoin.Round),
                    )
                }
                // Seçili kas: belirgin dış halka + iç beyaz kontur.
                if (selectedRegion != null) {
                    val selectedPaths = musclePaths.filter { it.first.region == selectedRegion }
                    for ((_, path) in selectedPaths) {
                        drawPath(
                            path = path,
                            color = RecoveryCyan,
                            style = Stroke(width = 3.5.dp.toPx() * unit, join = StrokeJoin.Round),
                        )
                    }
                    for ((_, path) in selectedPaths) {
                        drawPath(
                            path = path,
                            color = IceWhite,
                            style = Stroke(width = 1.25.dp.toPx() * unit, join = StrokeJoin.Round),
                        )
                    }
                }
            }
        }
    }
}

private fun SvgPath.toComposePath(): Path = Path().apply {
    fillType = PathFillType.NonZero
    for (command in commands) {
        when (command) {
            is SvgPathCommand.MoveTo -> moveTo(command.x, command.y)
            is SvgPathCommand.LineTo -> lineTo(command.x, command.y)
            is SvgPathCommand.CubicTo -> cubicTo(
                command.x1,
                command.y1,
                command.x2,
                command.y2,
                command.x,
                command.y,
            )

            SvgPathCommand.Close -> close()
        }
    }
}

const val VIEW_TRANSITION_MS: Int = 250
const val COLOR_TRANSITION_MS: Int = 250
const val HIT_TOLERANCE_DP: Int = 12

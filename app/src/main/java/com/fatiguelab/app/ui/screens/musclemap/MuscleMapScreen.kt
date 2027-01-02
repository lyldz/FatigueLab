package com.fatiguelab.app.ui.screens.musclemap

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.VolumeStatus
import com.fatiguelab.app.domain.musclemap.MuscleColorMode
import com.fatiguelab.app.domain.musclemap.MuscleExerciseItem
import com.fatiguelab.app.domain.musclemap.MuscleExerciseSource
import com.fatiguelab.app.domain.musclemap.MuscleMapData
import com.fatiguelab.app.domain.musclemap.MuscleMapGender
import com.fatiguelab.app.domain.musclemap.MuscleMapSide
import com.fatiguelab.app.domain.musclemap.MuscleMapViewKey
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import com.fatiguelab.app.domain.musclemap.MuscleRegionDetail
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.MuscleMapColors
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainer
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Aşama 4 kas haritası ekranının üretim girişi.
 *
 * Aşama 5 alt menü / Drawer navigasyonu bu composable'ı doğrudan çağırabilir;
 * `MainActivity` ve mevcut alt sekme akışı değişmeden çalışmaya devam eder.
 */
@Composable
fun MuscleMapRoute(
    viewModel: MuscleMapViewModel = viewModel(
        factory = MuscleMapViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MuscleMapScreen(
        state = state,
        onSelectView = viewModel::selectView,
        onSelectColorMode = viewModel::selectColorMode,
        onSelectRegion = viewModel::selectRegion,
        onRetry = viewModel::refresh,
        onLoadDemoData = viewModel::loadDemoData,
        modifier = modifier,
    )
}

/**
 * Durumdan bağımsız (stateless) kas haritası ekranı.
 *
 * Testlerde, preview'larda ve Aşama 5 navigasyonunda doğrudan kullanılabilir;
 * tüm veri ve etkileşim çağrıları parametre olarak dışarıdan verilir.
 */
@Composable
fun MuscleMapScreen(
    state: MuscleMapUiState,
    onSelectView: (MuscleMapViewKey) -> Unit,
    onSelectColorMode: (MuscleColorMode) -> Unit,
    onSelectRegion: (MuscleRegion?) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onLoadDemoData: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.muscle_map_title),
                style = MaterialTheme.typography.headlineMedium,
                color = IceWhite,
            )
            Text(
                text = stringResource(R.string.muscle_map_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        }

        // Erkek / Kadın seçici
        SelectorGroup(
            label = stringResource(R.string.muscle_map_gender_label),
            options = listOf(
                MuscleMapViewKey(MuscleMapGender.MALE, state.selectedView.side) to
                    stringResource(R.string.muscle_map_gender_male),
                MuscleMapViewKey(MuscleMapGender.FEMALE, state.selectedView.side) to
                    stringResource(R.string.muscle_map_gender_female),
            ),
            selected = state.selectedView,
            onSelect = onSelectView,
        )

        // Ön / Arka seçici
        SelectorGroup(
            label = stringResource(R.string.muscle_map_side_label),
            options = listOf(
                MuscleMapViewKey(state.selectedView.gender, MuscleMapSide.FRONT) to
                    stringResource(R.string.muscle_map_side_front),
                MuscleMapViewKey(state.selectedView.gender, MuscleMapSide.BACK) to
                    stringResource(R.string.muscle_map_side_back),
            ),
            selected = state.selectedView,
            onSelect = onSelectView,
        )

        // Renk modu anahtarı
        SelectorGroup(
            label = stringResource(R.string.muscle_map_color_mode_label),
            options = MuscleColorMode.entries.map { mode ->
                mode to stringResource(
                    when (mode) {
                        MuscleColorMode.FATIGUE -> R.string.muscle_map_mode_fatigue
                        MuscleColorMode.VOLUME -> R.string.muscle_map_mode_volume
                    },
                )
            },
            selected = state.colorMode,
            onSelect = onSelectColorMode,
        )

        // Harita veya yükleme/hata durumu
        when {
            state.paths == null && state.isLoading -> LoadingBox()
            state.paths == null && state.errorMessage != null -> ErrorBox(
                message = state.errorMessage,
                onRetry = onRetry,
            )

            state.paths == null -> LoadingBox()
            else -> {
                val geometry = state.currentViewGeometry
                if (geometry != null) {
                    MuscleBodyMap(
                        paths = state.paths,
                        viewKey = state.selectedView,
                        colorMode = state.colorMode,
                        data = state.data,
                        selectedRegion = state.selectedRegion,
                        onSelectRegion = onSelectRegion,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(460.dp),
                    )
                }
            }
        }

        // Renk skalası açıklaması (legend)
        LegendCard(
            mode = state.colorMode,
            mev = state.data.mev,
            mrv = state.data.mrv,
        )

        // Boş veri durumu
        if (!state.isLoading && state.paths != null && !state.hasTrainingData) {
            EmptyDataCard(
                isSeeding = state.isSeedingDemoData,
                onLoadDemoData = onLoadDemoData,
            )
        }

        // Ekran okuyucu ve küçük kaslar için erişilebilir kas listesi
        if (state.paths != null && state.availableRegions.isNotEmpty()) {
            AccessibleMuscleList(
                regions = state.availableRegions,
                data = state.data,
                selectedRegion = state.selectedRegion,
                onSelectRegion = onSelectRegion,
            )
        }

        // Seçili kas detayı
        val detail = state.selectedDetail
        if (detail != null) {
            MuscleDetailCard(
                detail = detail,
                colorMode = state.colorMode,
                hasTrainingData = state.hasTrainingData,
            )
        } else {
            PromptCard()
        }
    }
}

@Composable
private fun <T> SelectorGroup(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TitaniumGray,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((value, text) in options) {
                ChoiceChip(
                    text = text,
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (selected) RecoveryCyan.copy(alpha = 0.16f) else DeepSlateSurface
    val border = if (selected) RecoveryCyan else LabGridBorder
    val textColor = if (selected) RecoveryCyan else IceWhite
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LoadingBox() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(460.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(DeepSlateSurface)
            .border(1.dp, LabGridBorder, RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(color = RecoveryCyan)
            Text(
                text = stringResource(R.string.muscle_map_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        }
    }
}

@Composable
private fun ErrorBox(message: String, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = DeepSlateSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, PeakCrimson.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = IceWhite,
            )
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = RecoveryCyan, contentColor = ObsidianBg),
            ) {
                Text(text = stringResource(R.string.muscle_map_retry))
            }
        }
    }
}

@Composable
private fun LegendCard(mode: MuscleColorMode, mev: Int, mrv: Int) {
    val stops = MuscleMapColors.legendStops(mode)
    val labels = MuscleMapColors.legendLabelsTr(mode)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = DeepSlateSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, LabGridBorder),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.muscle_map_color_mode_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = TitaniumGray,
                )
                Text(
                    text = mode.labelTr,
                    style = MaterialTheme.typography.labelLarge,
                    color = RecoveryCyan,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(colors = stops)),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (label in labels) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = TitaniumGray,
                    )
                }
            }
            if (mode == MuscleColorMode.VOLUME) {
                Text(
                    text = "MEV $mev set · MRV $mrv set / hafta",
                    style = MaterialTheme.typography.labelSmall,
                    color = TitaniumGray,
                )
            } else {
                Text(
                    text = "Yeşil hazır · sarı/turuncu yorgun · kırmızı çok yorgun",
                    style = MaterialTheme.typography.labelSmall,
                    color = TitaniumGray,
                )
            }
        }
    }
}

@Composable
private fun EmptyDataCard(isSeeding: Boolean, onLoadDemoData: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = DeepSlateSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, WarmGold.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.muscle_map_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = WarmGold,
            )
            Text(
                text = stringResource(R.string.muscle_map_empty_message),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
            Button(
                onClick = onLoadDemoData,
                enabled = !isSeeding,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RecoveryCyan,
                    contentColor = ObsidianBg,
                ),
            ) {
                if (isSeeding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = ObsidianBg,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = stringResource(R.string.muscle_map_load_demo))
            }
        }
    }
}

@Composable
private fun AccessibleMuscleList(
    regions: List<MuscleRegion>,
    data: MuscleMapData,
    selectedRegion: MuscleRegion?,
    onSelectRegion: (MuscleRegion?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.muscle_map_accessible_list_title),
            style = MaterialTheme.typography.labelMedium,
            color = TitaniumGray,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(regions, key = { it.name }) { region ->
                val detail = data.detailFor(region)
                val selected = region == selectedRegion
                val description = regionDescription(region, detail)
                val background = if (selected) RecoveryCyan.copy(alpha = 0.16f) else DeepSlateSurface
                val border = if (selected) RecoveryCyan else LabGridBorder
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(background)
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .selectable(
                            selected = selected,
                            onClick = { onSelectRegion(region) },
                            role = Role.Button,
                        )
                        .semantics { contentDescription = description }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = region.displayNameTr,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) RecoveryCyan else IceWhite,
                    )
                    Text(
                        text = "%${detail.fatiguePercent.roundToInt()} yorgunluk · ${formatSetCount(detail.weeklySets)} set",
                        style = MaterialTheme.typography.labelSmall,
                        color = TitaniumGray,
                    )
                }
            }
        }
    }
}

private fun regionDescription(region: MuscleRegion, detail: MuscleRegionDetail): String =
    "${region.displayNameTr}, ${muscleGroupLabelTr(detail.muscleGroup)}. " +
        "Yorgunluk yüzde ${detail.fatiguePercent.roundToInt()}, " +
        "toparlanma yüzde ${detail.recoveryPercent.roundToInt()}, " +
        "haftalık ${formatSetCount(detail.weeklySets)} set, " +
        "MEV ${detail.mev}, MRV ${detail.mrv}."

@Composable
private fun PromptCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = DeepSlateSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, LabGridBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.muscle_map_select_prompt_title),
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite,
            )
            Text(
                text = stringResource(R.string.muscle_map_select_prompt_message),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        }
    }
}

@Composable
private fun MuscleDetailCard(
    detail: MuscleRegionDetail,
    colorMode: MuscleColorMode,
    hasTrainingData: Boolean,
) {
    val accent = MuscleMapColors.colorFor(
        mode = colorMode,
        detail = detail,
        hasTrainingData = hasTrainingData,
    )
    val statusColor = when (detail.volumeStatus) {
        VolumeStatus.BELOW_MEV -> WarmGold
        VolumeStatus.OPTIMAL -> AdaptationGreen
        VolumeStatus.ABOVE_MRV -> PeakCrimson
    }
    val statusLabel = when (detail.volumeStatus) {
        VolumeStatus.BELOW_MEV -> "MEV altı"
        VolumeStatus.OPTIMAL -> "Optimal"
        VolumeStatus.ABOVE_MRV -> "MRV üstü"
    }
    val progress = if (detail.mrv > 0) {
        (detail.weeklySets / detail.mrv.toDouble()).coerceIn(0.0, 1.0).toFloat()
    } else {
        0f
    }.let { if (it.isFinite()) it else 0f }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DeepSlateSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, LabGridBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.region.displayNameTr,
                        style = MaterialTheme.typography.headlineSmall,
                        color = IceWhite,
                    )
                    Text(
                        text = detail.region.displayNameEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent)
                        .border(1.dp, IceWhite.copy(alpha = 0.5f), RoundedCornerShape(9.dp)),
                )
            }

            Text(
                text = "Kas grubu: ${muscleGroupLabelTr(detail.muscleGroup)}",
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile(
                    title = "Yorgunluk",
                    value = "%${detail.fatiguePercent.roundToInt()}",
                    valueColor = if (detail.recovered) AdaptationGreen else WarmGold,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    title = "Toparlanma",
                    value = "%${detail.recoveryPercent.roundToInt()}",
                    valueColor = AdaptationGreen,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    title = "Haftalık set",
                    value = formatSetCount(detail.weeklySets),
                    valueColor = statusColor,
                    modifier = Modifier.weight(1f),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "MEV ${detail.mev} · MRV ${detail.mrv} konumu",
                        style = MaterialTheme.typography.labelMedium,
                        color = TitaniumGray,
                    )
                    Text(
                        text = "$statusLabel · ${formatSetCount(detail.weeklySets)}/${detail.mrv} set",
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(SlateContainer),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(statusColor),
                    )
                }
            }

            Text(
                text = if (detail.lastTrainedEpochMillis != null) {
                    "Son antrenman: ${formatTimestamp(detail.lastTrainedEpochMillis)}"
                } else {
                    "Son antrenman: henüz çalıştırılmadı"
                },
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
            if (!detail.recovered && detail.estimatedRecoveryHours > 0.0) {
                Text(
                    text = "Tahmini toparlanma: ${detail.estimatedRecoveryHours.roundToInt()} saat",
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.muscle_map_detail_exercises_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                if (detail.exercises.isEmpty()) {
                    Text(
                        text = stringResource(R.string.muscle_map_detail_no_exercises),
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                    )
                } else {
                    detail.exercises.forEach { exercise ->
                        ExerciseRow(exercise)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    title: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SlateContainer)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ExerciseRow(exercise: MuscleExerciseItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SlateContainer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = exercise.nameTr,
                style = MaterialTheme.typography.bodyLarge,
                color = IceWhite,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when (exercise.source) {
                    MuscleExerciseSource.RECENT_WORKOUT -> "Son antrenman"
                    MuscleExerciseSource.OPEN_GYM_CATALOG -> "openGym"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (exercise.source == MuscleExerciseSource.RECENT_WORKOUT) RecoveryCyan else TitaniumGray,
            )
        }
        Text(
            text = exercise.nameEn,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        if (exercise.source == MuscleExerciseSource.RECENT_WORKOUT) {
            val parts = ArrayList<String>(2)
            exercise.lastPerformedEpochMillis?.let { parts.add(formatTimestamp(it)) }
            if (exercise.workingSetCount > 0) parts.add("${exercise.workingSetCount} set")
            if (parts.isNotEmpty()) {
                Text(
                    text = parts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = TitaniumGray,
                )
            }
        }
    }
}

private fun formatSetCount(sets: Double): String {
    if (!sets.isFinite() || sets <= 0.0) return "0"
    return String.format(Locale.forLanguageTag("tr-TR"), "%.1f", sets)
        .removeSuffix(",0")
}

private fun formatTimestamp(epochMillis: Long): String {
    if (epochMillis <= 0L) return "—"
    val formatter = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("tr-TR"))
    return formatter.format(Date(epochMillis))
}

private fun muscleGroupLabelTr(group: String): String = when (group) {
    MuscleGroups.CHEST -> "Göğüs"
    MuscleGroups.BACK -> "Sırt"
    MuscleGroups.SHOULDERS -> "Omuz"
    MuscleGroups.ARMS -> "Kol"
    MuscleGroups.LEGS -> "Bacak"
    MuscleGroups.CORE -> "Karın"
    else -> "Diğer"
}


@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Kas Haritası — Boş Durum")
@Composable
private fun MuscleMapScreenPreview() {
    FatigueLabTheme {
        MuscleMapScreen(
            state = MuscleMapUiState(isLoading = false),
            onSelectView = {},
            onSelectColorMode = {},
            onSelectRegion = {},
        )
    }
}

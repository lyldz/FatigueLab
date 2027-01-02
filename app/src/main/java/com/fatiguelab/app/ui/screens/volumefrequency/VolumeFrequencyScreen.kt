package com.fatiguelab.app.ui.screens.volumefrequency

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.engine.FrequencyStatus
import com.fatiguelab.app.domain.engine.PplCategory
import com.fatiguelab.app.domain.engine.VolumeStatus
import com.fatiguelab.app.domain.strength.MuscleVolumeRow
import com.fatiguelab.app.domain.strength.PplSlice
import com.fatiguelab.app.domain.strength.VolumeFrequencyPresenter
import com.fatiguelab.app.domain.strength.VolumeFrequencySummary
import com.fatiguelab.app.domain.strength.VolumeWindow
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.components.ThresholdBar
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainer
import com.fatiguelab.app.ui.theme.ThermalAmber
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Hacim & Frekans ekranının üretim girişi. */
@Composable
fun VolumeFrequencyRoute(
    viewModel: VolumeFrequencyViewModel = viewModel(
        factory = VolumeFrequencyViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    VolumeFrequencyScreen(
        state = state,
        onSelectWindow = viewModel::selectWindow,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun VolumeFrequencyScreen(
    state: VolumeFrequencyUiState,
    onSelectWindow: (VolumeWindow) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "volume-header") {
            ScreenHeader(
                title = stringResource(R.string.volume_title),
                subtitle = stringResource(R.string.volume_subtitle),
            )
        }
        if (state.errorMessage != null) {
            item(key = "volume-error") {
                InfoBanner(
                    message = state.errorMessage,
                    isError = true,
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRefresh,
                )
            }
        }
        item(key = "volume-window") {
            SelectorChips(
                label = stringResource(R.string.volume_window_label),
                options = VolumeWindow.entries.map { it to it.labelTr },
                selected = state.selectedWindow,
                onSelect = onSelectWindow,
            )
        }
        val summary = state.summary
        when {
            state.isLoading && summary == null -> item(key = "volume-loading") {
                LoadingState(message = stringResource(R.string.common_loading))
            }

            summary == null -> item(key = "volume-fatal") {
                ErrorStateCard(
                    message = state.errorMessage ?: stringResource(R.string.common_error),
                    onRetry = onRefresh,
                )
            }

            else -> {
                item(key = "volume-metrics") {
                    VolumeSummaryCards(summary = summary)
                }
                if (!summary.hasData) {
                    item(key = "volume-empty") {
                        EmptyStateCard(
                            title = stringResource(R.string.volume_empty_title),
                            message = stringResource(R.string.volume_empty_desc),
                            actionLabel = stringResource(R.string.common_refresh),
                            onAction = onRefresh,
                        )
                    }
                } else {
                    item(key = "volume-muscles-title") {
                        SectionTitle(text = stringResource(R.string.volume_muscle_section))
                    }
                    items(
                        items = summary.muscles,
                        key = { "volume-muscle-${it.muscleGroup}" },
                    ) { row ->
                        MuscleVolumeCard(row = row, summary = summary)
                    }
                    item(key = "volume-ppl-title") {
                        SectionTitle(text = stringResource(R.string.volume_ppl_section))
                    }
                    item(key = "volume-ppl-card") {
                        PplBalanceCard(summary = summary)
                    }
                    item(key = "volume-note") {
                        Text(
                            text = stringResource(R.string.volume_threshold_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = TitaniumGray,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeSummaryCards(summary: VolumeFrequencySummary) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.volume_metric_sets),
                value = summary.workingSetCount.toString(),
                caption = summary.window.labelTr,
                modifier = Modifier.weight(1f),
            )
            MetricCard(
                label = stringResource(R.string.volume_metric_sessions),
                value = summary.sessionCount.toString(),
                caption = stringResource(R.string.volume_metric_active_days) +
                    ": ${summary.activeDays}",
                modifier = Modifier.weight(1f),
                accentColor = WarmGold,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.volume_metric_thresholds),
                value = stringResource(
                    R.string.volume_mev_mrv_format,
                    summary.mev,
                    summary.mrv,
                ),
                caption = stringResource(R.string.volume_metric_sets) + "/hafta",
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
            MetricCard(
                label = stringResource(R.string.volume_metric_active_days),
                value = summary.activeDays.toString(),
                caption = summary.window.labelTr,
                modifier = Modifier.weight(1f),
                accentColor = AdaptationGreen,
            )
        }
    }
}

@Composable
private fun MuscleVolumeCard(
    row: MuscleVolumeRow,
    summary: VolumeFrequencySummary,
) {
    val accent = when (row.status) {
        VolumeStatus.BELOW_MEV -> ThermalAmber
        VolumeStatus.OPTIMAL -> AdaptationGreen
        VolumeStatus.ABOVE_MRV -> PeakCrimson
    }
    LabCard(accentColor = accent) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.displayNameTr,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                Text(
                    text = stringResource(
                        R.string.volume_weekly_sets_format,
                        UiFormat.number(row.weeklySets, 1),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }
            StatusBadge(
                text = row.statusLabelTr,
                color = accent,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        ThresholdBar(
            valueFraction = row.valueFraction,
            mevFraction = row.mevFraction,
            mrvFraction = row.mrvFraction,
            color = accent,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.volume_mev_mrv_legend, summary.mev, summary.mrv),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    R.string.volume_frequency_format,
                    UiFormat.number(row.weeklyFrequency, 1),
                    row.frequencyStatusLabelTr,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = frequencyColor(row.frequencyStatus),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${row.frequencyDays} ${stringResource(R.string.volume_metric_active_days).lowercase()} • " +
                "${UiFormat.number(row.totalSets, 1)} ${stringResource(R.string.volume_metric_sets).lowercase()}",
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
    }
}

@Composable
private fun PplBalanceCard(summary: VolumeFrequencySummary) {
    val slices = summary.ppl.filter { it.sets > 0.0 }
    LabCard {
        SectionTitle(text = stringResource(R.string.volume_ppl_section))
        Spacer(modifier = Modifier.height(10.dp))
        if (slices.isEmpty()) {
            Text(
                text = stringResource(R.string.volume_ppl_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
            return@LabCard
        }
        PplStackedBar(slices = slices)
        Spacer(modifier = Modifier.height(12.dp))
        for (slice in slices) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(pplColor(slice.category)),
                )
                Text(
                    text = slice.labelTr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = IceWhite,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.volume_ppl_row_format,
                        UiFormat.number(slice.sets, 1),
                        "%${UiFormat.number(slice.percent, 1)}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(2f),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${UiFormat.number(summary.ppl.sumOf { it.sets }, 1)} " +
                stringResource(R.string.volume_metric_sets).lowercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
    }
}

@Composable
private fun PplStackedBar(slices: List<PplSlice>) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .clip(RoundedCornerShape(8.dp)),
    ) {
        drawRect(color = SlateContainer)
        var left = 0f
        for (slice in slices) {
            val width = size.width * slice.fraction.coerceIn(0f, 1f)
            if (width <= 0f) continue
            drawRect(
                color = pplColor(slice.category),
                topLeft = androidx.compose.ui.geometry.Offset(left, 0f),
                size = androidx.compose.ui.geometry.Size(width, size.height),
            )
            left += width
        }
    }
}

@Composable
private fun StatusBadge(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

private fun frequencyColor(status: FrequencyStatus): Color = when (status) {
    FrequencyStatus.LOW -> ThermalAmber
    FrequencyStatus.MAINTENANCE -> RecoveryCyan
    FrequencyStatus.OPTIMAL -> AdaptationGreen
}

private fun pplColor(category: PplCategory): Color = when (category) {
    PplCategory.PUSH -> RecoveryCyan
    PplCategory.PULL -> WarmGold
    PplCategory.LEGS -> AdaptationGreen
    PplCategory.CORE -> ThermalAmber
    PplCategory.OTHER -> TitaniumGray
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Hacim & Frekans")
@Composable
private fun VolumeFrequencyScreenPreview() {
    val now = 1_800_000_000_000L
    val summary = VolumeFrequencyPresenter().build(
        sessions = emptyList(),
        nowEpochMillis = now,
        window = VolumeWindow.DAYS_28,
    )
    FatigueLabTheme {
        VolumeFrequencyScreen(
            state = VolumeFrequencyUiState(isLoading = false, summary = summary),
            onSelectWindow = {},
            onRefresh = {},
        )
    }
}

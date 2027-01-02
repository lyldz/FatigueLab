package com.fatiguelab.app.ui.screens.strengthprogress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.strength.ExerciseSelectorItem
import com.fatiguelab.app.domain.strength.StrengthMetric
import com.fatiguelab.app.domain.strength.StrengthProgressEngine
import com.fatiguelab.app.domain.strength.StrengthProgressPoint
import com.fatiguelab.app.domain.strength.StrengthProgressSeries
import com.fatiguelab.app.ui.components.ChoiceChip
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LineAreaChart
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Kuvvet Gelişimi ekranının üretim girişi. */
@Composable
fun StrengthProgressRoute(
    viewModel: StrengthProgressViewModel = viewModel(
        factory = StrengthProgressViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    StrengthProgressScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSelectExercise = viewModel::selectExercise,
        onSelectMetric = viewModel::selectMetric,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun StrengthProgressScreen(
    state: StrengthProgressUiState,
    onQueryChange: (String) -> Unit,
    onSelectExercise: (String) -> Unit,
    onSelectMetric: (StrengthMetric) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "sp-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    ScreenHeader(
                        title = stringResource(R.string.sp_title),
                        subtitle = stringResource(R.string.sp_subtitle),
                    )
                }
                Text(
                    text = stringResource(R.string.common_refresh),
                    style = MaterialTheme.typography.labelMedium,
                    color = RecoveryCyan,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRefresh)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
        if (state.errorMessage != null) {
            item(key = "sp-error") {
                InfoBanner(
                    message = state.errorMessage,
                    isError = true,
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRefresh,
                )
            }
        }
        if (state.isLoading && state.selector.isEmpty()) {
            item(key = "sp-loading") {
                LoadingState(message = stringResource(R.string.common_loading))
            }
        } else if (state.selector.isEmpty()) {
            item(key = "sp-empty") {
                EmptyStateCard(
                    title = stringResource(R.string.sp_no_data_title),
                    message = stringResource(R.string.sp_no_data_desc),
                    actionLabel = stringResource(R.string.common_refresh),
                    onAction = onRefresh,
                )
            }
        } else {
            item(key = "sp-search") {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.sp_exercise_search_label)) },
                    placeholder = { Text(text = stringResource(R.string.sp_exercise_search_placeholder)) },
                )
            }
            item(key = "sp-selector") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.sp_exercise_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = TitaniumGray,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.sp_selector_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = TitaniumGray,
                        )
                    }
                    if (state.filteredSelector.isEmpty()) {
                        Text(
                            text = stringResource(R.string.sp_selector_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = TitaniumGray,
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                items = state.filteredSelector,
                                key = { "sp-selector-${it.exerciseKey}" },
                            ) { item ->
                                ChoiceChip(
                                    text = item.nameTr,
                                    selected = item.exerciseKey == state.selectedExerciseKey,
                                    onClick = { onSelectExercise(item.exerciseKey) },
                                )
                            }
                        }
                    }
                }
            }
            state.selectedExercise?.let { selected ->
                item(key = "sp-selected") {
                    SelectedExerciseHeader(item = selected)
                }
            }
            item(key = "sp-metrics") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.sp_metric_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = TitaniumGray,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (metric in StrengthMetric.entries) {
                            ChoiceChip(
                                text = metric.labelTr,
                                selected = state.selectedMetric == metric,
                                onClick = { onSelectMetric(metric) },
                            )
                        }
                    }
                }
            }
            val series = state.series
            if (series == null || !series.hasData) {
                item(key = "sp-no-series") {
                    LabCard {
                        Text(
                            text = stringResource(R.string.sp_chart_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TitaniumGray,
                        )
                    }
                }
            } else {
                item(key = "sp-chart") {
                    StrengthProgressChartCard(series = series)
                }
                item(key = "sp-summary") {
                    StrengthProgressSummaryCards(series = series)
                }
                item(key = "sp-points-title") {
                    SectionTitle(text = stringResource(R.string.sp_points_title))
                }
                items(
                    items = series.points.reversed().take(MAX_RECENT_POINTS),
                    key = { "sp-point-${it.sessionId}-${it.dateEpochMillis}" },
                ) { point ->
                    StrengthProgressPointRow(point = point, metric = series.metric)
                }
            }
        }
    }
}

@Composable
private fun SelectedExerciseHeader(item: ExerciseSelectorItem) {
    LabCard(accentColor = RecoveryCyan) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.nameTr,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.nameEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${item.muscleGroupTr} • ${item.sessionCount} ${stringResource(R.string.volume_metric_sessions).lowercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = RecoveryCyan,
            )
        }
    }
}

@Composable
private fun StrengthProgressChartCard(series: StrengthProgressSeries) {
    LabCard {
        SectionTitle(
            text = stringResource(R.string.sp_chart_title, series.metric.labelTr),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = UiFormat.dateShort(series.points.first().dateEpochMillis),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = UiFormat.dateShort(series.points.last().dateEpochMillis),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LineAreaChart(
            values = series.points.map { it.value },
            lineColor = RecoveryCyan,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatMetricValue(series.minValue, series.metric),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatMetricValue(series.maxValue, series.metric),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
            )
        }
    }
}

@Composable
private fun StrengthProgressSummaryCards(series: StrengthProgressSeries) {
    val delta = series.delta
    val deltaColor = when {
        delta == null -> TitaniumGray
        delta > 0.0001 -> AdaptationGreen
        delta < -0.0001 -> PeakCrimson
        else -> WarmGold
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.sp_summary_min),
                value = formatMetricValue(series.minValue, series.metric),
                modifier = Modifier.weight(1f),
            )
            MetricCard(
                label = stringResource(R.string.sp_summary_max),
                value = formatMetricValue(series.maxValue, series.metric),
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.sp_summary_current),
                value = formatMetricValue(series.currentValue, series.metric),
                caption = series.points.lastOrNull()?.let {
                    UiFormat.dateLong(it.dateEpochMillis)
                },
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
            MetricCard(
                label = stringResource(R.string.sp_summary_delta),
                value = formatDelta(delta, series.metric),
                caption = series.deltaPercent?.let { percent ->
                    "${UiFormat.signedPercent(percent)} • ${stringResource(R.string.sp_delta_caption)}"
                } ?: stringResource(R.string.sp_delta_caption),
                modifier = Modifier.weight(1f),
                accentColor = deltaColor,
            )
        }
    }
}

@Composable
private fun StrengthProgressPointRow(
    point: StrengthProgressPoint,
    metric: StrengthMetric,
) {
    LabCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = UiFormat.dateLong(point.dateEpochMillis),
                    style = MaterialTheme.typography.titleSmall,
                    color = IceWhite,
                )
                Text(
                    text = stringResource(R.string.sp_point_format, metric.labelTr, point.setCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }
            Text(
                text = formatMetricValue(point.value, metric),
                style = MaterialTheme.typography.titleMedium,
                color = RecoveryCyan,
            )
        }
    }
}

@Composable
private fun formatMetricValue(value: Double?, metric: StrengthMetric): String {
    if (value == null || !value.isFinite()) return "–"
    return when (metric) {
        StrengthMetric.E1RM,
        StrengthMetric.MAX_WEIGHT,
        StrengthMetric.VOLUME
        -> UiFormat.kg(value)

        StrengthMetric.REPS -> stringResource(R.string.sp_point_value_reps, value.toInt())
        StrengthMetric.RPE -> stringResource(R.string.sp_point_value_rpe, UiFormat.number(value, 1))
    }
}

@Composable
private fun formatDelta(delta: Double?, metric: StrengthMetric): String {
    if (delta == null || !delta.isFinite()) return "–"
    return when (metric) {
        StrengthMetric.E1RM,
        StrengthMetric.MAX_WEIGHT,
        StrengthMetric.VOLUME
        -> UiFormat.signedKg(delta)

        StrengthMetric.REPS -> UiFormat.signedNumber(delta)
        StrengthMetric.RPE -> UiFormat.signedNumber(delta)
    }
}

private const val MAX_RECENT_POINTS = 12

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Kuvvet Gelişimi")
@Composable
private fun StrengthProgressScreenPreview() {
    val now = 1_800_000_000_000L
    val engine = StrengthProgressEngine()
    val selector = engine.buildSelector(emptyList())
    FatigueLabTheme {
        StrengthProgressScreen(
            state = StrengthProgressUiState(
                isLoading = false,
                selector = selector,
                filteredSelector = selector,
            ),
            onQueryChange = {},
            onSelectExercise = {},
            onSelectMetric = {},
            onRefresh = {},
        )
    }
}

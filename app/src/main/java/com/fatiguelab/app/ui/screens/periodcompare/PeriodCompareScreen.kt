package com.fatiguelab.app.ui.screens.periodcompare

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.analytics.PeriodQuickSelect
import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.MetricComparison
import com.fatiguelab.app.domain.engine.PeriodComparison
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LabDivider
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.util.UiFormat
import kotlin.math.roundToInt

/** Dönem vs Dönem ekranının üretim girişi. */
@Composable
fun PeriodCompareRoute(
    viewModel: PeriodCompareViewModel = viewModel(
        factory = PeriodCompareViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PeriodCompareScreen(
        state = state,
        onSelectQuick = viewModel::selectQuick,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun PeriodCompareScreen(
    state: PeriodCompareUiState,
    onSelectQuick: (PeriodQuickSelect) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader(
            title = stringResource(R.string.period_title),
            subtitle = stringResource(R.string.period_subtitle),
        )
        if (state.errorMessage != null) {
            InfoBanner(
                message = state.errorMessage,
                isError = true,
                actionLabel = stringResource(R.string.common_retry),
                onAction = onRefresh,
            )
        }
        SelectorChips(
            label = stringResource(R.string.period_quick_label),
            options = PeriodQuickSelect.entries.map { it to it.labelTr },
            selected = state.selectedQuick,
            onSelect = onSelectQuick,
        )
        Text(
            text = stringResource(R.string.period_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        val comparison = state.comparison
        when {
            state.isLoading && comparison == null -> LoadingState(
                message = stringResource(R.string.common_loading),
            )

            comparison == null -> ErrorStateCard(
                message = state.errorMessage ?: stringResource(R.string.common_error),
                onRetry = onRefresh,
            )

            else -> PeriodComparisonContent(comparison = comparison, onRefresh = onRefresh)
        }
    }
}

@Composable
private fun PeriodComparisonContent(
    comparison: PeriodComparison,
    onRefresh: () -> Unit,
) {
    val hasAnyData = comparison.current.sessionCount > 0 || comparison.previous.sessionCount > 0
    if (!hasAnyData) {
        EmptyStateCard(
            title = stringResource(R.string.period_title),
            message = stringResource(R.string.period_empty),
            actionLabel = stringResource(R.string.common_refresh),
            onAction = onRefresh,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PeriodRangeCard(
            title = stringResource(R.string.period_current),
            range = comparison.currentRange,
            sessionCount = comparison.current.sessionCount,
            accent = true,
            modifier = Modifier.weight(1f),
        )
        PeriodRangeCard(
            title = stringResource(R.string.period_previous),
            range = comparison.previousRange,
            sessionCount = comparison.previous.sessionCount,
            accent = false,
            modifier = Modifier.weight(1f),
        )
    }
    LabCard {
        SectionTitle(text = stringResource(R.string.period_delta))
        Spacer(modifier = Modifier.height(8.dp))
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_volume),
            current = UiFormat.number(comparison.current.totalVolumeKg, 0),
            previous = UiFormat.number(comparison.previous.totalVolumeKg, 0),
            delta = UiFormat.signedNumber(comparison.volume.delta),
            percent = comparison.volume.percent,
            unit = "kg",
        )
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_sets),
            current = comparison.current.workingSetCount.toString(),
            previous = comparison.previous.workingSetCount.toString(),
            delta = UiFormat.signedInt(comparison.sets.delta.roundToInt()),
            percent = comparison.sets.percent,
        )
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_sessions),
            current = comparison.current.sessionCount.toString(),
            previous = comparison.previous.sessionCount.toString(),
            delta = UiFormat.signedInt(comparison.sessions.delta.roundToInt()),
            percent = comparison.sessions.percent,
        )
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_effort),
            current = comparison.current.totalEffortScore.toString(),
            previous = comparison.previous.totalEffortScore.toString(),
            delta = UiFormat.signedInt(comparison.effort.delta.roundToInt()),
            percent = comparison.effort.percent,
        )
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_active_days),
            current = comparison.current.activeDays.toString(),
            previous = comparison.previous.activeDays.toString(),
            delta = UiFormat.signedInt(comparison.activeDays.delta.roundToInt()),
            percent = comparison.activeDays.percent,
        )
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_reps),
            current = comparison.current.totalReps.toString(),
            previous = comparison.previous.totalReps.toString(),
            delta = UiFormat.signedInt(comparison.reps.delta.roundToInt()),
            percent = comparison.reps.percent,
        )
        ComparisonMetricBlock(
            label = stringResource(R.string.period_metric_effort_load),
            current = comparison.current.totalEffortLoad.toString(),
            previous = comparison.previous.totalEffortLoad.toString(),
            delta = UiFormat.signedInt(comparison.effortLoad.delta.roundToInt()),
            percent = comparison.effortLoad.percent,
            unit = "AU",
        )
    }
}

@Composable
private fun PeriodRangeCard(
    title: String,
    range: DateRange,
    sessionCount: Int,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    LabCard(modifier = modifier, accentColor = if (accent) RecoveryCyan else null) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = if (accent) RecoveryCyan else TitaniumGray,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.period_range_format,
                UiFormat.dateShort(range.startEpochMillis),
                UiFormat.dateShort(range.endEpochMillis),
            ),
            style = MaterialTheme.typography.titleSmall,
            color = IceWhite,
        )
        Text(
            text = stringResource(R.string.period_sessions_count, sessionCount),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

@Composable
private fun ComparisonMetricBlock(
    label: String,
    current: String,
    previous: String,
    delta: String,
    percent: Double,
    unit: String? = null,
) {
    val deltaColor = when {
        percent > 0.05 -> AdaptationGreen
        percent < -0.05 -> PeakCrimson
        else -> TitaniumGray
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TitaniumGray,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (unit != null) "$current $unit" else current,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                Text(
                    text = "önceki: ${if (unit != null) "$previous $unit" else previous}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (unit != null) "$delta $unit" else delta,
                    style = MaterialTheme.typography.titleSmall,
                    color = deltaColor,
                )
                Text(
                    text = UiFormat.signedPercent(percent),
                    style = MaterialTheme.typography.labelMedium,
                    color = deltaColor,
                )
            }
        }
        LabDivider()
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Dönem vs Dönem")
@Composable
private fun PeriodCompareScreenPreview() {
    val now = 1_800_000_000_000L
    val day = 86_400_000L
    fun metric(current: Double, previous: Double) = MetricComparison(
        current = current,
        previous = previous,
        delta = current - previous,
        percent = if (previous > 0) (current - previous) / previous * 100 else if (current > 0) 100.0 else 0.0,
    )
    val metrics = com.fatiguelab.app.domain.engine.PeriodMetrics(
        sessionCount = 8,
        workingSetCount = 120,
        totalReps = 900,
        totalVolumeKg = 18_450.0,
        activeDays = 8,
        totalEffortScore = 680,
        totalEffortLoad = 420,
        averageIntensityCr10 = 8.5,
    )
    val previousMetrics = metrics.copy(
        sessionCount = 6,
        workingSetCount = 96,
        totalReps = 720,
        totalVolumeKg = 15_000.0,
        activeDays = 6,
        totalEffortScore = 540,
        totalEffortLoad = 330,
    )
    val comparison = PeriodComparison(
        currentRange = DateRange(now - 27 * day, now),
        previousRange = DateRange(now - 55 * day, now - 28 * day),
        current = metrics,
        previous = previousMetrics,
        volume = metric(metrics.totalVolumeKg, previousMetrics.totalVolumeKg),
        sets = metric(120.0, 96.0),
        sessions = metric(8.0, 6.0),
        effort = metric(680.0, 540.0),
        activeDays = metric(8.0, 6.0),
        reps = metric(900.0, 720.0),
        effortLoad = metric(420.0, 330.0),
        averageIntensity = metric(8.5, 8.2),
    )
    FatigueLabTheme {
        PeriodCompareScreen(
            state = PeriodCompareUiState(isLoading = false, comparison = comparison),
            onSelectQuick = {},
            onRefresh = {},
        )
    }
}

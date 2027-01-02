package com.fatiguelab.app.ui.screens.trainingload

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
import com.fatiguelab.app.domain.analytics.LoadDayPoint
import com.fatiguelab.app.domain.analytics.LoadWeekPoint
import com.fatiguelab.app.domain.analytics.SessionLoadItem
import com.fatiguelab.app.domain.analytics.TrainingLoadSummary
import com.fatiguelab.app.domain.analytics.TrainingLoadWindow
import com.fatiguelab.app.ui.components.BarChart
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Antrenman Yükü ekranının üretim girişi. */
@Composable
fun TrainingLoadRoute(
    viewModel: TrainingLoadViewModel = viewModel(
        factory = TrainingLoadViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TrainingLoadScreen(
        state = state,
        onSelectWindow = viewModel::selectWindow,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun TrainingLoadScreen(
    state: TrainingLoadUiState,
    onSelectWindow: (TrainingLoadWindow) -> Unit,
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
            title = stringResource(R.string.training_load_title),
            subtitle = stringResource(R.string.training_load_subtitle),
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
            label = stringResource(R.string.training_load_window_label),
            options = TrainingLoadWindow.entries.map { it to it.labelTr },
            selected = state.selectedWindow,
            onSelect = onSelectWindow,
        )
        val summary = state.summary
        when {
            state.isLoading && summary == null -> LoadingState(
                message = stringResource(R.string.common_loading),
            )

            summary == null -> ErrorStateCard(
                message = state.errorMessage ?: stringResource(R.string.common_error),
                onRetry = onRefresh,
            )

            else -> {
                TrainingLoadSummaryCards(summary)
                if (!summary.hasData) {
                    EmptyStateCard(
                        title = stringResource(R.string.training_load_empty_title),
                        message = stringResource(R.string.training_load_empty_desc),
                        actionLabel = stringResource(R.string.common_refresh),
                        onAction = onRefresh,
                    )
                } else {
                    TrainingLoadChart(summary)
                    TrainingLoadSessionList(summary.sessions)
                }
            }
        }
    }
}

@Composable
private fun TrainingLoadSummaryCards(summary: TrainingLoadSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.training_load_total),
                value = "${summary.totalLoad} AU",
                caption = "${UiFormat.number(summary.totalMinutes, 0)} ${
                    stringResource(R.string.common_min)
                }",
                modifier = Modifier.weight(1f),
                accentColor = WarmGold,
            )
            MetricCard(
                label = stringResource(R.string.training_load_weekly_avg),
                value = "${UiFormat.number(summary.averageWeeklyLoad, 0)} AU",
                caption = summary.window.labelTr,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.training_load_daily_avg),
                value = "${UiFormat.number(summary.averageDailyLoad, 1)} AU",
                modifier = Modifier.weight(1f),
            )
            MetricCard(
                label = stringResource(R.string.training_load_avg_intensity),
                value = "${UiFormat.cr10(summary.averageIntensityCr10)} / 10",
                caption = "${summary.sessionCount} ${stringResource(R.string.training_load_sessions)}",
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
        }
    }
}

@Composable
private fun TrainingLoadChart(summary: TrainingLoadSummary) {
    val useDaily = summary.window == TrainingLoadWindow.DAYS_7
    LabCard {
        SectionTitle(
            text = stringResource(
                if (useDaily) R.string.training_load_chart_daily
                else R.string.training_load_chart_weekly,
            ),
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (useDaily) {
            BarChart(
                values = summary.daily.map { it.load.toFloat() },
                labels = summary.daily.map { UiFormat.dateShortUtc(it.dateEpochMillis) },
                barColor = RecoveryCyan,
            )
        } else {
            BarChart(
                values = summary.weekly.map { it.load.toFloat() },
                labels = summary.weekly.mapIndexed { index, _ -> "H${index + 1}" },
                barColor = RecoveryCyan,
            )
        }
    }
}

@Composable
private fun TrainingLoadSessionList(items: List<SessionLoadItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(text = stringResource(R.string.training_load_recent_title))
        items.take(MAX_SESSIONS).forEach { item ->
            LabCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = UiFormat.dateLong(item.dateEpochMillis),
                            style = MaterialTheme.typography.titleSmall,
                            color = IceWhite,
                        )
                        Text(
                            text = stringResource(
                                R.string.training_load_session_format,
                                (item.minutes ?: 0.0).toInt(),
                                UiFormat.cr10(item.intensityCr10),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TitaniumGray,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.training_load_load_format, item.load),
                            style = MaterialTheme.typography.titleMedium,
                            color = RecoveryCyan,
                        )
                        Text(
                            text = "CR-10 ${UiFormat.cr10(item.intensityCr10)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TitaniumGray,
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_SESSIONS = 12

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Antrenman Yükü")
@Composable
private fun TrainingLoadScreenPreview() {
    val now = 1_800_000_000_000L
    val summary = TrainingLoadSummary(
        window = TrainingLoadWindow.DAYS_28,
        range = com.fatiguelab.app.domain.engine.DateRange(now - 27 * 86_400_000L, now),
        sessionCount = 8,
        totalLoad = 1840,
        totalMinutes = 420.0,
        averageIntensityCr10 = 8.4,
        averageLoadPerSession = 230.0,
        averageDailyLoad = 65.7,
        averageWeeklyLoad = 460.0,
        daily = List(28) { index ->
            LoadDayPoint(index.toLong(), now - (27 - index) * 86_400_000L, if (index % 4 == 0) 240 else 0, 30.0, 1, 8.4)
        },
        weekly = List(4) { index ->
            LoadWeekPoint(now - index * 7 * 86_400_000L, now, "H${index + 1}", 460, 105.0, 2)
        },
        sessions = emptyList(),
        hasData = true,
    )
    FatigueLabTheme {
        TrainingLoadScreen(
            state = TrainingLoadUiState(isLoading = false, summary = summary),
            onSelectWindow = {},
            onRefresh = {},
        )
    }
}

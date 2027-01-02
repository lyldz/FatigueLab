package com.fatiguelab.app.ui.screens.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.analytics.CalendarDayCell
import com.fatiguelab.app.domain.analytics.FatiguedMuscleSummary
import com.fatiguelab.app.domain.analytics.OverviewBar
import com.fatiguelab.app.domain.analytics.OverviewEngine
import com.fatiguelab.app.domain.analytics.OverviewSummary
import com.fatiguelab.app.domain.analytics.OverviewWindow
import com.fatiguelab.app.ui.components.BarChart
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainer
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.fatigueHeatColor
import com.fatiguelab.app.ui.util.UiFormat

/** Genel Bakış ekranının üretim girişi. */
@Composable
fun OverviewRoute(
    onOpenMuscleMap: () -> Unit,
    viewModel: OverviewViewModel = viewModel(
        factory = OverviewViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OverviewScreen(
        state = state,
        onSelectWindow = viewModel::selectWindow,
        onRefresh = viewModel::refresh,
        onOpenMuscleMap = onOpenMuscleMap,
        modifier = modifier,
    )
}

@Composable
fun OverviewScreen(
    state: OverviewUiState,
    onSelectWindow: (OverviewWindow) -> Unit,
    onRefresh: () -> Unit,
    onOpenMuscleMap: () -> Unit,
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                ScreenHeader(
                    title = stringResource(R.string.overview_title),
                    subtitle = stringResource(R.string.overview_subtitle),
                )
            }
            TextButton(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
            ) {
                if (state.isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.width(16.dp).height(16.dp),
                        strokeWidth = 2.dp,
                        color = RecoveryCyan,
                    )
                } else {
                    Text(text = stringResource(R.string.common_refresh), color = RecoveryCyan)
                }
            }
        }

        if (state.errorMessage != null) {
            InfoBanner(
                message = state.errorMessage,
                isError = true,
                actionLabel = stringResource(R.string.common_retry),
                onAction = onRefresh,
            )
        }
        if (state.infoMessage != null) {
            InfoBanner(message = state.infoMessage)
        }

        SelectorChips(
            label = stringResource(R.string.overview_window_label),
            options = OverviewWindow.entries.map { it to it.labelTr },
            selected = state.selectedWindow,
            onSelect = onSelectWindow,
        )

        val summary = state.summary
        if (state.isLoading && summary == null) {
            LoadingState(message = stringResource(R.string.common_loading))
        } else if (summary != null) {
            val syncText = when {
                state.lastSyncEpochMillis > 0L && state.isDemoMode ->
                    "${stringResource(R.string.overview_demo_badge)} • ${
                        stringResource(
                            R.string.overview_last_sync,
                            UiFormat.dateTimeShort(state.lastSyncEpochMillis),
                        )
                    }"

                state.lastSyncEpochMillis > 0L ->
                    stringResource(
                        R.string.overview_last_sync,
                        UiFormat.dateTimeShort(state.lastSyncEpochMillis),
                    )

                state.isDemoMode -> stringResource(R.string.overview_demo_badge)
                else -> null
            }
            if (syncText != null) {
                Text(
                    text = syncText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TitaniumGray,
                )
            }

            OverviewMetrics(summary = summary)

            if (!summary.hasData) {
                EmptyStateCard(
                    title = stringResource(R.string.overview_empty_title),
                    message = stringResource(R.string.overview_empty_desc),
                    actionLabel = stringResource(R.string.common_refresh),
                    onAction = onRefresh,
                )
            }

            OverviewVolumeChart(summary = summary)
            OverviewCalendarStrip(cells = summary.calendarStrip)
            OverviewFatigueSection(
                muscles = summary.mostFatigued,
                onOpenMuscleMap = onOpenMuscleMap,
            )
        } else {
            ErrorStateCard(
                message = state.errorMessage ?: stringResource(R.string.common_error),
                onRetry = onRefresh,
            )
        }
    }
}

@Composable
private fun OverviewMetrics(summary: OverviewSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.overview_card_active_days),
                value = summary.activeDays.toString(),
                caption = summary.window.labelTr,
                modifier = Modifier.weight(1f),
            )
            MetricCard(
                label = stringResource(R.string.overview_card_volume),
                value = "${UiFormat.number(summary.totalVolumeKg, 0)} kg",
                caption = "${summary.totalSessions} ${stringResource(R.string.overview_card_sessions).lowercase()}",
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.overview_card_sets),
                value = summary.totalWorkingSets.toString(),
                caption = stringResource(R.string.overview_card_sessions),
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
            MetricCard(
                label = stringResource(R.string.overview_card_effort),
                value = summary.totalEffortScore.toString(),
                caption = "${stringResource(R.string.overview_card_avg_intensity)} ${
                    UiFormat.cr10(summary.averageEffortCr10)
                }",
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.overview_card_avg_intensity),
                value = "${UiFormat.cr10(summary.averageEffortCr10)} / 10",
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
            MetricCard(
                label = stringResource(R.string.overview_card_effort_load),
                value = "${summary.totalEffortLoad} AU",
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
        }
    }
}

@Composable
private fun OverviewVolumeChart(summary: OverviewSummary) {
    val isDaily = summary.window == OverviewWindow.DAYS_7
    LabCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(
                text = stringResource(R.string.overview_chart_title),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (isDaily) R.string.overview_chart_daily else R.string.overview_chart_weekly,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        BarChart(
            values = summary.bars.map { it.volumeKg.toFloat() },
            labels = summary.bars.mapIndexed { index, bar ->
                if (isDaily) UiFormat.dateShortUtc(bar.startEpochMillis) else "H${index + 1}"
            },
        )
    }
}

@Composable
private fun OverviewCalendarStrip(cells: List<CalendarDayCell>) {
    LabCard {
        SectionTitle(text = stringResource(R.string.overview_calendar_title))
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(cells, key = { it.dayIndex }) { cell ->
                CalendarCellView(cell)
            }
        }
    }
}

@Composable
private fun CalendarCellView(cell: CalendarDayCell) {
    val background = if (cell.active) RecoveryCyan.copy(alpha = 0.16f) else DeepSlateSurface
    val border = if (cell.active) RecoveryCyan.copy(alpha = 0.65f) else LabGridBorder
    Column(
        modifier = Modifier
            .width(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = UiFormat.weekdayShortUtc(cell.dateEpochMillis),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            color = if (cell.active) RecoveryCyan else TitaniumGray,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        Text(
            text = UiFormat.dayOfMonthUtc(cell.dateEpochMillis),
            style = MaterialTheme.typography.titleSmall,
            color = if (cell.active) IceWhite else TitaniumGray,
            fontWeight = FontWeight.SemiBold,
        )
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(if (cell.active) RecoveryCyan else Color.Transparent),
        )
    }
}

@Composable
private fun OverviewFatigueSection(
    muscles: List<FatiguedMuscleSummary>,
    onOpenMuscleMap: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(
                text = stringResource(R.string.overview_fatigue_title),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenMuscleMap) {
                Text(
                    text = stringResource(R.string.overview_open_muscle_map),
                    color = RecoveryCyan,
                )
            }
        }
        if (muscles.isEmpty()) {
            LabCard {
                Text(
                    text = stringResource(R.string.overview_fatigue_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TitaniumGray,
                )
            }
        } else {
            for (muscle in muscles) {
                FatiguedMuscleRow(muscle = muscle, onClick = onOpenMuscleMap)
            }
        }
    }
}

@Composable
private fun FatiguedMuscleRow(
    muscle: FatiguedMuscleSummary,
    onClick: () -> Unit,
) {
    val heat = fatigueHeatColor(muscle.fatiguePercent)
    LabCard(
        modifier = Modifier.clickable(onClick = onClick),
        accentColor = heat.copy(alpha = 0.6f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(heat),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = muscle.displayNameTr,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                Text(
                    text = stringResource(
                        R.string.overview_fatigue_recovery,
                        "${UiFormat.number(muscle.recoveryPercent.toDouble(), 0)}%",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.overview_fatigue_percent,
                        "${UiFormat.number(muscle.fatiguePercent.toDouble(), 0)}%",
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = heat,
                )
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(SlateContainer),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((muscle.fatiguePercent / 100f).coerceIn(0.04f, 1f))
                            .background(heat),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Genel Bakış")
@Composable
private fun OverviewScreenPreview() {
    val now = 1_800_000_000_000L
    val bars = List(4) { index ->
        OverviewBar(
            startEpochMillis = now - (3 - index) * 7L * 86_400_000L,
            endEpochMillis = now,
            label = "H${index + 1}",
            volumeKg = 1000.0 * (index + 1),
            workingSets = 10,
            sessionCount = 2,
        )
    }
    val summary = OverviewSummary(
        window = OverviewWindow.DAYS_28,
        range = com.fatiguelab.app.domain.engine.DateRange(now - 27 * 86_400_000L, now),
        activeDays = 8,
        totalVolumeKg = 18450.5,
        totalWorkingSets = 124,
        totalSessions = 8,
        totalEffortScore = 680,
        totalEffortLoad = 420,
        averageEffortCr10 = 8.5,
        bars = bars,
        calendarStrip = List(14) { index ->
            CalendarDayCell(
                dayIndex = index.toLong(),
                dateEpochMillis = now - (13 - index) * 86_400_000L,
                sessionCount = if (index % 3 == 0) 1 else 0,
                workingSets = if (index % 3 == 0) 12 else 0,
                active = index % 3 == 0,
            )
        },
        mostFatigued = listOf(
            FatiguedMuscleSummary("Chest", "Göğüs", 72f, 28f, null),
            FatiguedMuscleSummary("Legs", "Bacaklar", 45f, 55f, null),
        ),
        hasData = true,
    )
    FatigueLabTheme {
        OverviewScreen(
            state = OverviewUiState(
                isLoading = false,
                summary = summary,
                lastSyncEpochMillis = now,
                isDemoMode = true,
            ),
            onSelectWindow = {},
            onRefresh = {},
            onOpenMuscleMap = {},
        )
    }
}

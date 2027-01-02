package com.fatiguelab.app.ui.screens.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.navigation.FatigueLabScreen
import com.fatiguelab.app.domain.strength.ProgressHubPresenter
import com.fatiguelab.app.domain.strength.ProgressHubSummary
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Gelişim sekmesinin üretim girişi. */
@Composable
fun ProgressHubRoute(
    onOpenScreen: (FatigueLabScreen) -> Unit,
    viewModel: ProgressHubViewModel = viewModel(
        factory = ProgressHubViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ProgressHubScreen(
        state = state,
        onOpenScreen = onOpenScreen,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun ProgressHubScreen(
    state: ProgressHubUiState,
    onOpenScreen: (FatigueLabScreen) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = state.summary
    val strengthCardItems = if (summary != null) strengthCards(summary) else emptyList()
    val analysisCardItems = if (summary != null) analysisCards(summary) else emptyList()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hub-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    ScreenHeader(
                        title = stringResource(R.string.progress_title),
                        subtitle = stringResource(R.string.hub_subtitle),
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
            item(key = "hub-error") {
                InfoBanner(
                    message = state.errorMessage,
                    isError = true,
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRefresh,
                )
            }
        }
        when {
            state.isLoading && summary == null -> item(key = "hub-loading") {
                LoadingState(message = stringResource(R.string.common_loading))
            }

            summary == null -> item(key = "hub-fatal") {
                ErrorStateCard(
                    message = state.errorMessage ?: stringResource(R.string.common_error),
                    onRetry = onRefresh,
                )
            }

            else -> {
                item(key = "hub-strength-title") {
                    SectionTitle(text = stringResource(R.string.hub_section_strength))
                }
                items(
                    items = strengthCardItems,
                    key = { "hub-card-${it.screen.route}" },
                ) { card ->
                    ProgressHubCard(
                        card = card,
                        onClick = { onOpenScreen(card.screen) },
                    )
                }
                item(key = "hub-analysis-title") {
                    SectionTitle(text = stringResource(R.string.hub_section_analysis))
                }
                items(
                    items = analysisCardItems,
                    key = { "hub-card-${it.screen.route}" },
                ) { card ->
                    ProgressHubCard(
                        card = card,
                        onClick = { onOpenScreen(card.screen) },
                    )
                }
                if (!summary.hasData) {
                    item(key = "hub-empty") {
                        EmptyStateCard(
                            title = stringResource(R.string.sp_no_data_title),
                            message = stringResource(R.string.sp_no_data_desc),
                            actionLabel = stringResource(R.string.common_refresh),
                            onAction = onRefresh,
                        )
                    }
                }
            }
        }
    }
}

private data class HubCardModel(
    val screen: FatigueLabScreen,
    val title: String,
    val value: String,
    val caption: String,
    val accent: Color,
)

@Composable
private fun strengthCards(summary: ProgressHubSummary): List<HubCardModel> {
    val volume = summary.volume
    val ppl = volume.pplPercentages
    val volumeCaption = if (volume.hasData) {
        stringResource(
            R.string.hub_volume_optimal,
            volume.optimalMuscleCount,
            percentText(ppl["PUSH"] ?: 0.0),
            percentText(ppl["PULL"] ?: 0.0),
            percentText(ppl["LEGS"] ?: 0.0),
        )
    } else {
        stringResource(R.string.hub_volume_empty)
    }
    val records = summary.records
    val recordsCaption = if (records.hasData) {
        stringResource(
            R.string.hub_records_top,
            records.topExerciseNameTr ?: "–",
            UiFormat.kg(records.topE1RmKg ?: 0.0),
        )
    } else {
        stringResource(R.string.hub_records_empty)
    }
    val progress = summary.progress
    val progressCaption = if (progress.hasData && progress.latestSessionDateEpochMillis != null) {
        stringResource(
            R.string.hub_progress_caption,
            UiFormat.dateLong(progress.latestSessionDateEpochMillis),
        )
    } else {
        stringResource(R.string.hub_progress_empty)
    }
    val standards = summary.standards
    val standardsValue: String
    val standardsCaption: String
    if (!standards.profileComplete) {
        standardsValue = stringResource(R.string.hub_standards_missing)
        standardsCaption = stringResource(
            R.string.hub_standards_missing_caption,
            standards.missingFieldLabels.joinToString(", "),
        )
    } else {
        standardsValue = stringResource(
            R.string.hub_standards_summary,
            standards.evaluatedLiftCount,
        )
        standardsCaption = standards.bestLevelLabelTr?.let { level ->
            stringResource(R.string.hub_standards_best, level)
        } ?: stringResource(R.string.hub_standards_no_data)
    }
    return FatigueLabScreen.progressHubStrengthScreens.map { screen ->
        when (screen) {
            FatigueLabScreen.VOLUME_FREQUENCY -> HubCardModel(
                screen = screen,
                title = screen.titleTr,
                value = stringResource(
                    R.string.hub_volume_summary,
                    volume.workingSetCount,
                    volume.activeDays,
                ),
                caption = volumeCaption,
                accent = WarmGold,
            )

            FatigueLabScreen.PERSONAL_RECORDS -> HubCardModel(
                screen = screen,
                title = screen.titleTr,
                value = stringResource(R.string.hub_records_summary, records.exerciseCount),
                caption = recordsCaption,
                accent = WarmGold,
            )

            FatigueLabScreen.STRENGTH_PROGRESS -> HubCardModel(
                screen = screen,
                title = screen.titleTr,
                value = stringResource(
                    R.string.hub_progress_summary,
                    progress.trackedExerciseCount,
                ),
                caption = progressCaption,
                accent = WarmGold,
            )

            else -> HubCardModel(
                screen = screen,
                title = screen.titleTr,
                value = standardsValue,
                caption = standardsCaption,
                accent = WarmGold,
            )
        }
    }
}

@Composable
private fun analysisCards(summary: ProgressHubSummary): List<HubCardModel> {
    val period = summary.period
    val periodCaption = if (period.hasData) {
        stringResource(
            R.string.hub_period_caption,
            UiFormat.signedPercent(period.volumeDeltaPercent),
        )
    } else {
        stringResource(R.string.hub_period_empty)
    }
    val load = summary.load
    val loadCaption = if (load.hasData) {
        stringResource(
            R.string.hub_load_caption,
            UiFormat.number(load.averageWeeklyLoad, 0),
            UiFormat.cr10(load.averageIntensityCr10),
        )
    } else {
        stringResource(R.string.hub_load_empty)
    }
    return FatigueLabScreen.progressHubAnalysisScreens.map { screen ->
        when (screen) {
            FatigueLabScreen.PERIOD_COMPARE -> HubCardModel(
                screen = screen,
                title = screen.titleTr,
                value = stringResource(
                    R.string.hub_period_summary,
                    period.currentSessions,
                    UiFormat.number(period.currentVolumeKg, 0),
                ),
                caption = periodCaption,
                accent = RecoveryCyan,
            )

            else -> HubCardModel(
                screen = screen,
                title = screen.titleTr,
                value = stringResource(R.string.hub_load_summary, load.totalLoad),
                caption = loadCaption,
                accent = RecoveryCyan,
            )
        }
    }
}

@Composable
private fun ProgressHubCard(
    card: HubCardModel,
    onClick: () -> Unit,
) {
    LabCard(
        modifier = Modifier.clickable(onClick = onClick),
        accentColor = card.accent,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.progress_open),
                style = MaterialTheme.typography.labelSmall,
                color = card.accent,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = card.value,
            style = MaterialTheme.typography.titleLarge,
            color = card.accent,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = card.caption,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

private fun percentText(value: Double): String {
    if (!value.isFinite()) return "%0"
    return "%${UiFormat.number(value, 1)}"
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Gelişim")
@Composable
private fun ProgressHubScreenPreview() {
    val summary = ProgressHubPresenter().build(
        sessions = emptyList(),
        nowEpochMillis = 1_800_000_000_000L,
    )
    FatigueLabTheme {
        ProgressHubScreen(
            state = ProgressHubUiState(isLoading = false, summary = summary),
            onOpenScreen = {},
            onRefresh = {},
        )
    }
}

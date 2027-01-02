package com.fatiguelab.app.ui.screens.strengthstandards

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthLevel
import com.fatiguelab.app.domain.strength.StrengthStandardItem
import com.fatiguelab.app.domain.strength.StrengthStandardsData
import com.fatiguelab.app.domain.strength.StrengthStandardsPresenter
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.StandardLevelBar
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.ThermalAmber
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Kuvvet Standartları ekranının üretim girişi. */
@Composable
fun StrengthStandardsRoute(
    onOpenSettings: () -> Unit,
    viewModel: StrengthStandardsViewModel = viewModel(
        factory = StrengthStandardsViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    StrengthStandardsScreen(
        state = state,
        onRefresh = viewModel::refresh,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}

@Composable
fun StrengthStandardsScreen(
    state: StrengthStandardsUiState,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "standards-header") {
            ScreenHeader(
                title = stringResource(R.string.standards_title),
                subtitle = stringResource(R.string.standards_subtitle),
            )
        }
        if (state.errorMessage != null) {
            item(key = "standards-error") {
                InfoBanner(
                    message = state.errorMessage,
                    isError = true,
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRefresh,
                )
            }
        }
        val data = state.data
        when {
            state.isLoading && data == null -> item(key = "standards-loading") {
                LoadingState(message = stringResource(R.string.common_loading))
            }

            data == null -> item(key = "standards-fatal") {
                ErrorStateCard(
                    message = state.errorMessage ?: stringResource(R.string.common_error),
                    onRetry = onRefresh,
                )
            }

            !data.profileCheck.isComplete -> item(key = "standards-profile-missing") {
                val message = if (data.profileCheck.missingFieldLabels.isNotEmpty()) {
                    stringResource(
                        R.string.standards_profile_missing_desc,
                        data.profileCheck.missingFieldLabels.joinToString(", "),
                    )
                } else {
                    stringResource(R.string.standards_profile_missing_desc_generic)
                }
                EmptyStateCard(
                    title = stringResource(R.string.standards_profile_missing_title),
                    message = message,
                    actionLabel = stringResource(R.string.standards_open_settings),
                    onAction = onOpenSettings,
                )
            }

            data.items.isEmpty() -> item(key = "standards-empty-table") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileSummaryCard(data = data)
                    EmptyStateCard(
                        title = stringResource(R.string.standards_empty_title),
                        message = stringResource(R.string.standards_empty_desc),
                        actionLabel = stringResource(R.string.common_retry),
                        onAction = onRefresh,
                    )
                }
            }

            else -> {
                item(key = "standards-profile") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProfileSummaryCard(data = data)
                        if (!data.hasTrainingData) {
                            InfoBanner(message = stringResource(R.string.standards_no_data_info))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.standards_evaluated_count,
                                    data.evaluatedCount,
                                    data.items.size,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = TitaniumGray,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.common_refresh),
                                style = MaterialTheme.typography.labelMedium,
                                color = RecoveryCyan,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onRefresh)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                item(key = "standards-list-title") {
                    SectionTitle(text = stringResource(R.string.standards_list_title))
                }
                items(
                    items = data.items,
                    key = { "standards-lift-${it.lift}" },
                ) { item ->
                    StandardLiftCard(item = item)
                }
                item(key = "standards-legend") {
                    Text(
                        text = stringResource(R.string.standards_marker_legend),
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileSummaryCard(data: StrengthStandardsData) {
    val profile = data.profile ?: return
    LabCard(accentColor = RecoveryCyan) {
        val sexLabel = stringResource(
            if (profile.sex == Sex.MALE) R.string.standards_sex_male else R.string.standards_sex_female,
        )
        Text(
            text = stringResource(
                R.string.standards_profile_summary,
                sexLabel,
                profile.age,
                UiFormat.number(profile.bodyWeightKg, 1),
            ),
            style = MaterialTheme.typography.titleMedium,
            color = IceWhite,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.standards_profile_meta,
                data.ageBand ?: "–",
                data.weightClassKg ?: 0,
                UiFormat.number(data.ageMultiplier ?: 1.0, 2),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

@Composable
private fun StandardLiftCard(item: StrengthStandardItem) {
    val levelColor = levelColor(item.level)
    LabCard(accentColor = if (item.hasData) levelColor else null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.liftNameTr,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.lift != item.liftNameTr) {
                    Text(
                        text = item.lift,
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = if (item.hasData) {
                    item.levelLabelTr
                } else {
                    stringResource(R.string.standards_data_missing)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (item.hasData) levelColor else TitaniumGray,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(levelColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (item.hasData) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StandardStat(
                    label = stringResource(R.string.standards_e1rm),
                    value = item.e1RmKg?.let(UiFormat::kg) ?: "–",
                    modifier = Modifier.weight(1f),
                )
                StandardStat(
                    label = stringResource(R.string.standards_bw_ratio),
                    value = item.bodyWeightRatio?.let {
                        stringResource(
                            R.string.standards_bw_ratio_format,
                            UiFormat.number(it, 2),
                        )
                    } ?: "–",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        StandardLevelBar(
            valueFraction = if (item.hasData) item.valueFraction else 0f,
            markers = item.markers,
            color = if (item.hasData) levelColor else TitaniumGray,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = thresholdsText(item),
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
        if (item.hasData) {
            Spacer(modifier = Modifier.height(6.dp))
            val nextLevel = item.nextLevel
            if (nextLevel == null) {
                Text(
                    text = stringResource(R.string.standards_top_level),
                    style = MaterialTheme.typography.labelMedium,
                    color = AdaptationGreen,
                )
            } else {
                val kg = item.kgToNextLevel
                val remaining = item.remainingPercent
                Text(
                    text = "${stringResource(R.string.standards_next_level)}: " +
                        "${item.nextLevelLabelTr} • " +
                        stringResource(
                            R.string.standards_next_remaining_format,
                            kg?.takeIf { it.isFinite() }?.let { UiFormat.number(it, 1) } ?: "–",
                            remaining?.let { "%${UiFormat.number(it, 0)}" } ?: "–",
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = levelColor,
                )
                item.progressPercent?.let { progress ->
                    Text(
                        text = stringResource(
                            R.string.standards_progress_label,
                            "%${UiFormat.number(progress.coerceIn(0.0, 100.0), 0)}",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TitaniumGray,
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = IceWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun thresholdsText(item: StrengthStandardItem): String {
    val t = item.thresholds
    return buildString {
        append("P25 ").append(t.p25)
        append(" • P50 ").append(t.p50)
        append(" • P75 ").append(t.p75)
        append(" • P100 ").append(t.p100?.toString() ?: "–")
    }
}

private fun levelColor(level: StrengthLevel?): Color = when (level) {
    StrengthLevel.BEGINNER -> TitaniumGray
    StrengthLevel.NOVICE -> RecoveryCyan
    StrengthLevel.INTERMEDIATE -> AdaptationGreen
    StrengthLevel.ADVANCED -> WarmGold
    StrengthLevel.ELITE -> ThermalAmber
    null -> TitaniumGray
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Kuvvet Standartları")
@Composable
private fun StrengthStandardsScreenPreview() {
    val presenter = StrengthStandardsPresenter()
    val data = presenter.build(
        sessions = emptyList(),
        nowEpochMillis = 1_800_000_000_000L,
        sex = Sex.MALE,
        age = 30,
        bodyWeightKg = 83.0,
        engine = com.fatiguelab.app.domain.engine.StrengthStandardsEngine.fromJsonOrEmpty(""),
    )
    FatigueLabTheme {
        StrengthStandardsScreen(
            state = StrengthStandardsUiState(isLoading = false, data = data),
            onRefresh = {},
            onOpenSettings = {},
        )
    }
}

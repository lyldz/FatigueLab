package com.fatiguelab.app.ui.screens.personalrecords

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
import com.fatiguelab.app.domain.analytics.OverviewEngine
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.RecordEntry
import com.fatiguelab.app.domain.strength.PersonalRecordItem
import com.fatiguelab.app.domain.strength.PersonalRecordPresenter
import com.fatiguelab.app.ui.components.ChoiceChip
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LabDivider
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SparklineChart
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Kişisel Rekorlar ekranının üretim girişi. */
@Composable
fun PersonalRecordsRoute(
    viewModel: PersonalRecordsViewModel = viewModel(
        factory = PersonalRecordsViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PersonalRecordsScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onMuscleFilterChange = viewModel::onMuscleFilterChange,
        onToggleExpanded = viewModel::toggleExpanded,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun PersonalRecordsScreen(
    state: PersonalRecordsUiState,
    onQueryChange: (String) -> Unit,
    onMuscleFilterChange: (String?) -> Unit,
    onToggleExpanded: (String) -> Unit,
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
        item(key = "pr-header") {
            ScreenHeader(
                title = stringResource(R.string.pr_title),
                subtitle = stringResource(R.string.pr_subtitle),
            )
        }
        if (state.errorMessage != null) {
            item(key = "pr-error") {
                InfoBanner(
                    message = state.errorMessage,
                    isError = true,
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRefresh,
                )
            }
        }
        item(key = "pr-search") {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(text = stringResource(R.string.pr_search_label)) },
                placeholder = { Text(text = stringResource(R.string.pr_search_placeholder)) },
            )
        }
        item(key = "pr-muscle-filter") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.pr_muscle_filter),
                    style = MaterialTheme.typography.labelMedium,
                    color = TitaniumGray,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        text = stringResource(R.string.pr_all),
                        selected = state.muscleFilter == null,
                        onClick = { onMuscleFilterChange(null) },
                    )
                    for (group in MuscleGroups.ALL) {
                        ChoiceChip(
                            text = OverviewEngine.displayNameTr(group),
                            selected = state.muscleFilter.equals(group, ignoreCase = true),
                            onClick = { onMuscleFilterChange(group) },
                        )
                    }
                }
            }
        }
        item(key = "pr-count") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.pr_result_count, state.items.size),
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
        when {
            state.isLoading && state.allItems.isEmpty() -> item(key = "pr-loading") {
                LoadingState(message = stringResource(R.string.common_loading))
            }

            state.allItems.isEmpty() -> item(key = "pr-empty") {
                EmptyStateCard(
                    title = stringResource(R.string.pr_empty_title),
                    message = stringResource(R.string.pr_empty_desc),
                    actionLabel = stringResource(R.string.common_refresh),
                    onAction = onRefresh,
                )
            }

            state.items.isEmpty() -> item(key = "pr-filtered-empty") {
                EmptyStateCard(
                    title = stringResource(R.string.pr_empty_title),
                    message = stringResource(R.string.pr_empty_desc),
                )
            }

            else -> items(
                items = state.items,
                key = { "pr-item-${it.exerciseKey}" },
            ) { item ->
                PersonalRecordCard(
                    item = item,
                    expanded = state.expandedExerciseKey == item.exerciseKey,
                    onToggle = { onToggleExpanded(item.exerciseKey) },
                )
            }
        }
    }
}

@Composable
private fun PersonalRecordCard(
    item: PersonalRecordItem,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val deltaColor = deltaColor(item.deltaPercent)
    LabCard(
        modifier = Modifier.clickable(onClick = onToggle),
        accentColor = if (expanded) RecoveryCyan else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.nameTr,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.nameEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.muscleGroupTr,
                    style = MaterialTheme.typography.labelSmall,
                    color = RecoveryCyan,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val deltaText = item.deltaPercent?.let(UiFormat::signedPercent)
                    ?: stringResource(R.string.pr_delta_none)
                Text(
                    text = deltaText,
                    style = MaterialTheme.typography.labelMedium,
                    color = deltaColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(deltaColor.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.pr_delta_52w),
                    style = MaterialTheme.typography.labelSmall,
                    color = TitaniumGray,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecordStatColumn(
                label = stringResource(R.string.pr_best_e1rm),
                value = item.bestE1RmKg?.let(UiFormat::kg) ?: "–",
                modifier = Modifier.weight(1f),
            )
            RecordStatColumn(
                label = stringResource(R.string.pr_best_weight),
                value = UiFormat.kg(item.bestWeightKg),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.pr_trend_title),
            style = MaterialTheme.typography.labelMedium,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(4.dp))
        if (item.trendValues.isEmpty()) {
            Text(
                text = stringResource(R.string.pr_sparkline_empty),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
        } else {
            SparklineChart(values = item.trendValues, lineColor = deltaColor)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (expanded) R.string.pr_collapse else R.string.pr_expand,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = RecoveryCyan,
        )
        if (expanded) {
            Spacer(modifier = Modifier.height(10.dp))
            LabDivider()
            Spacer(modifier = Modifier.height(10.dp))
            PersonalRecordDetails(item = item)
        }
    }
}

@Composable
private fun PersonalRecordDetails(item: PersonalRecordItem) {
    val bestEntry = item.bestE1RmEntry ?: item.bestWeightEntry
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DetailLine(
            label = stringResource(R.string.pr_detail_date),
            value = UiFormat.dateLong(bestEntry.dateEpochMillis),
        )
        DetailLine(
            label = stringResource(R.string.pr_detail_best_set),
            value = setText(bestEntry),
        )
        DetailLine(
            label = stringResource(R.string.pr_detail_e1rm),
            value = item.bestE1RmKg?.let(UiFormat::kg) ?: "–",
        )
        DetailLine(
            label = stringResource(R.string.pr_detail_best_weight),
            value = setText(item.bestWeightEntry) + " • " +
                UiFormat.dateLong(item.bestWeightEntry.dateEpochMillis),
        )
        if (item.repRecords.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.pr_detail_rep_records),
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
            )
            for (rep in item.repRecords.take(MAX_REP_RECORDS)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.pr_rep_record_format, rep.reps),
                        style = MaterialTheme.typography.bodySmall,
                        color = IceWhite,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${UiFormat.kg(rep.weightKg)} • ${UiFormat.dateShort(rep.achievedAtEpochMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = IceWhite,
        )
    }
}

@Composable
private fun RecordStatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = IceWhite,
        )
    }
}

@Composable
private fun setText(entry: RecordEntry): String {
    val base = stringResource(R.string.pr_set_format, UiFormat.number(entry.weightKg, 1), entry.reps)
    val rpe = entry.rpe?.takeIf { it.isFinite() && it in 1.0..10.0 }
    return if (rpe != null) {
        base + " • " + stringResource(R.string.pr_rpe_format, UiFormat.cr10(rpe))
    } else {
        base
    }
}

private fun deltaColor(percent: Double?): Color = when {
    percent == null -> TitaniumGray
    percent > 0.05 -> AdaptationGreen
    percent < -0.05 -> PeakCrimson
    else -> WarmGold
}

private const val MAX_REP_RECORDS = 6

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Kişisel Rekorlar")
@Composable
private fun PersonalRecordsScreenPreview() {
    val now = 1_800_000_000_000L
    val data = PersonalRecordPresenter().build(emptyList(), now)
    FatigueLabTheme {
        PersonalRecordsScreen(
            state = PersonalRecordsUiState(
                isLoading = false,
                allItems = data.items,
                items = data.items,
            ),
            onQueryChange = {},
            onMuscleFilterChange = {},
            onToggleExpanded = {},
            onRefresh = {},
        )
    }
}

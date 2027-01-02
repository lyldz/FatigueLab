package com.fatiguelab.app.ui.screens.workouts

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.analytics.ExerciseComparison
import com.fatiguelab.app.domain.analytics.OverviewEngine
import com.fatiguelab.app.domain.analytics.WorkoutDateFilter
import com.fatiguelab.app.domain.analytics.WorkoutExerciseDetail
import com.fatiguelab.app.domain.analytics.WorkoutSessionDetail
import com.fatiguelab.app.domain.analytics.WorkoutSessionSummary
import com.fatiguelab.app.domain.analytics.WorkoutSetRow
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.ui.components.ChoiceChip
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.ErrorStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LabDivider
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainer
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.util.UiFormat

/** Tüm Antrenmanlar ekranının üretim girişi. */
@Composable
fun WorkoutsRoute(
    viewModel: WorkoutsViewModel = viewModel(
        factory = WorkoutsViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WorkoutsScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onDateFilterChange = viewModel::onDateFilterChange,
        onMuscleFilterChange = viewModel::onMuscleFilterChange,
        onOpenSession = viewModel::openSession,
        onCloseSession = viewModel::closeSession,
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun WorkoutsScreen(
    state: WorkoutsUiState,
    onQueryChange: (String) -> Unit,
    onDateFilterChange: (WorkoutDateFilter) -> Unit,
    onMuscleFilterChange: (String?) -> Unit,
    onOpenSession: (Long) -> Unit,
    onCloseSession: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = state.detail
    if (detail != null) {
        WorkoutDetailContent(
            detail = detail,
            onCloseSession = onCloseSession,
            modifier = modifier,
        )
    } else {
        WorkoutListContent(
            state = state,
            onQueryChange = onQueryChange,
            onDateFilterChange = onDateFilterChange,
            onMuscleFilterChange = onMuscleFilterChange,
            onOpenSession = onOpenSession,
            onRefresh = onRefresh,
            modifier = modifier,
        )
    }
}

@Composable
private fun WorkoutListContent(
    state: WorkoutsUiState,
    onQueryChange: (String) -> Unit,
    onDateFilterChange: (WorkoutDateFilter) -> Unit,
    onMuscleFilterChange: (String?) -> Unit,
    onOpenSession: (Long) -> Unit,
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
        item {
            ScreenHeader(
                title = stringResource(R.string.workouts_title),
                subtitle = stringResource(R.string.workouts_subtitle),
            )
        }
        if (state.errorMessage != null) {
            item {
                InfoBanner(
                    message = state.errorMessage,
                    isError = true,
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRefresh,
                )
            }
        }
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(text = stringResource(R.string.workouts_search_label)) },
                placeholder = { Text(text = stringResource(R.string.workouts_search_placeholder)) },
            )
        }
        item {
            SelectorChips(
                label = stringResource(R.string.workouts_date_filter),
                options = WorkoutDateFilter.entries.map { it to it.labelTr },
                selected = state.dateFilter,
                onSelect = onDateFilterChange,
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.workouts_muscle_filter),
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
                        text = stringResource(R.string.workouts_all),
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
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.workouts_result_count, state.sessions.size),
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
            state.isLoading && state.sessions.isEmpty() -> {
                item { LoadingState(message = stringResource(R.string.common_loading)) }
            }

            state.sessions.isEmpty() -> {
                item {
                    EmptyStateCard(
                        title = stringResource(R.string.workouts_empty_title),
                        message = stringResource(R.string.workouts_empty_desc),
                        actionLabel = stringResource(R.string.common_refresh),
                        onAction = onRefresh,
                    )
                }
            }

            else -> {
                items(state.sessions, key = { it.sessionId }) { session ->
                    SessionSummaryCard(
                        summary = session,
                        onClick = { onOpenSession(session.sessionId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionSummaryCard(
    summary: WorkoutSessionSummary,
    onClick: () -> Unit,
) {
    LabCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = UiFormat.dateLong(summary.dateEpochMillis),
                    style = MaterialTheme.typography.labelMedium,
                    color = RecoveryCyan,
                )
                Text(
                    text = summary.dayName?.takeIf { it.isNotBlank() } ?: summary.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summary.dayName != null && summary.label.isNotBlank() && summary.label != summary.dayName) {
                    Text(
                        text = summary.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (summary.effortScore != null) {
                Text(
                    text = stringResource(R.string.workouts_session_effort, summary.effortScore),
                    style = MaterialTheme.typography.labelSmall,
                    color = RecoveryCyan,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(RecoveryCyan.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (summary.exerciseNames.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = summary.exerciseNames
                    .take(3)
                    .joinToString(" • ") { it.nameTr },
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = UiFormat.kg(summary.totalVolumeKg),
                style = MaterialTheme.typography.titleSmall,
                color = IceWhite,
            )
            Text(
                text = stringResource(
                    R.string.workouts_session_sets,
                    summary.workingSetCount,
                    summary.exerciseCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
        }
    }
}

@Composable
private fun WorkoutDetailContent(
    detail: WorkoutSessionDetail,
    onCloseSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = detail.summary
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onCloseSession)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.workouts_detail_back),
                tint = RecoveryCyan,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.workouts_detail_back),
                style = MaterialTheme.typography.labelLarge,
                color = RecoveryCyan,
            )
        }
        ScreenHeader(
            title = stringResource(R.string.workouts_detail_title),
            subtitle = summary.dayName?.takeIf { it.isNotBlank() } ?: summary.label,
        )
        LabCard {
            Text(
                text = UiFormat.dateTimeShort(summary.dateEpochMillis),
                style = MaterialTheme.typography.titleSmall,
                color = RecoveryCyan,
            )
            Text(
                text = summary.label,
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
            val notes = summary.notes
            if (!notes.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = IceWhite,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = stringResource(R.string.overview_card_volume),
                value = UiFormat.kg(summary.totalVolumeKg),
                modifier = Modifier.weight(1f),
            )
            MetricCard(
                label = stringResource(R.string.overview_card_sets),
                value = summary.workingSetCount.toString(),
                caption = "${summary.exerciseCount} ${stringResource(R.string.workouts_detail_exercises).lowercase()}",
                modifier = Modifier.weight(1f),
            )
        }
        if (summary.effortScore != null || summary.effortIntensityCr10 != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    label = stringResource(R.string.overview_card_effort),
                    value = (summary.effortScore ?: 0).toString(),
                    caption = "CR-10 ${UiFormat.cr10(summary.effortIntensityCr10)}",
                    modifier = Modifier.weight(1f),
                    accentColor = RecoveryCyan,
                )
                MetricCard(
                    label = stringResource(R.string.overview_card_effort_load),
                    value = "${summary.effortLoad ?: 0} AU",
                    modifier = Modifier.weight(1f),
                    accentColor = RecoveryCyan,
                )
            }
        }

        SectionTitle(text = stringResource(R.string.workouts_detail_exercises))
        if (detail.exercises.isEmpty()) {
            LabCard {
                Text(
                    text = stringResource(R.string.workouts_detail_no_exercises),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TitaniumGray,
                )
            }
        } else {
            detail.exercises.forEach { exercise ->
                ExerciseDetailCard(exercise)
            }
        }
    }
}

@Composable
private fun ExerciseDetailCard(exercise: WorkoutExerciseDetail) {
    LabCard {
        Text(
            text = exercise.nameTr,
            style = MaterialTheme.typography.titleMedium,
            color = IceWhite,
        )
        Text(
            text = exercise.nameEn,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ExerciseStatColumn(
                label = stringResource(R.string.overview_card_volume),
                value = UiFormat.kg(exercise.totalVolumeKg),
                modifier = Modifier.weight(1f),
            )
            ExerciseStatColumn(
                label = stringResource(R.string.workouts_detail_best_set),
                value = UiFormat.kg(exercise.bestSetWeightKg),
                modifier = Modifier.weight(1f),
            )
            ExerciseStatColumn(
                label = stringResource(R.string.workouts_detail_e1rm),
                value = exercise.bestSetE1RmKg?.let(UiFormat::kg) ?: "–",
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        LabDivider()
        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.workouts_detail_set_count, exercise.sets.size),
            style = MaterialTheme.typography.labelMedium,
            color = RecoveryCyan,
        )
        Spacer(modifier = Modifier.height(6.dp))
        exercise.sets.forEach { set ->
            WorkoutSetRowView(set)
        }

        Spacer(modifier = Modifier.height(10.dp))
        LabDivider()
        Spacer(modifier = Modifier.height(10.dp))
        ExerciseComparisonSection(exercise)
    }
}

@Composable
private fun ExerciseStatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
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

@Composable
private fun WorkoutSetRowView(set: WorkoutSetRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.workouts_detail_set_number, set.setOrder + 1),
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
            modifier = Modifier.width(46.dp),
        )
        Text(
            text = stringResource(
                R.string.workouts_detail_set_format,
                UiFormat.number(set.weightKg, 1),
                set.reps,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = IceWhite,
            modifier = Modifier.weight(1f),
        )
        if (set.rpe != null) {
            Text(
                text = stringResource(
                    R.string.workouts_detail_rpe,
                    UiFormat.number(set.rpe, 1),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = RecoveryCyan,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(RecoveryCyan.copy(alpha = 0.10f))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        Text(
            text = set.e1RmKg?.let { "e1RM ${UiFormat.number(it, 1)}" } ?: "",
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
            modifier = Modifier.width(78.dp),
        )
    }
}

@Composable
private fun ExerciseComparisonSection(exercise: WorkoutExerciseDetail) {
    val comparison = exercise.comparison
    if (comparison == null) {
        Text(
            text = stringResource(R.string.workouts_detail_no_previous),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        return
    }
    Text(
        text = stringResource(R.string.workouts_detail_compare_title),
        style = MaterialTheme.typography.labelMedium,
        color = RecoveryCyan,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = stringResource(
            R.string.workouts_detail_previous,
            UiFormat.dateLong(comparison.previousDateEpochMillis),
        ),
        style = MaterialTheme.typography.labelSmall,
        color = TitaniumGray,
    )
    Spacer(modifier = Modifier.height(8.dp))
    ComparisonRow(
        label = stringResource(R.string.workouts_detail_compare_volume),
        previousValue = UiFormat.kg(comparison.previousVolumeKg),
        currentValue = UiFormat.kg(exercise.totalVolumeKg),
        deltaText = "${UiFormat.signedKg(comparison.volumeDeltaKg)} (${UiFormat.signedPercent(comparison.volumePercent)})",
        percent = comparison.volumePercent,
    )
    ComparisonRow(
        label = stringResource(R.string.workouts_detail_compare_best_set),
        previousValue = UiFormat.kg(comparison.previousBestSetWeightKg),
        currentValue = UiFormat.kg(exercise.bestSetWeightKg),
        deltaText = "${UiFormat.signedKg(comparison.bestSetWeightDeltaKg)} (${
            UiFormat.signedPercent(comparison.bestSetWeightPercent)
        })",
        percent = comparison.bestSetWeightPercent,
    )
    ComparisonRow(
        label = stringResource(R.string.workouts_detail_compare_e1rm),
        previousValue = comparison.previousBestSetE1RmKg?.let(UiFormat::kg) ?: "–",
        currentValue = exercise.bestSetE1RmKg?.let(UiFormat::kg) ?: "–",
        deltaText = comparison.bestSetE1RmDeltaKg?.let { delta ->
            "${UiFormat.signedKg(delta)} (${UiFormat.signedPercent(comparison.e1RmPercent)})"
        } ?: "–",
        percent = comparison.e1RmPercent,
    )
}

@Composable
private fun ComparisonRow(
    label: String,
    previousValue: String,
    currentValue: String,
    deltaText: String,
    percent: Double,
) {
    val deltaColor = when {
        percent > 0.05 -> AdaptationGreen
        percent < -0.05 -> PeakCrimson
        else -> TitaniumGray
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = "$previousValue → $currentValue",
            style = MaterialTheme.typography.bodySmall,
            color = IceWhite,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = deltaText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = deltaColor,
            maxLines = 1,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Tüm Antrenmanlar")
@Composable
private fun WorkoutsScreenPreview() {
    val now = 1_800_000_000_000L
    val summary = WorkoutSessionSummary(
        sessionId = 1L,
        dateEpochMillis = now,
        label = "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
        dayName = "Alt & Üst Vücut Hipertrofi",
        totalVolumeKg = 12_450.0,
        workingSetCount = 25,
        exerciseCount = 9,
        muscleGroups = setOf(MuscleGroups.LEGS),
        effortScore = 84,
        effortLoad = 252,
        effortIntensityCr10 = 8.4,
        exerciseNames = listOf(
            com.fatiguelab.app.domain.analytics.WorkoutExerciseName("Halter Bench Press", "Bench Press"),
        ),
    )
    FatigueLabTheme {
        WorkoutsScreen(
            state = WorkoutsUiState(isLoading = false, sessions = listOf(summary)),
            onQueryChange = {},
            onDateFilterChange = {},
            onMuscleFilterChange = {},
            onOpenSession = {},
            onCloseSession = {},
            onRefresh = {},
        )
    }
}

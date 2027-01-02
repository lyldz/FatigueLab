package com.fatiguelab.app.ui.screens.hiit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.fatiguelab.app.domain.conditioning.HiitProtocol
import com.fatiguelab.app.domain.conditioning.HiitSession
import com.fatiguelab.app.domain.conditioning.HiitWeeklyCalculator
import com.fatiguelab.app.domain.conditioning.HiitWeeklySummary
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.ScrollableSelectorChips
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SparklineChart
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** HIIT ekranının üretim girişi. */
@Composable
fun HiitRoute(
    viewModel: HiitViewModel = viewModel(
        factory = HiitViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HiitScreen(
        state = state,
        onAdd = viewModel::openCreateForm,
        onEdit = viewModel::openEditForm,
        onDeleteRequest = viewModel::requestDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onCancelDelete = viewModel::cancelDelete,
        onTitleChange = viewModel::onTitleChange,
        onProtocolChange = viewModel::onProtocolChange,
        onDateChange = viewModel::onDateChange,
        onDurationChange = viewModel::onDurationChange,
        onRoundsChange = viewModel::onRoundsChange,
        onWorkSecondsChange = viewModel::onWorkSecondsChange,
        onRestSecondsChange = viewModel::onRestSecondsChange,
        onRpeChange = viewModel::onRpeChange,
        onNotesChange = viewModel::onNotesChange,
        onSave = viewModel::saveForm,
        onCloseEditor = viewModel::closeEditor,
        modifier = modifier,
    )
}

@Composable
fun HiitScreen(
    state: HiitUiState,
    onAdd: () -> Unit,
    onEdit: (HiitSession) -> Unit,
    onDeleteRequest: (HiitSession) -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onTitleChange: (String) -> Unit,
    onProtocolChange: (HiitProtocol) -> Unit,
    onDateChange: (String) -> Unit,
    onDurationChange: (String) -> Unit,
    onRoundsChange: (String) -> Unit,
    onWorkSecondsChange: (String) -> Unit,
    onRestSecondsChange: (String) -> Unit,
    onRpeChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSave: () -> Unit,
    onCloseEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = stringResource(R.string.hiit_title),
                subtitle = stringResource(R.string.hiit_subtitle),
            )
        }
        if (state.statusMessage != null) {
            item(key = "status") {
                InfoBanner(message = state.statusMessage)
            }
        }
        if (state.errorMessage != null) {
            item(key = "error") {
                InfoBanner(message = state.errorMessage, isError = true)
            }
        }
        item(key = "weekly_summary") {
            HiitWeeklySummaryCard(summary = state.summary)
        }
        item(key = "chart") {
            HiitMiniChartCard(summary = state.summary)
        }
        item(key = "add") {
            Button(
                onClick = onAdd,
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RecoveryCyan,
                    contentColor = ObsidianBg,
                ),
            ) {
                Text(text = stringResource(R.string.hiit_add))
            }
        }
        when {
            state.isLoading -> item(key = "loading") {
                LoadingState()
            }

            state.sessions.isEmpty() -> item(key = "empty") {
                EmptyStateCard(
                    title = stringResource(R.string.hiit_empty_title),
                    message = stringResource(R.string.hiit_empty_desc),
                    actionLabel = stringResource(R.string.hiit_add),
                    onAction = onAdd,
                )
            }

            else -> items(
                items = state.sessions,
                key = { session -> session.id },
            ) { session ->
                HiitSessionCard(
                    session = session,
                    onEdit = { onEdit(session) },
                    onDelete = { onDeleteRequest(session) },
                )
            }
        }
    }

    if (state.isEditorOpen) {
        HiitEditorDialog(
            state = state,
            onTitleChange = onTitleChange,
            onProtocolChange = onProtocolChange,
            onDateChange = onDateChange,
            onDurationChange = onDurationChange,
            onRoundsChange = onRoundsChange,
            onWorkSecondsChange = onWorkSecondsChange,
            onRestSecondsChange = onRestSecondsChange,
            onRpeChange = onRpeChange,
            onNotesChange = onNotesChange,
            onSave = onSave,
            onDismiss = onCloseEditor,
        )
    }
    state.pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            containerColor = DeepSlateSurface,
            title = {
                Text(
                    text = stringResource(R.string.hiit_delete_dialog_title),
                    color = IceWhite,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.hiit_delete_dialog_message, target.title),
                    color = TitaniumGray,
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) {
                    Text(text = stringResource(R.string.hiit_delete_confirm), color = PeakCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) {
                    Text(text = stringResource(R.string.hiit_cancel), color = TitaniumGray)
                }
            },
        )
    }
}

@Composable
private fun HiitWeeklySummaryCard(summary: HiitWeeklySummary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(text = stringResource(R.string.hiit_week_summary_title))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricCard(
                label = stringResource(R.string.hiit_summary_sessions),
                value = summary.sessionCount.toString(),
                modifier = Modifier.weight(1f),
                accentColor = IceWhite,
            )
            MetricCard(
                label = stringResource(R.string.hiit_summary_minutes),
                value = stringResource(
                    R.string.hiit_minutes_format,
                    UiFormat.number(summary.totalMinutes, 1),
                ),
                modifier = Modifier.weight(1f),
                accentColor = RecoveryCyan,
            )
            MetricCard(
                label = stringResource(R.string.hiit_summary_rpe),
                value = stringResource(
                    R.string.hiit_rpe_value_format,
                    UiFormat.cr10(summary.averageRpe),
                ),
                modifier = Modifier.weight(1f),
                accentColor = WarmGold,
            )
        }
    }
}

@Composable
private fun HiitMiniChartCard(summary: HiitWeeklySummary) {
    LabCard(accentColor = WarmGold.copy(alpha = 0.5f)) {
        SectionTitle(text = stringResource(R.string.hiit_chart_title))
        Spacer(modifier = Modifier.height(8.dp))
        val chart = summary.chart
        if (chart.isEmpty()) {
            Text(
                text = stringResource(R.string.hiit_chart_empty),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
        } else {
            val durations = chart.map { it.durationMinutes }
            val rpeValues = chart.map { it.rpe }
            Text(
                text = stringResource(R.string.hiit_chart_duration),
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
            )
            SparklineChart(
                values = durations,
                lineColor = RecoveryCyan,
                height = 52.dp,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.hiit_chart_rpe),
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
            )
            SparklineChart(
                values = rpeValues,
                lineColor = WarmGold,
                height = 52.dp,
            )
            Spacer(modifier = Modifier.height(6.dp))
            val first = chart.first().dateEpochMillis
            val last = chart.last().dateEpochMillis
            Text(
                text = if (first == last) {
                    UiFormat.dateLongUtc(first)
                } else {
                    "${UiFormat.dateLongUtc(first)} – ${UiFormat.dateLongUtc(last)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumGray,
            )
        }
    }
}

@Composable
private fun HiitSessionCard(
    session: HiitSession,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val interval = stringResource(
        R.string.hiit_interval_format,
        session.workSeconds,
        session.restSeconds,
    )
    LabCard(accentColor = WarmGold) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                Text(
                    text = "${session.protocol.labelTr} • ${UiFormat.dateLongUtc(session.dateEpochMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }
            session.rpe?.let { rpe ->
                Text(
                    text = stringResource(R.string.hiit_rpe_format, rpe),
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmGold,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(
                R.string.hiit_detail_format,
                (session.durationSeconds / 60).coerceAtLeast(0),
                session.rounds,
                interval,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = RecoveryCyan,
        )
        session.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.hiit_notes_prefix, notes),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onEdit) {
                Text(text = stringResource(R.string.hiit_edit), color = RecoveryCyan)
            }
            TextButton(onClick = onDelete) {
                Text(text = stringResource(R.string.hiit_delete), color = PeakCrimson)
            }
        }
    }
}

@Composable
private fun HiitEditorDialog(
    state: HiitUiState,
    onTitleChange: (String) -> Unit,
    onProtocolChange: (HiitProtocol) -> Unit,
    onDateChange: (String) -> Unit,
    onDurationChange: (String) -> Unit,
    onRoundsChange: (String) -> Unit,
    onWorkSecondsChange: (String) -> Unit,
    onRestSecondsChange: (String) -> Unit,
    onRpeChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = {
            Text(
                text = stringResource(
                    if (state.editingId == null) R.string.hiit_new_title else R.string.hiit_edit_title,
                ),
                color = IceWhite,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.formError != null) {
                    InfoBanner(message = state.formError, isError = true)
                }
                OutlinedTextField(
                    value = state.form.title,
                    onValueChange = onTitleChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.hiit_field_title)) },
                )
                ScrollableSelectorChips(
                    label = stringResource(R.string.hiit_field_protocol),
                    options = HiitProtocol.entries.map { it to it.labelTr },
                    selected = state.form.protocol,
                    onSelect = onProtocolChange,
                )
                OutlinedTextField(
                    value = state.form.dateText,
                    onValueChange = onDateChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.hiit_field_date)) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.form.durationMinutesText,
                        onValueChange = onDurationChange,
                        modifier = Modifier.weight(1f),
                        enabled = !state.isSaving,
                        singleLine = true,
                        label = { Text(text = stringResource(R.string.hiit_field_duration)) },
                    )
                    OutlinedTextField(
                        value = state.form.roundsText,
                        onValueChange = onRoundsChange,
                        modifier = Modifier.weight(1f),
                        enabled = !state.isSaving,
                        singleLine = true,
                        label = { Text(text = stringResource(R.string.hiit_field_rounds)) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.form.workSecondsText,
                        onValueChange = onWorkSecondsChange,
                        modifier = Modifier.weight(1f),
                        enabled = !state.isSaving,
                        singleLine = true,
                        label = { Text(text = stringResource(R.string.hiit_field_work)) },
                    )
                    OutlinedTextField(
                        value = state.form.restSecondsText,
                        onValueChange = onRestSecondsChange,
                        modifier = Modifier.weight(1f),
                        enabled = !state.isSaving,
                        singleLine = true,
                        label = { Text(text = stringResource(R.string.hiit_field_rest)) },
                    )
                }
                OutlinedTextField(
                    value = state.form.rpeText,
                    onValueChange = onRpeChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.hiit_field_rpe)) },
                )
                OutlinedTextField(
                    value = state.form.notes,
                    onValueChange = onNotesChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    label = { Text(text = stringResource(R.string.hiit_field_notes)) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !state.isSaving) {
                Text(text = stringResource(R.string.hiit_save), color = RecoveryCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isSaving) {
                Text(text = stringResource(R.string.hiit_cancel), color = TitaniumGray)
            }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "HIIT")
@Composable
private fun HiitScreenPreview() {
    val day = 86_400_000L
    val now = 1_800_000_000_000L
    val sessions = listOf(
        HiitSession(
            id = 1,
            title = "Tabata Sprint",
            protocol = HiitProtocol.TABATA,
            dateEpochMillis = now - 2 * day,
            durationSeconds = 1200,
            rounds = 8,
            workSeconds = 20,
            restSeconds = 10,
            rpe = 9,
        ),
        HiitSession(
            id = 2,
            title = "AMRAP Kettlebell",
            protocol = HiitProtocol.AMRAP,
            dateEpochMillis = now,
            durationSeconds = 1800,
            rounds = 5,
            workSeconds = 45,
            restSeconds = 15,
            rpe = 8,
        ),
    )
    FatigueLabTheme {
        HiitScreen(
            state = HiitUiState(
                isLoading = false,
                sessions = sessions.sortedByDescending { it.dateEpochMillis },
                summary = HiitWeeklyCalculator.build(sessions, now),
            ),
            onAdd = {},
            onEdit = {},
            onDeleteRequest = {},
            onConfirmDelete = {},
            onCancelDelete = {},
            onTitleChange = {},
            onProtocolChange = {},
            onDateChange = {},
            onDurationChange = {},
            onRoundsChange = {},
            onWorkSecondsChange = {},
            onRestSecondsChange = {},
            onRpeChange = {},
            onNotesChange = {},
            onSave = {},
            onCloseEditor = {},
        )
    }
}

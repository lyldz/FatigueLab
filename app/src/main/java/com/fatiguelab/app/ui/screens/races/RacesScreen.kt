package com.fatiguelab.app.ui.screens.races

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import com.fatiguelab.app.domain.conditioning.RaceCategory
import com.fatiguelab.app.domain.conditioning.RaceFilter
import com.fatiguelab.app.domain.conditioning.RaceRecord
import com.fatiguelab.app.domain.conditioning.RacesSummary
import com.fatiguelab.app.ui.components.EmptyStateCard
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.MetricCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.ScrollableSelectorChips
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.util.UiFormat

/** Yarışlar & Müsabakalar ekranının üretim girişi. */
@Composable
fun RacesRoute(
    viewModel: RacesViewModel = viewModel(
        factory = RacesViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RacesScreen(
        state = state,
        onFilterChange = viewModel::selectFilter,
        onAdd = viewModel::openCreateForm,
        onEdit = viewModel::openEditForm,
        onDeleteRequest = viewModel::requestDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onCancelDelete = viewModel::cancelDelete,
        onTitleChange = viewModel::onTitleChange,
        onCategoryChange = viewModel::onCategoryChange,
        onDateChange = viewModel::onDateChange,
        onLocationChange = viewModel::onLocationChange,
        onResultChange = viewModel::onResultChange,
        onNotesChange = viewModel::onNotesChange,
        onCompletedChange = viewModel::onCompletedChange,
        onSave = viewModel::saveForm,
        onCloseEditor = viewModel::closeEditor,
        modifier = modifier,
    )
}

@Composable
fun RacesScreen(
    state: RacesUiState,
    onFilterChange: (RaceFilter) -> Unit,
    onAdd: () -> Unit,
    onEdit: (RaceRecord) -> Unit,
    onDeleteRequest: (RaceRecord) -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onTitleChange: (String) -> Unit,
    onCategoryChange: (RaceCategory) -> Unit,
    onDateChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onResultChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onCompletedChange: (Boolean) -> Unit,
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
                title = stringResource(R.string.races_title),
                subtitle = stringResource(R.string.races_subtitle),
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
        item(key = "summary") {
            RacesSummaryCards(summary = state.summary)
        }
        item(key = "filter") {
            SelectorChips(
                label = stringResource(R.string.races_filter_label),
                options = RaceFilter.entries.map { it to it.labelTr },
                selected = state.filter,
                onSelect = onFilterChange,
            )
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
                Text(text = stringResource(R.string.races_add))
            }
        }
        when {
            state.isLoading -> item(key = "loading") {
                LoadingState()
            }

            state.records.isEmpty() -> item(key = "empty") {
                EmptyStateCard(
                    title = stringResource(R.string.races_empty_title),
                    message = stringResource(R.string.races_empty_desc),
                    actionLabel = stringResource(R.string.races_add),
                    onAction = onAdd,
                )
            }

            state.visibleRecords.isEmpty() -> item(key = "filter_empty") {
                EmptyStateCard(
                    title = stringResource(R.string.races_filter_empty_title),
                    message = stringResource(R.string.races_filter_empty_desc),
                )
            }

            else -> items(
                items = state.visibleRecords,
                key = { record -> record.id },
            ) { record ->
                RaceRecordCard(
                    record = record,
                    onEdit = { onEdit(record) },
                    onDelete = { onDeleteRequest(record) },
                )
            }
        }
    }

    if (state.isEditorOpen) {
        RaceEditorDialog(
            state = state,
            onTitleChange = onTitleChange,
            onCategoryChange = onCategoryChange,
            onDateChange = onDateChange,
            onLocationChange = onLocationChange,
            onResultChange = onResultChange,
            onNotesChange = onNotesChange,
            onCompletedChange = onCompletedChange,
            onSave = onSave,
            onDismiss = onCloseEditor,
        )
    }
    state.pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            containerColor = com.fatiguelab.app.ui.theme.DeepSlateSurface,
            title = {
                Text(
                    text = stringResource(R.string.races_delete_dialog_title),
                    color = IceWhite,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.races_delete_dialog_message, target.title),
                    color = TitaniumGray,
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) {
                    Text(text = stringResource(R.string.races_delete_confirm), color = PeakCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) {
                    Text(text = stringResource(R.string.races_cancel), color = TitaniumGray)
                }
            },
        )
    }
}

@Composable
private fun RacesSummaryCards(summary: RacesSummary) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MetricCard(
            label = stringResource(R.string.races_summary_total),
            value = summary.total.toString(),
            modifier = Modifier.weight(1f),
            accentColor = IceWhite,
        )
        MetricCard(
            label = stringResource(R.string.races_summary_upcoming),
            value = summary.upcoming.toString(),
            modifier = Modifier.weight(1f),
            accentColor = WarmGold,
        )
        MetricCard(
            label = stringResource(R.string.races_summary_completed),
            value = summary.completed.toString(),
            modifier = Modifier.weight(1f),
            accentColor = RecoveryCyan,
        )
    }
}

@Composable
private fun RaceRecordCard(
    record: RaceRecord,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    LabCard(accentColor = if (record.isCompleted) RecoveryCyan else WarmGold) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                Text(
                    text = "${record.category.labelTr} • ${UiFormat.dateLongUtc(record.dateEpochMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
            }
            Text(
                text = stringResource(
                    if (record.isCompleted) R.string.races_completed_badge
                    else R.string.races_upcoming_badge,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (record.isCompleted) RecoveryCyan else WarmGold,
            )
        }
        record.location?.takeIf { it.isNotBlank() }?.let { location ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.races_location_prefix, location),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
        }
        record.resultText?.takeIf { it.isNotBlank() }?.let { result ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.races_result_prefix, result),
                style = MaterialTheme.typography.bodyMedium,
                color = RecoveryCyan,
            )
        }
        record.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.races_notes_prefix, notes),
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
                Text(text = stringResource(R.string.races_edit), color = RecoveryCyan)
            }
            TextButton(onClick = onDelete) {
                Text(text = stringResource(R.string.races_delete), color = PeakCrimson)
            }
        }
    }
}

@Composable
private fun RaceEditorDialog(
    state: RacesUiState,
    onTitleChange: (String) -> Unit,
    onCategoryChange: (RaceCategory) -> Unit,
    onDateChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onResultChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onCompletedChange: (Boolean) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = com.fatiguelab.app.ui.theme.DeepSlateSurface,
        title = {
            Text(
                text = stringResource(
                    if (state.editingId == null) R.string.races_new_title else R.string.races_edit_title,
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
                    label = { Text(text = stringResource(R.string.races_field_title)) },
                )
                ScrollableSelectorChips(
                    label = stringResource(R.string.races_field_category),
                    options = RaceCategory.entries.map { it to it.labelTr },
                    selected = state.form.category,
                    onSelect = onCategoryChange,
                )
                OutlinedTextField(
                    value = state.form.dateText,
                    onValueChange = onDateChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.races_field_date)) },
                )
                OutlinedTextField(
                    value = state.form.location,
                    onValueChange = onLocationChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.races_field_location)) },
                )
                OutlinedTextField(
                    value = state.form.resultText,
                    onValueChange = onResultChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.races_field_result)) },
                )
                OutlinedTextField(
                    value = state.form.notes,
                    onValueChange = onNotesChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving,
                    label = { Text(text = stringResource(R.string.races_field_notes)) },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !state.isSaving) {
                            onCompletedChange(!state.form.isCompleted)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = state.form.isCompleted,
                        onCheckedChange = onCompletedChange,
                        enabled = !state.isSaving,
                    )
                    Text(
                        text = stringResource(R.string.races_field_completed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = IceWhite,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !state.isSaving) {
                Text(text = stringResource(R.string.races_save), color = RecoveryCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isSaving) {
                Text(text = stringResource(R.string.races_cancel), color = TitaniumGray)
            }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Yarışlar")
@Composable
private fun RacesScreenPreview() {
    val day = 86_400_000L
    val now = 1_800_000_000_000L
    FatigueLabTheme {
        RacesScreen(
            state = RacesUiState(
                isLoading = false,
                records = listOf(
                    RaceRecord(
                        id = 1,
                        title = "İstanbul Maratonu",
                        category = RaceCategory.RUNNING,
                        dateEpochMillis = now + 30 * day,
                    ),
                    RaceRecord(
                        id = 2,
                        title = "Bölgesel Powerlifting",
                        category = RaceCategory.POWERLIFTING,
                        dateEpochMillis = now - 15 * day,
                        resultText = "Toplam 520 kg",
                        isCompleted = true,
                    ),
                ),
                summary = RacesSummary(total = 2, upcoming = 1, completed = 1),
            ),
            onFilterChange = {},
            onAdd = {},
            onEdit = {},
            onDeleteRequest = {},
            onConfirmDelete = {},
            onCancelDelete = {},
            onTitleChange = {},
            onCategoryChange = {},
            onDateChange = {},
            onLocationChange = {},
            onResultChange = {},
            onNotesChange = {},
            onCompletedChange = {},
            onSave = {},
            onCloseEditor = {},
        )
    }
}

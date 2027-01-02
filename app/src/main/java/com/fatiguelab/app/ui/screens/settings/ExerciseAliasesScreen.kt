package com.fatiguelab.app.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.aliases.AliasSuggestion
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LabDivider
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray

/** Egzersiz Takma Adları ekranının üretim girişi. */
@Composable
fun ExerciseAliasesRoute(
    onBack: () -> Unit,
    viewModel: ExerciseAliasesViewModel = viewModel(
        factory = ExerciseAliasesViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ExerciseAliasesScreen(
        state = state,
        onBack = onBack,
        onSelectAlias = viewModel::selectAlias,
        onSelectCanonical = viewModel::selectCanonical,
        onLinkSelected = viewModel::linkSelected,
        onLink = viewModel::link,
        onUndo = viewModel::undo,
        modifier = modifier,
    )
}

@Composable
fun ExerciseAliasesScreen(
    state: ExerciseAliasesUiState,
    onBack: () -> Unit,
    onSelectAlias: (String?) -> Unit,
    onSelectCanonical: (String?) -> Unit,
    onLinkSelected: () -> Unit,
    onLink: (String, String) -> Unit,
    onUndo: (String) -> Unit,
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
        BackRow(onBack = onBack, label = stringResource(R.string.settings_title))
        ScreenHeader(
            title = stringResource(R.string.aliases_title),
            subtitle = stringResource(R.string.aliases_subtitle),
        )
        if (state.statusMessage != null) {
            InfoBanner(message = state.statusMessage)
        }
        if (state.errorMessage != null) {
            InfoBanner(message = state.errorMessage, isError = true)
        }
        if (state.isLoading && state.names.isEmpty() && state.aliases.isEmpty()) {
            LoadingState(message = stringResource(R.string.common_loading))
        } else {
            SuggestionsCard(state = state, onLink = onLink)
            ManualLinkCard(
                state = state,
                onSelectAlias = onSelectAlias,
                onSelectCanonical = onSelectCanonical,
                onLinkSelected = onLinkSelected,
            )
            SavedLinksCard(state = state, onUndo = onUndo)
        }
    }
}

@Composable
private fun SuggestionsCard(
    state: ExerciseAliasesUiState,
    onLink: (String, String) -> Unit,
) {
    LabCard(accentColor = RecoveryCyan) {
        SectionTitle(text = stringResource(R.string.aliases_suggestions_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "NFC normalizasyonu ve yazım benzerliğiyle bulunan adaylar.",
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        if (state.suggestions.isEmpty()) {
            Text(
                text = stringResource(R.string.aliases_suggestions_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        } else {
            state.suggestions.forEachIndexed { index, suggestion ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LabDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                }
                SuggestionRow(
                    suggestion = suggestion,
                    enabled = !state.isBusy,
                    onLink = onLink,
                )
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    suggestion: AliasSuggestion,
    enabled: Boolean,
    onLink: (String, String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = suggestion.aliasName,
                style = MaterialTheme.typography.titleSmall,
                color = IceWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "→ ${suggestion.canonicalName}",
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedButton(
            onClick = { onLink(suggestion.aliasName, suggestion.canonicalName) },
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RecoveryCyan),
            border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.55f)),
        ) {
            Text(text = stringResource(R.string.aliases_suggestion_action))
        }
    }
}

@Composable
private fun ManualLinkCard(
    state: ExerciseAliasesUiState,
    onSelectAlias: (String?) -> Unit,
    onSelectCanonical: (String?) -> Unit,
    onLinkSelected: () -> Unit,
) {
    val alias = state.selectedAlias
    val canonical = state.selectedCanonical
    val pairText = when {
        alias != null && canonical != null ->
            stringResource(R.string.aliases_selected_pair, alias, canonical)

        alias != null -> "$alias → …"
        canonical != null -> "… → $canonical"
        else -> stringResource(R.string.aliases_selected_none)
    }
    LabCard {
        SectionTitle(text = stringResource(R.string.aliases_manual_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.aliases_manual_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.aliases_names_title, state.names.size),
            style = MaterialTheme.typography.labelMedium,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = pairText,
            style = MaterialTheme.typography.titleSmall,
            color = if (alias != null || canonical != null) RecoveryCyan else TitaniumGray,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (state.names.isEmpty()) {
            Text(
                text = stringResource(R.string.aliases_names_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.names.forEach { name ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IceWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        RoleChip(
                            text = stringResource(R.string.aliases_role_alias),
                            selected = alias == name,
                            onClick = { onSelectAlias(if (alias == name) null else name) },
                        )
                        RoleChip(
                            text = stringResource(R.string.aliases_role_canonical),
                            selected = canonical == name,
                            onClick = { onSelectCanonical(if (canonical == name) null else name) },
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onLinkSelected,
            enabled = !state.isBusy && alias != null && canonical != null,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = RecoveryCyan,
                contentColor = ObsidianBg,
            ),
        ) {
            Text(text = stringResource(R.string.aliases_link_button))
        }
    }
}

@Composable
private fun RoleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val background = if (selected) RecoveryCyan.copy(alpha = 0.16f) else DeepSlateSurface
    val border = if (selected) RecoveryCyan else LabGridBorder
    val textColor = if (selected) RecoveryCyan else IceWhite
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun SavedLinksCard(
    state: ExerciseAliasesUiState,
    onUndo: (String) -> Unit,
) {
    LabCard {
        SectionTitle(text = stringResource(R.string.aliases_saved_title))
        Spacer(modifier = Modifier.height(8.dp))
        if (state.aliases.isEmpty()) {
            Text(
                text = stringResource(R.string.aliases_saved_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        } else {
            state.aliases.forEachIndexed { index, alias ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LabDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                }
                SavedLinkRow(alias = alias, enabled = !state.isBusy, onUndo = onUndo)
            }
        }
    }
}

@Composable
private fun SavedLinkRow(
    alias: ExerciseAlias,
    enabled: Boolean,
    onUndo: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "\"${alias.aliasName}\" → \"${alias.canonicalName}\"",
                style = MaterialTheme.typography.titleSmall,
                color = IceWhite,
            )
            Text(
                text = stringResource(
                    R.string.aliases_original_note,
                    alias.aliasName,
                    alias.canonicalName,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
            )
        }
        OutlinedButton(
            onClick = { onUndo(alias.aliasName) },
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RecoveryCyan),
            border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.55f)),
        ) {
            Text(text = stringResource(R.string.aliases_undo))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Egzersiz Takma Adları")
@Composable
private fun ExerciseAliasesScreenPreview() {
    FatigueLabTheme {
        ExerciseAliasesScreen(
            state = ExerciseAliasesUiState(
                isLoading = false,
                names = listOf("Pull Up", "Pull-Up", "Bench Press"),
                suggestions = listOf(AliasSuggestion("Pull-Up", "Pull Up")),
                aliases = listOf(ExerciseAlias("Pull-Up", "Pull Up")),
            ),
            onBack = {},
            onSelectAlias = {},
            onSelectCanonical = {},
            onLinkSelected = {},
            onLink = { _, _ -> },
            onUndo = {},
        )
    }
}

package com.fatiguelab.app.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.data.importer.LiftosaurFileReadResult
import com.fatiguelab.app.data.importer.LiftosaurJsonFileReader
import com.fatiguelab.app.data.importer.LiftosaurJsonPicker
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.navigation.ModuleVisibility
import com.fatiguelab.app.data.update.UpdateInfo
import com.fatiguelab.app.ui.UpdateUiState
import com.fatiguelab.app.ui.UpdateViewModel
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.SelectorChips
import com.fatiguelab.app.ui.components.UpdateCard
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ayarlar ekranının üretim girişi. */
@Composable
fun SettingsRoute(
    onOpenAliases: () -> Unit,
    onOpenAbout: () -> Unit,
    updateViewModel: UpdateViewModel? = null,
    viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val updater = updateViewModel
        ?: androidx.lifecycle.viewmodel.compose.viewModel(factory = UpdateViewModel.factory(context))
    val updateState by updater.uiState.collectAsStateWithLifecycle()
    val updateResumeTick by updater.resumeTick.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                when (
                    val read = withContext(Dispatchers.IO) {
                        LiftosaurJsonFileReader.readText(context, uri)
                    }
                ) {
                    is LiftosaurFileReadResult.Success -> viewModel.importLiftosaurJson(read.text)
                    is LiftosaurFileReadResult.Failure -> viewModel.onImportFileError(read.messageTr)
                }
            }
        }
    }
    SettingsScreen(
        state = state,
        onApiKeyChange = viewModel::onApiKeyChange,
        onConnectWithApiKey = viewModel::connectWithApiKey,
        onStartDemoMode = viewModel::startDemoMode,
        onSyncNow = viewModel::syncNow,
        onProfileSexChange = viewModel::onProfileSexChange,
        onProfileAgeChange = viewModel::onProfileAgeChange,
        onProfileWeightChange = viewModel::onProfileWeightChange,
        onSaveProfile = viewModel::saveProfile,
        onMevChange = viewModel::onMevChange,
        onMrvChange = viewModel::onMrvChange,
        onSaveThresholds = viewModel::saveThresholds,
        onResetThresholds = viewModel::resetThresholds,
        onRacesVisibilityChange = viewModel::setRacesVisibility,
        onHiitVisibilityChange = viewModel::setHiitVisibility,
        onOpenAliases = onOpenAliases,
        onOpenAbout = onOpenAbout,
        onImportJsonClick = { importLauncher.launch(LiftosaurJsonPicker.MIME_TYPES) },
        updateState = updateState,
        updateVersion = updater.currentVersion,
        updateVersionCode = updater.currentVersionCode,
        updateResumeTick = updateResumeTick,
        onCheckUpdate = updater::checkForUpdates,
        onDownloadUpdate = updater::startUpdateDownload,
        onCancelUpdateDownload = updater::cancelUpdateDownload,
        onInstallReadyUpdate = updater::installReadyUpdate,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onApiKeyChange: (String) -> Unit,
    onConnectWithApiKey: () -> Unit,
    onStartDemoMode: () -> Unit,
    onSyncNow: () -> Unit,
    onProfileSexChange: (Sex) -> Unit,
    onProfileAgeChange: (String) -> Unit,
    onProfileWeightChange: (String) -> Unit,
    onSaveProfile: () -> Unit,
    onMevChange: (String) -> Unit,
    onMrvChange: (String) -> Unit,
    onSaveThresholds: () -> Unit,
    onResetThresholds: () -> Unit,
    onRacesVisibilityChange: (ModuleVisibility) -> Unit,
    onHiitVisibilityChange: (ModuleVisibility) -> Unit,
    onOpenAliases: () -> Unit,
    onOpenAbout: () -> Unit,
    onImportJsonClick: () -> Unit = {},
    updateState: UpdateUiState = UpdateUiState.Idle,
    updateVersion: String = "0.1.0",
    updateVersionCode: Long = 1L,
    updateResumeTick: Int = 0,
    onCheckUpdate: () -> Unit = {},
    onDownloadUpdate: (UpdateInfo) -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallReadyUpdate: () -> Unit = {},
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
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.settings_subtitle),
        )
        if (state.isBusy) {
            InfoBanner(message = stringResource(R.string.settings_busy))
        }
        if (state.isSyncing) {
            InfoBanner(message = stringResource(R.string.settings_sync_busy))
        }
        if (state.isImporting) {
            InfoBanner(message = stringResource(R.string.import_json_busy))
        }
        if (state.statusMessage != null) {
            InfoBanner(message = state.statusMessage)
        }
        if (state.errorMessage != null) {
            InfoBanner(message = state.errorMessage, isError = true)
        }

        DataSourceCard(
            state = state,
            onApiKeyChange = onApiKeyChange,
            onConnectWithApiKey = onConnectWithApiKey,
            onStartDemoMode = onStartDemoMode,
            onSyncNow = onSyncNow,
            onImportJsonClick = onImportJsonClick,
        )
        ProfileCard(
            state = state,
            onProfileSexChange = onProfileSexChange,
            onProfileAgeChange = onProfileAgeChange,
            onProfileWeightChange = onProfileWeightChange,
            onSaveProfile = onSaveProfile,
        )
        ThresholdsCard(
            state = state,
            onMevChange = onMevChange,
            onMrvChange = onMrvChange,
            onSaveThresholds = onSaveThresholds,
            onResetThresholds = onResetThresholds,
        )
        ModuleVisibilityCard(
            state = state,
            onRacesVisibilityChange = onRacesVisibilityChange,
            onHiitVisibilityChange = onHiitVisibilityChange,
        )
        UpdateCard(
            currentVersion = updateVersion,
            currentVersionCode = updateVersionCode,
            state = updateState,
            resumeTick = updateResumeTick,
            onCheck = onCheckUpdate,
            onDownload = onDownloadUpdate,
            onCancelDownload = onCancelUpdateDownload,
            onInstallReady = onInstallReadyUpdate,
        )
        AliasAndAboutCards(
            onOpenAliases = onOpenAliases,
            onOpenAbout = onOpenAbout,
        )
    }
}

@Composable
private fun DataSourceCard(
    state: SettingsUiState,
    onApiKeyChange: (String) -> Unit,
    onConnectWithApiKey: () -> Unit,
    onStartDemoMode: () -> Unit,
    onSyncNow: () -> Unit,
    onImportJsonClick: () -> Unit,
) {
    LabCard(accentColor = RecoveryCyan) {
        SectionTitle(text = stringResource(R.string.settings_source_title))
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.settings_source_current, state.dataSourceLabel),
            style = MaterialTheme.typography.titleSmall,
            color = RecoveryCyan,
        )
        Text(
            text = stringResource(
                if (state.tokenPresent) R.string.settings_source_token_present
                else R.string.settings_source_token_absent,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(
                if (state.isDemoMode) R.string.settings_source_demo_desc
                else R.string.settings_source_api_desc,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = state.apiKeyInput,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isBusy,
            singleLine = true,
            isError = state.apiKeyError != null,
            label = { Text(text = stringResource(R.string.settings_source_api_label)) },
            placeholder = { Text(text = stringResource(R.string.settings_source_api_placeholder)) },
            supportingText = state.apiKeyError?.let { error ->
                { Text(text = error, color = com.fatiguelab.app.ui.theme.PeakCrimson) }
            },
            visualTransformation = PasswordVisualTransformation(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onConnectWithApiKey,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = RecoveryCyan,
                contentColor = ObsidianBg,
            ),
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = ObsidianBg,
                )
            } else {
                Text(text = stringResource(R.string.settings_source_api_save))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onStartDemoMode,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RecoveryCyan),
            border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.6f)),
        ) {
            Text(
                text = stringResource(
                    if (state.isDemoMode) R.string.settings_source_demo_reload
                    else R.string.settings_source_demo_button,
                ),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedButton(
            onClick = onSyncNow,
            enabled = !state.isBusy && !state.isSyncing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IceWhite),
            border = BorderStroke(1.dp, TitaniumGray.copy(alpha = 0.5f)),
        ) {
            Text(text = stringResource(R.string.settings_source_sync))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_source_reschedule_note),
            style = MaterialTheme.typography.labelSmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.import_json_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onImportJsonClick,
            enabled = !state.isBusy && !state.isImporting,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RecoveryCyan),
            border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.6f)),
        ) {
            if (state.isImporting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = RecoveryCyan,
                )
            } else {
                Text(text = stringResource(R.string.import_json_button))
            }
        }
    }
}

@Composable
private fun ProfileCard(
    state: SettingsUiState,
    onProfileSexChange: (Sex) -> Unit,
    onProfileAgeChange: (String) -> Unit,
    onProfileWeightChange: (String) -> Unit,
    onSaveProfile: () -> Unit,
) {
    LabCard {
        SectionTitle(text = stringResource(R.string.settings_profile_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_profile_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        SelectorChips(
            label = stringResource(R.string.settings_profile_sex),
            options = listOf(
                Sex.MALE to stringResource(R.string.settings_profile_male),
                Sex.FEMALE to stringResource(R.string.settings_profile_female),
            ),
            selected = state.profileSex,
            onSelect = onProfileSexChange,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = state.profileAge,
                onValueChange = onProfileAgeChange,
                modifier = Modifier.weight(1f),
                enabled = !state.isBusy,
                singleLine = true,
                label = { Text(text = stringResource(R.string.settings_profile_age)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = state.profileWeightKg,
                onValueChange = onProfileWeightChange,
                modifier = Modifier.weight(1f),
                enabled = !state.isBusy,
                singleLine = true,
                label = { Text(text = stringResource(R.string.settings_profile_weight)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onSaveProfile,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = RecoveryCyan,
                contentColor = ObsidianBg,
            ),
        ) {
            Text(text = stringResource(R.string.settings_profile_save))
        }
    }
}

@Composable
private fun ThresholdsCard(
    state: SettingsUiState,
    onMevChange: (String) -> Unit,
    onMrvChange: (String) -> Unit,
    onSaveThresholds: () -> Unit,
    onResetThresholds: () -> Unit,
) {
    LabCard {
        SectionTitle(text = stringResource(R.string.settings_thresholds_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_thresholds_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = state.mevText,
                onValueChange = onMevChange,
                modifier = Modifier.weight(1f),
                enabled = !state.isBusy,
                singleLine = true,
                label = { Text(text = stringResource(R.string.settings_thresholds_mev)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = state.mrvText,
                onValueChange = onMrvChange,
                modifier = Modifier.weight(1f),
                enabled = !state.isBusy,
                singleLine = true,
                label = { Text(text = stringResource(R.string.settings_thresholds_mrv)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onSaveThresholds,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = RecoveryCyan,
                contentColor = ObsidianBg,
            ),
        ) {
            Text(text = stringResource(R.string.settings_thresholds_save))
        }
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            TextButton(
                onClick = onResetThresholds,
                enabled = !state.isBusy,
            ) {
                Text(
                    text = stringResource(R.string.settings_thresholds_reset),
                    color = TitaniumGray,
                )
            }
        }
    }
}

@Composable
private fun ModuleVisibilityCard(
    state: SettingsUiState,
    onRacesVisibilityChange: (ModuleVisibility) -> Unit,
    onHiitVisibilityChange: (ModuleVisibility) -> Unit,
) {
    LabCard {
        SectionTitle(text = stringResource(R.string.settings_modules_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_modules_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        SelectorChips(
            label = stringResource(R.string.settings_modules_races),
            options = ModuleVisibility.entries.map { it to it.labelTr },
            selected = state.preferences.racesVisibility,
            onSelect = onRacesVisibilityChange,
        )
        Spacer(modifier = Modifier.height(10.dp))
        SelectorChips(
            label = stringResource(R.string.settings_modules_hiit),
            options = ModuleVisibility.entries.map { it to it.labelTr },
            selected = state.preferences.hiitVisibility,
            onSelect = onHiitVisibilityChange,
        )
    }
}

@Composable
private fun AliasAndAboutCards(
    onOpenAliases: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    LabCard {
        SectionTitle(text = stringResource(R.string.settings_aliases_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_aliases_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenAliases,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RecoveryCyan),
            border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.5f)),
        ) {
            Text(text = stringResource(R.string.settings_aliases_open))
        }
    }
    LabCard {
        SectionTitle(text = stringResource(R.string.settings_about_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_about_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenAbout,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IceWhite),
            border = BorderStroke(1.dp, TitaniumGray.copy(alpha = 0.5f)),
        ) {
            Text(text = stringResource(R.string.settings_about_open))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Ayarlar")
@Composable
private fun SettingsScreenPreview() {
    FatigueLabTheme {
        SettingsScreen(
            state = SettingsUiState(isLoading = false, profileSex = Sex.MALE, profileAge = "30", profileWeightKg = "80"),
            onApiKeyChange = {},
            onConnectWithApiKey = {},
            onStartDemoMode = {},
            onSyncNow = {},
            onProfileSexChange = {},
            onProfileAgeChange = {},
            onProfileWeightChange = {},
            onSaveProfile = {},
            onMevChange = {},
            onMrvChange = {},
            onSaveThresholds = {},
            onResetThresholds = {},
            onRacesVisibilityChange = {},
            onHiitVisibilityChange = {},
            onOpenAliases = {},
            onOpenAbout = {},
        )
    }
}

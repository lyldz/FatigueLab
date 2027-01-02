package com.fatiguelab.app.ui.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import com.fatiguelab.app.R
import com.fatiguelab.app.data.importer.LiftosaurFileReadResult
import com.fatiguelab.app.data.importer.LiftosaurJsonFileReader
import com.fatiguelab.app.data.importer.LiftosaurJsonPicker
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** İlk açılış ekranının üretim girişi. */
@Composable
fun OnboardingRoute(
    viewModel: OnboardingViewModel = viewModel(
        factory = OnboardingViewModel.factory(LocalContext.current),
    ),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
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
    OnboardingScreen(
        state = state,
        onApiKeyChange = viewModel::onApiKeyChange,
        onConnectWithApiKey = viewModel::connectWithApiKey,
        onStartDemoMode = viewModel::startDemoMode,
        onImportJsonClick = { importLauncher.launch(LiftosaurJsonPicker.MIME_TYPES) },
        modifier = modifier,
    )
}

@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    onApiKeyChange: (String) -> Unit,
    onConnectWithApiKey: () -> Unit,
    onStartDemoMode: () -> Unit,
    onImportJsonClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.onboarding_badge),
                style = MaterialTheme.typography.labelSmall,
                color = RecoveryCyan,
            )
            Text(
                text = stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
                color = IceWhite,
            )
            Text(
                text = stringResource(R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        }

        if (state.errorMessage != null) {
            InfoBanner(message = state.errorMessage, isError = true)
        }

        LabCard(accentColor = RecoveryCyan) {
            SectionTitle(text = stringResource(R.string.onboarding_api_title))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.onboarding_api_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = state.apiKey,
                onValueChange = onApiKeyChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isSubmitting,
                singleLine = true,
                isError = state.apiKeyError != null,
                label = { Text(text = stringResource(R.string.onboarding_api_label)) },
                placeholder = { Text(text = stringResource(R.string.onboarding_api_placeholder)) },
                supportingText = state.apiKeyError?.let { error ->
                    { Text(text = error, color = com.fatiguelab.app.ui.theme.PeakCrimson) }
                },
                visualTransformation = PasswordVisualTransformation(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onConnectWithApiKey,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RecoveryCyan,
                    contentColor = ObsidianBg,
                ),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = ObsidianBg,
                    )
                } else {
                    Text(text = stringResource(R.string.onboarding_api_button))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(LabGridBorder),
            )
            Text(
                text = "veya",
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(LabGridBorder),
            )
        }

        LabCard(accentColor = RecoveryCyan.copy(alpha = 0.5f)) {
            SectionTitle(text = stringResource(R.string.onboarding_demo_title))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.onboarding_demo_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onStartDemoMode,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = RecoveryCyan,
                ),
                border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.6f)),
            ) {
                Text(text = stringResource(R.string.onboarding_demo_button))
            }
        }

        LabCard(accentColor = RecoveryCyan.copy(alpha = 0.5f)) {
            SectionTitle(text = stringResource(R.string.onboarding_import_title))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.onboarding_import_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onImportJsonClick,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = RecoveryCyan,
                ),
                border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.6f)),
            ) {
                Text(text = stringResource(R.string.onboarding_import_button))
            }
        }

        if (state.isSubmitting) {
            Text(
                text = stringResource(
                    when {
                        state.isImporting -> R.string.onboarding_import_loading
                        state.apiKey.isBlank() -> R.string.onboarding_demo_loading
                        else -> R.string.onboarding_connecting
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text(
            text = stringResource(R.string.onboarding_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "İlk Açılış")
@Composable
private fun OnboardingScreenPreview() {
    FatigueLabTheme {
        OnboardingScreen(
            state = OnboardingUiState(),
            onApiKeyChange = {},
            onConnectWithApiKey = {},
            onStartDemoMode = {},
        )
    }
}

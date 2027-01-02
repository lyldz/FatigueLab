package com.fatiguelab.app.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fatiguelab.app.R
import com.fatiguelab.app.data.update.UpdateInfo
import com.fatiguelab.app.ui.UpdateUiState
import com.fatiguelab.app.ui.UpdateViewModel
import com.fatiguelab.app.ui.components.InfoBanner
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.LabDivider
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.components.UpdateCard
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray

/** Hakkında ekranının üretim girişi. */
@Composable
fun AboutRoute(
    onBack: () -> Unit,
    updateViewModel: UpdateViewModel? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val updater = updateViewModel ?: viewModel(factory = UpdateViewModel.factory(context))
    val updateState by updater.uiState.collectAsStateWithLifecycle()
    val resumeTick by updater.resumeTick.collectAsStateWithLifecycle()
    val version = remember(context) { appVersionName(context) }
    AboutScreen(
        version = version,
        onBack = onBack,
        updateState = updateState,
        updateVersionCode = updater.currentVersionCode,
        updateResumeTick = resumeTick,
        onCheckUpdate = updater::checkForUpdates,
        onDownloadUpdate = updater::startUpdateDownload,
        onCancelUpdateDownload = updater::cancelUpdateDownload,
        onInstallReadyUpdate = updater::installReadyUpdate,
        modifier = modifier,
    )
}

@Suppress("DEPRECATION")
private fun appVersionName(context: Context): String =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.1.0"

@Composable
fun AboutScreen(
    version: String,
    onBack: () -> Unit,
    updateState: UpdateUiState = UpdateUiState.Idle,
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
        BackRow(onBack = onBack)
        ScreenHeader(
            title = stringResource(R.string.about_title),
            subtitle = stringResource(R.string.about_subtitle),
        )
        LabCard(accentColor = RecoveryCyan) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianBg),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.fatiguelab_logo),
                    contentDescription = stringResource(R.string.about_logo_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = IceWhite,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.about_version, version),
                style = MaterialTheme.typography.labelMedium,
                color = RecoveryCyan,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        UpdateCard(
            currentVersion = version,
            currentVersionCode = updateVersionCode,
            state = updateState,
            resumeTick = updateResumeTick,
            onCheck = onCheckUpdate,
            onDownload = onDownloadUpdate,
            onCancelDownload = onCancelUpdateDownload,
            onInstallReady = onInstallReadyUpdate,
        )

        LabCard {
            SectionTitle(text = stringResource(R.string.about_licenses_title))
            Spacer(modifier = Modifier.height(10.dp))
            LicenseBlock(
                title = stringResource(R.string.about_opengym),
                description = stringResource(R.string.about_opengym_desc),
            )
            LabDivider()
            LicenseBlock(
                title = stringResource(R.string.about_barbellistics),
                description = stringResource(R.string.about_barbellistics_desc),
            )
            LabDivider()
            LicenseBlock(
                title = stringResource(R.string.about_musclemap),
                description = stringResource(R.string.about_musclemap_desc),
            )
            LabDivider()
            LicenseBlock(
                title = stringResource(R.string.about_app_license),
                description = stringResource(R.string.about_notice_note),
            )
        }

        InfoBanner(message = stringResource(R.string.about_data_note))

        Text(
            text = stringResource(R.string.about_tech),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LicenseBlock(
    title: String,
    description: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = IceWhite,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

@Composable
internal fun BackRow(
    onBack: () -> Unit,
    label: String = stringResource(R.string.common_back),
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onBack)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_back),
            contentDescription = label,
            tint = RecoveryCyan,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = RecoveryCyan,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Hakkında")
@Composable
private fun AboutScreenPreview() {
    FatigueLabTheme {
        AboutScreen(version = "0.1.0", onBack = {})
    }
}

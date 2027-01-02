package com.fatiguelab.app.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fatiguelab.app.R
import com.fatiguelab.app.data.update.UpdateInfo
import com.fatiguelab.app.ui.UpdateUiState
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold
import com.fatiguelab.app.ui.theme.tnum
import java.util.Locale

private fun formatMb(bytes: Long): String =
    String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0)).replace('.', ',')

internal fun formatUpdateProgress(downloadedBytes: Long, totalBytes: Long): String {
    val downloaded = "${formatMb(downloadedBytes)} MB"
    return if (totalBytes > 0L) {
        val percent = ((downloadedBytes * 100L) / totalBytes).coerceIn(0L, 100L)
        "$downloaded / ${formatMb(totalBytes)} MB · %$percent"
    } else {
        downloaded
    }
}

/**
 * Ayarlar ve Hakkında ekranlarında paylaşılan güncelleme kartı:
 * GitHub Releases denetimi, boyut/sürüm notu özeti, iptal edilebilir indirme,
 * izin yönlendirmesi ve kurulum ekranı. Durum Activity kapsamlı ViewModel'dedir.
 */
@Composable
fun UpdateCard(
    currentVersion: String,
    currentVersionCode: Long,
    state: UpdateUiState,
    resumeTick: Int,
    onCheck: () -> Unit,
    onDownload: (UpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallReady: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // ON_RESUME MainActivity'den iletilir; tick değişimi kurulum izni durumunu tazeler.
    val canInstall = remember(resumeTick) {
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    fun openInstallPermission() {
        val packageUri = Uri.parse("package:${context.packageName}")
        val appDetails = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching {
            context.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (!launched) {
            runCatching { context.startActivity(appDetails) }
        }
    }

    LabCard(modifier = modifier) {
        SectionTitle(text = stringResource(R.string.update_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.update_current_version, currentVersion, currentVersionCode),
            style = MaterialTheme.typography.bodyMedium.tnum(),
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(10.dp))

        when (val current = state) {
            UpdateUiState.Idle -> Unit
            UpdateUiState.Checking -> Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = RecoveryCyan,
                    strokeWidth = 2.dp,
                )
                Text(
                    text = stringResource(R.string.update_checking),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TitaniumGray,
                )
            }
            UpdateUiState.UpToDate -> Text(
                text = stringResource(R.string.update_up_to_date),
                style = MaterialTheme.typography.bodyMedium,
                color = RecoveryCyan,
            )
            is UpdateUiState.Available -> {
                Text(
                    text = stringResource(R.string.update_available, current.info.version),
                    style = MaterialTheme.typography.titleMedium.tnum(),
                    color = IceWhite,
                )
                if (current.info.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = current.info.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumGray,
                    )
                }
                if (current.info.sizeBytes > 0L) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.update_size, formatMb(current.info.sizeBytes)),
                        style = MaterialTheme.typography.labelMedium.tnum(),
                        color = TitaniumGray,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                UpdatePrimaryButton(
                    text = stringResource(R.string.update_download_install),
                    onClick = { onDownload(current.info) },
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            is UpdateUiState.Downloading -> {
                Text(
                    text = stringResource(R.string.update_downloading),
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatUpdateProgress(current.downloadedBytes, current.totalBytes),
                    style = MaterialTheme.typography.bodyMedium.tnum(),
                    color = TitaniumGray,
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (current.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = {
                            (current.downloadedBytes.toFloat() / current.totalBytes.toFloat())
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = RecoveryCyan,
                        trackColor = TitaniumGray.copy(alpha = 0.25f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = RecoveryCyan,
                        trackColor = TitaniumGray.copy(alpha = 0.25f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                UpdateSecondaryButton(
                    text = stringResource(R.string.update_cancel),
                    onClick = onCancelDownload,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            is UpdateUiState.ReadyToInstall -> {
                Text(
                    text = stringResource(R.string.update_downloaded, current.info.version),
                    style = MaterialTheme.typography.titleMedium.tnum(),
                    color = IceWhite,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.update_ready_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumGray,
                )
                if (!canInstall) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.update_permission_needed),
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmGold,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (canInstall) {
                    UpdatePrimaryButton(
                        text = stringResource(R.string.update_install),
                        onClick = onInstallReady,
                    )
                } else {
                    UpdatePrimaryButton(
                        text = stringResource(R.string.update_permission_button),
                        onClick = { openInstallPermission() },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            is UpdateUiState.Installing -> {
                Text(
                    text = stringResource(R.string.update_installing, current.info.version),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RecoveryCyan,
                )
                Spacer(modifier = Modifier.height(8.dp))
                UpdateSecondaryButton(
                    text = stringResource(R.string.update_reopen_installer),
                    onClick = onInstallReady,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            is UpdateUiState.Failed -> {
                Text(
                    text = current.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PeakCrimson,
                )
                if (current.info != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpdatePrimaryButton(
                        text = stringResource(R.string.update_retry),
                        onClick = { onDownload(current.info) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        UpdateSecondaryButton(
            text = stringResource(R.string.update_check),
            onClick = onCheck,
            enabled = state !is UpdateUiState.Checking &&
                state !is UpdateUiState.Downloading &&
                state !is UpdateUiState.ReadyToInstall &&
                state !is UpdateUiState.Installing,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.update_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

@Composable
private fun UpdatePrimaryButton(
    text: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = RecoveryCyan,
            contentColor = ObsidianBg,
        ),
    ) {
        Text(text = text)
    }
}

@Composable
private fun UpdateSecondaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = RecoveryCyan),
        border = BorderStroke(1.dp, RecoveryCyan.copy(alpha = 0.6f)),
    ) {
        Text(text = text)
    }
}

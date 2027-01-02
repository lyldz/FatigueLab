package com.fatiguelab.app.ui.screens.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.navigation.FatigueLabScreen
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.ScreenHeader
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.screens.placeholders.placeholderDescriptionRes
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold

/**
 * Alt çubuktaki `Gelişim` sekmesinin giriş noktası: aktif analiz ekranları ve
 * Aşama 6'da gelecek kuvvet ekranlarına giden kartlar.
 */
@Composable
fun ProgressScreen(
    onOpenScreen: (FatigueLabScreen) -> Unit,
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
            title = stringResource(R.string.progress_title),
            subtitle = stringResource(R.string.progress_subtitle),
        )
        ProgressCard(
            title = FatigueLabScreen.MUSCLE_MAP.titleTr,
            description = stringResource(R.string.muscle_map_subtitle),
            badge = null,
            accent = RecoveryCyan,
            onClick = { onOpenScreen(FatigueLabScreen.MUSCLE_MAP) },
        )
        ProgressCard(
            title = FatigueLabScreen.PERIOD_COMPARE.titleTr,
            description = stringResource(R.string.progress_period_desc),
            badge = null,
            accent = RecoveryCyan,
            onClick = { onOpenScreen(FatigueLabScreen.PERIOD_COMPARE) },
        )
        SectionTitle(text = "Kuvvet")
        for (screen in STAGE_6_SCREENS) {
            ProgressCard(
                title = screen.titleTr,
                description = stringResource(placeholderDescriptionRes(screen)),
                badge = stringResource(R.string.progress_stage6_badge),
                accent = WarmGold,
                onClick = { onOpenScreen(screen) },
            )
        }
    }
}

@Composable
private fun ProgressCard(
    title: String,
    description: String,
    badge: String?,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    LabCard(
        modifier = Modifier.clickable(onClick = onClick),
        accentColor = accent,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite,
                modifier = Modifier.weight(1f),
            )
            if (badge != null) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.progress_open),
            style = MaterialTheme.typography.labelMedium,
            color = accent,
        )
    }
}

private val STAGE_6_SCREENS = listOf(
    FatigueLabScreen.VOLUME_FREQUENCY,
    FatigueLabScreen.PERSONAL_RECORDS,
    FatigueLabScreen.STRENGTH_PROGRESS,
    FatigueLabScreen.STRENGTH_STANDARDS,
)

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Gelişim")
@Composable
private fun ProgressScreenPreview() {
    FatigueLabTheme {
        ProgressScreen(onOpenScreen = {})
    }
}

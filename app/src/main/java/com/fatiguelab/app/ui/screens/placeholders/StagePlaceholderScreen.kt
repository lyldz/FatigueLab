package com.fatiguelab.app.ui.screens.placeholders

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.navigation.FatigueLabScreen
import com.fatiguelab.app.domain.navigation.ScreenStage
import com.fatiguelab.app.ui.components.LabCard
import com.fatiguelab.app.ui.components.SectionTitle
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold

/** Aşama 6/7 ekranları için ekran başlığına özel açıklama. */
@StringRes
fun placeholderDescriptionRes(screen: FatigueLabScreen): Int = when (screen) {
    FatigueLabScreen.VOLUME_FREQUENCY -> R.string.placeholder_stage6_volume
    FatigueLabScreen.PERSONAL_RECORDS -> R.string.placeholder_stage6_pr
    FatigueLabScreen.STRENGTH_PROGRESS -> R.string.placeholder_stage6_progress
    FatigueLabScreen.STRENGTH_STANDARDS -> R.string.placeholder_stage6_standards
    FatigueLabScreen.HIIT -> R.string.placeholder_stage7_hiit
    FatigueLabScreen.RACES -> R.string.placeholder_stage7_races
    else -> R.string.common_loading
}

/**
 * Aşama 6 (Kuvvet) ve Aşama 7 (HIIT / Yarışlar) ekranlarının ortak, temiz
 * yer tutucu route'u. Gerçek içerik geldiğinde yalnızca ilgili route'un
 * composable'ı değiştirilir; navigasyon ve sayfa düzeni korunur.
 */
@Composable
fun StagePlaceholderScreen(
    screen: FatigueLabScreen,
    modifier: Modifier = Modifier,
) {
    val stage = screen.stage ?: ScreenStage.STAGE_6
    val accent = when (stage) {
        ScreenStage.STAGE_6 -> RecoveryCyan
        ScreenStage.STAGE_7 -> WarmGold
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(accent.copy(alpha = 0.12f))
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = stringResource(
                    if (stage == ScreenStage.STAGE_6) {
                        R.string.placeholder_stage6_badge
                    } else {
                        R.string.placeholder_stage7_badge
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
        }
        Text(
            text = screen.titleTr,
            style = MaterialTheme.typography.headlineMedium,
            color = IceWhite,
        )
        LabCard(accentColor = accent) {
            SectionTitle(
                text = stringResource(
                    if (stage == ScreenStage.STAGE_6) {
                        R.string.placeholder_stage6_message
                    } else {
                        R.string.placeholder_stage7_message
                    },
                    screen.titleTr,
                ),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(placeholderDescriptionRes(screen)),
                style = MaterialTheme.typography.bodyLarge,
                color = IceWhite,
            )
        }
        Text(
            text = stringResource(
                if (stage == ScreenStage.STAGE_6) {
                    R.string.placeholder_stage6_note
                } else {
                    R.string.placeholder_stage7_note
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Aşama 6 Yer Tutucu")
@Composable
private fun StagePlaceholderPreview() {
    FatigueLabTheme {
        StagePlaceholderScreen(screen = FatigueLabScreen.VOLUME_FREQUENCY)
    }
}

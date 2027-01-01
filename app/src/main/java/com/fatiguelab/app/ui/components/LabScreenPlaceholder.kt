package com.fatiguelab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray

/**
 * Aşama 1'deki dört ana ekranın ortak, OLED koyu temalı yer tutucu düzeni.
 */
@Composable
fun LabScreenPlaceholder(
    badge: String,
    title: String,
    description: String,
    note: String,
    modifier: Modifier = Modifier,
    accentColor: Color = RecoveryCyan,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(accentColor.copy(alpha = 0.12f))
                .border(
                    width = 1.dp,
                    color = accentColor.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(percent = 50),
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = IceWhite,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = TitaniumGray,
        )

        Spacer(modifier = Modifier.height(28.dp))

        HorizontalDivider(
            thickness = 1.dp,
            color = LabGridBorder,
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = TitaniumGray,
        )
    }
}

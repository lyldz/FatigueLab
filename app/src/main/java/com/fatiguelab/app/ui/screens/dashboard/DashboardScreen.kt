package com.fatiguelab.app.ui.screens.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.fatiguelab.app.R
import com.fatiguelab.app.ui.components.LabScreenPlaceholder
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.RecoveryCyan

@Composable
fun DashboardScreen(modifier: Modifier = Modifier) {
    LabScreenPlaceholder(
        badge = stringResource(R.string.stage_badge),
        title = stringResource(R.string.dashboard_title),
        description = stringResource(R.string.dashboard_description),
        note = stringResource(R.string.stage_placeholder_note),
        accentColor = RecoveryCyan,
        modifier = modifier,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Antrenman")
@Composable
private fun DashboardScreenPreview() {
    FatigueLabTheme {
        DashboardScreen()
    }
}

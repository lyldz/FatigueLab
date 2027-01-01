package com.fatiguelab.app.ui.screens.analytics

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.fatiguelab.app.R
import com.fatiguelab.app.ui.components.LabScreenPlaceholder
import com.fatiguelab.app.ui.theme.AdaptationGreen
import com.fatiguelab.app.ui.theme.FatigueLabTheme

@Composable
fun AnalyticsScreen(modifier: Modifier = Modifier) {
    LabScreenPlaceholder(
        badge = stringResource(R.string.stage_badge),
        title = stringResource(R.string.analytics_title),
        description = stringResource(R.string.analytics_description),
        note = stringResource(R.string.stage_placeholder_note),
        accentColor = AdaptationGreen,
        modifier = modifier,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Analiz")
@Composable
private fun AnalyticsScreenPreview() {
    FatigueLabTheme {
        AnalyticsScreen()
    }
}

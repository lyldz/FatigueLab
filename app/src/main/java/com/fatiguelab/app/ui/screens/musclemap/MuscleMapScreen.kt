package com.fatiguelab.app.ui.screens.musclemap

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.fatiguelab.app.R
import com.fatiguelab.app.ui.components.LabScreenPlaceholder
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.ThermalAmber

@Composable
fun MuscleMapScreen(modifier: Modifier = Modifier) {
    LabScreenPlaceholder(
        badge = stringResource(R.string.stage_badge),
        title = stringResource(R.string.muscle_map_title),
        description = stringResource(R.string.muscle_map_description),
        note = stringResource(R.string.stage_placeholder_note),
        accentColor = ThermalAmber,
        modifier = modifier,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "Kas Haritası")
@Composable
private fun MuscleMapScreenPreview() {
    FatigueLabTheme {
        MuscleMapScreen()
    }
}

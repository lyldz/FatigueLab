package com.fatiguelab.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * FatigueLab'ın OLED koyu renk şeması. Zemin tamamen koyu (ObsidianBg),
 * yüzeyler DeepSlateSurface, vurgular ise termal skaladan gelir.
 */
val FatigueLabDarkColorScheme = darkColorScheme(
    primary = RecoveryCyan,
    onPrimary = ObsidianBg,
    primaryContainer = RecoveryCyanContainer,
    onPrimaryContainer = RecoveryCyan,
    inversePrimary = RecoveryCyan,
    secondary = WarmGold,
    onSecondary = ObsidianBg,
    secondaryContainer = WarmGoldContainer,
    onSecondaryContainer = WarmGold,
    tertiary = AdaptationGreen,
    onTertiary = ObsidianBg,
    tertiaryContainer = AdaptationGreenContainer,
    onTertiaryContainer = AdaptationGreen,
    background = ObsidianBg,
    onBackground = IceWhite,
    surface = DeepSlateSurface,
    onSurface = IceWhite,
    surfaceVariant = SlateContainer,
    onSurfaceVariant = TitaniumGray,
    surfaceTint = RecoveryCyan,
    surfaceBright = SlateContainer,
    surfaceDim = ObsidianBg,
    surfaceContainer = DeepSlateSurface,
    surfaceContainerHigh = SlateContainer,
    surfaceContainerHighest = SlateContainerHighest,
    surfaceContainerLow = SlateContainerLow,
    surfaceContainerLowest = ObsidianBg,
    inverseSurface = IceWhite,
    inverseOnSurface = ObsidianBg,
    error = PeakCrimson,
    onError = IceWhite,
    errorContainer = PeakCrimsonContainer,
    onErrorContainer = PeakCrimson,
    outline = LabGridBorder,
    outlineVariant = LabGridBorder,
    scrim = Color(0xFF000000),
)

/**
 * FatigueLab uygulama teması.
 *
 * Uygulama yalnızca OLED koyu temayı destekler; [dynamicColor] varsayılan olarak
 * kapalıdır (`false`), böylece cihazın duvar kağıdından bağımsız olarak marka
 * renkleri korunur.
 */
@Composable
fun FatigueLabTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        else -> FatigueLabDarkColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            // Edge-to-edge koyu sistem çubukları: açık renkli içerik ve şeffaf bar.
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FatigueLabTypography,
        content = content,
    )
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

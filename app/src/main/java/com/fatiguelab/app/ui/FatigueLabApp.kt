package com.fatiguelab.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fatiguelab.app.R
import com.fatiguelab.app.ui.screens.analytics.AnalyticsScreen
import com.fatiguelab.app.ui.screens.dashboard.DashboardScreen
import com.fatiguelab.app.ui.screens.musclemap.MuscleMapScreen
import com.fatiguelab.app.ui.screens.settings.SettingsScreen
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray

/**
 * Alt gezinme çubuğundaki dört ana sekme.
 */
sealed class FatigueLabDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    data object Workout : FatigueLabDestination(
        route = "workout",
        labelRes = R.string.nav_workout,
        iconRes = R.drawable.ic_nav_workout,
    )

    data object MuscleMap : FatigueLabDestination(
        route = "muscle_map",
        labelRes = R.string.nav_muscle_map,
        iconRes = R.drawable.ic_nav_muscle_map,
    )

    data object Analytics : FatigueLabDestination(
        route = "analytics",
        labelRes = R.string.nav_analytics,
        iconRes = R.drawable.ic_nav_analytics,
    )

    data object Settings : FatigueLabDestination(
        route = "settings",
        labelRes = R.string.nav_settings,
        iconRes = R.drawable.ic_nav_settings,
    )

    companion object {
        val bottomBarDestinations: List<FatigueLabDestination> = listOf(
            Workout,
            MuscleMap,
            Analytics,
            Settings,
        )
    }
}

@Composable
fun FatigueLabApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        containerColor = ObsidianBg,
        contentColor = IceWhite,
        bottomBar = {
            FatigueLabBottomBar(
                destinations = FatigueLabDestination.bottomBarDestinations,
                currentRoute = currentRoute,
                onNavigate = { destination ->
                    navController.navigate(destination.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        },
    ) { innerPadding ->
        // innerPadding; durum çubuğu ve alt gezinme çubuğu boşluklarını içerir.
        NavHost(
            navController = navController,
            startDestination = FatigueLabDestination.Workout.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(FatigueLabDestination.Workout.route) { DashboardScreen() }
            composable(FatigueLabDestination.MuscleMap.route) { MuscleMapScreen() }
            composable(FatigueLabDestination.Analytics.route) { AnalyticsScreen() }
            composable(FatigueLabDestination.Settings.route) { SettingsScreen() }
        }
    }
}

@Composable
private fun FatigueLabBottomBar(
    destinations: List<FatigueLabDestination>,
    currentRoute: String?,
    onNavigate: (FatigueLabDestination) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DeepSlateSurface),
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = LabGridBorder,
        )
        NavigationBar(
            containerColor = DeepSlateSurface,
            contentColor = TitaniumGray,
            tonalElevation = 0.dp,
        ) {
            destinations.forEach { destination ->
                val selected = currentRoute == destination.route
                val label = stringResource(destination.labelRes)

                NavigationBarItem(
                    selected = selected,
                    onClick = { onNavigate(destination) },
                    icon = {
                        Icon(
                            painter = painterResource(destination.iconRes),
                            contentDescription = label,
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = RecoveryCyan,
                        selectedTextColor = RecoveryCyan,
                        indicatorColor = RecoveryCyan.copy(alpha = 0.14f),
                        unselectedIconColor = TitaniumGray,
                        unselectedTextColor = TitaniumGray,
                    ),
                    alwaysShowLabel = true,
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14, name = "FatigueLab Ana İskelet")
@Composable
private fun FatigueLabAppPreview() {
    FatigueLabTheme {
        FatigueLabApp()
    }
}

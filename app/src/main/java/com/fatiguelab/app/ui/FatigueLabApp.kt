package com.fatiguelab.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fatiguelab.app.R
import com.fatiguelab.app.domain.navigation.BottomTab
import com.fatiguelab.app.domain.navigation.DrawerContent
import com.fatiguelab.app.domain.navigation.FatigueLabScreen
import com.fatiguelab.app.ui.UpdateViewModel
import com.fatiguelab.app.ui.components.LabDivider
import com.fatiguelab.app.ui.components.LabScreenContainer
import com.fatiguelab.app.ui.components.LoadingState
import com.fatiguelab.app.ui.screens.musclemap.MuscleMapRoute
import com.fatiguelab.app.ui.screens.onboarding.OnboardingRoute
import com.fatiguelab.app.ui.screens.overview.OverviewRoute
import com.fatiguelab.app.ui.screens.periodcompare.PeriodCompareRoute
import com.fatiguelab.app.ui.screens.personalrecords.PersonalRecordsRoute
import com.fatiguelab.app.ui.screens.progress.ProgressHubRoute
import com.fatiguelab.app.ui.screens.hiit.HiitRoute
import com.fatiguelab.app.ui.screens.races.RacesRoute
import com.fatiguelab.app.ui.screens.settings.AboutRoute
import com.fatiguelab.app.ui.screens.settings.ExerciseAliasesRoute
import com.fatiguelab.app.ui.screens.settings.SettingsRoute
import com.fatiguelab.app.ui.screens.strengthprogress.StrengthProgressRoute
import com.fatiguelab.app.ui.screens.strengthstandards.StrengthStandardsRoute
import com.fatiguelab.app.ui.screens.trainingload.TrainingLoadRoute
import com.fatiguelab.app.ui.screens.volumefrequency.VolumeFrequencyRoute
import com.fatiguelab.app.ui.screens.workouts.WorkoutsRoute
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.TitaniumGray
import kotlinx.coroutines.launch

/**
 * Uygulama kabuğu: ilk açılış kapısı (Onboarding) → 4 sekmeli alt çubuk +
 * 3 başlıklı 11 ekranlı Drawer + Aşama 5 ekranları.
 */
@Composable
fun FatigueLabApp() {
    val context = LocalContext.current
    val updateViewModel: UpdateViewModel = viewModel(factory = UpdateViewModel.factory(context))
    FatigueLabApp(updateViewModel)
}

@Composable
fun FatigueLabApp(updateViewModel: UpdateViewModel) {
    val context = LocalContext.current
    val shellViewModel: AppShellViewModel = viewModel(
        factory = AppShellViewModel.factory(context),
    )
    val shellState by shellViewModel.uiState.collectAsStateWithLifecycle()
    when {
        shellState.isLoading -> LabScreenContainer {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                LoadingState(message = stringResource(R.string.common_loading))
            }
        }

        shellState.needsOnboarding -> OnboardingRoute()
        else -> FatigueLabScaffold(
            shellState = shellState,
            onRefreshModuleRecords = shellViewModel::refreshModuleRecords,
            updateViewModel = updateViewModel,
        )
    }
}

/**
 * Drawer + üst çubuk + alt sekmeler + NavHost iskeleti.
 * Preview ve testlerde durum dışarıdan verilebilir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FatigueLabScaffold(
    shellState: AppShellUiState,
    onRefreshModuleRecords: () -> Unit = {},
    modifier: Modifier = Modifier,
    updateViewModel: UpdateViewModel? = null,
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentScreen = FatigueLabScreen.fromRoute(currentRoute)
    val drawerContent = shellState.drawerContent
    val canGoBack = navController.previousBackStackEntry != null
    val isSubScreen = currentScreen == FatigueLabScreen.EXERCISE_ALIASES ||
        currentScreen == FatigueLabScreen.ABOUT

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        modifier = modifier,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(310.dp),
                drawerContainerColor = DeepSlateSurface,
                drawerContentColor = IceWhite,
            ) {
                DrawerPanel(
                    content = drawerContent,
                    currentScreen = currentScreen,
                    isDemoMode = shellState.preferences.demoModeEnabled,
                    onSelectScreen = { screen ->
                        scope.launch { drawerState.close() }
                        navigateToScreen(navController, screen)
                    },
                )
            }
        },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentColor = IceWhite,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = currentScreen?.titleTr ?: stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = IceWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (isSubScreen && canGoBack) {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_back),
                                    contentDescription = stringResource(R.string.common_back),
                                    tint = IceWhite,
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    onRefreshModuleRecords()
                                    scope.launch { drawerState.open() }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_menu),
                                    contentDescription = stringResource(R.string.common_drawer_open),
                                    tint = IceWhite,
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ObsidianBg,
                        titleContentColor = IceWhite,
                        navigationIconContentColor = IceWhite,
                    ),
                )
            },
            bottomBar = {
                FatigueLabBottomBar(
                    currentScreen = currentScreen,
                    onSelectTab = { tab ->
                        navigateToScreen(navController, tab.screen)
                    },
                )
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = FatigueLabScreen.OVERVIEW.route,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                enterTransition = {
                    fadeIn(tween(NavigationTransitions.DURATION_MS)) +
                        slideInHorizontally(
                            animationSpec = tween(NavigationTransitions.DURATION_MS),
                            initialOffsetX = { fullWidth -> fullWidth / 10 },
                        )
                },
                exitTransition = {
                    fadeOut(tween(NavigationTransitions.EXIT_MS))
                },
                popEnterTransition = {
                    fadeIn(tween(NavigationTransitions.DURATION_MS))
                },
                popExitTransition = {
                    fadeOut(tween(NavigationTransitions.EXIT_MS))
                },
            ) {
                composable(FatigueLabScreen.OVERVIEW.route) {
                    OverviewRoute(
                        onOpenMuscleMap = {
                            navigateToScreen(navController, FatigueLabScreen.MUSCLE_MAP)
                        },
                    )
                }
                composable(FatigueLabScreen.TRAINING_LOAD.route) { TrainingLoadRoute() }
                composable(FatigueLabScreen.WORKOUTS.route) { WorkoutsRoute() }
                composable(FatigueLabScreen.RACES.route) {
                    RacesRoute()
                }
                composable(FatigueLabScreen.PERIOD_COMPARE.route) { PeriodCompareRoute() }
                composable(FatigueLabScreen.VOLUME_FREQUENCY.route) { VolumeFrequencyRoute() }
                composable(FatigueLabScreen.MUSCLE_MAP.route) { MuscleMapRoute() }
                composable(FatigueLabScreen.PERSONAL_RECORDS.route) { PersonalRecordsRoute() }
                composable(FatigueLabScreen.STRENGTH_PROGRESS.route) { StrengthProgressRoute() }
                composable(FatigueLabScreen.STRENGTH_STANDARDS.route) {
                    StrengthStandardsRoute(
                        onOpenSettings = {
                            navigateToScreen(navController, FatigueLabScreen.SETTINGS)
                        },
                    )
                }
                composable(FatigueLabScreen.HIIT.route) {
                    HiitRoute()
                }
                composable(FatigueLabScreen.PROGRESS.route) {
                    ProgressHubRoute(
                        onOpenScreen = { screen -> navigateToScreen(navController, screen) },
                    )
                }
                composable(FatigueLabScreen.SETTINGS.route) {
                    SettingsRoute(
                        onOpenAliases = {
                            navigateToScreen(navController, FatigueLabScreen.EXERCISE_ALIASES)
                        },
                        onOpenAbout = {
                            navigateToScreen(navController, FatigueLabScreen.ABOUT)
                        },
                        updateViewModel = updateViewModel,
                    )
                }
                composable(FatigueLabScreen.EXERCISE_ALIASES.route) {
                    ExerciseAliasesRoute(
                        onBack = {
                            if (!navController.popBackStack()) {
                                navigateToScreen(navController, FatigueLabScreen.SETTINGS)
                            }
                        },
                    )
                }
                composable(FatigueLabScreen.ABOUT.route) {
                    AboutRoute(
                        onBack = {
                            if (!navController.popBackStack()) {
                                navigateToScreen(navController, FatigueLabScreen.SETTINGS)
                            }
                        },
                        updateViewModel = updateViewModel,
                    )
                }
            }
        }
    }
}

/** Drawer içeriği: 3 kategori başlığı + 11 ekran + alt bölüm (Ayarlar, Hakkında). */
@Composable
private fun DrawerPanel(
    content: DrawerContent,
    currentScreen: FatigueLabScreen?,
    isDemoMode: Boolean,
    onSelectScreen: (FatigueLabScreen) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 18.dp, bottom = 12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = IceWhite,
            )
            Text(
                text = if (isDemoMode) "Demo Modu" else "Liftosaur API",
                style = MaterialTheme.typography.labelSmall,
                color = RecoveryCyan,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            for (section in content.sections) {
                Text(
                    text = section.category.titleTr.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TitaniumGray,
                    modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                )
                for (screen in section.screens) {
                    DrawerNavigationRow(
                        screen = screen,
                        selected = currentScreen == screen,
                        onClick = { onSelectScreen(screen) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            LabDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(modifier = Modifier.height(8.dp))
            for (screen in content.footer) {
                DrawerNavigationRow(
                    screen = screen,
                    selected = currentScreen == screen,
                    onClick = { onSelectScreen(screen) },
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DrawerNavigationRow(
    screen: FatigueLabScreen,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = screen.titleTr,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected) RecoveryCyan else IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        selected = selected,
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = RecoveryCyan.copy(alpha = 0.14f),
            selectedTextColor = RecoveryCyan,
            unselectedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
            unselectedTextColor = IceWhite,
        ),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 1.dp),
    )
}

@Composable
private fun FatigueLabBottomBar(
    currentScreen: FatigueLabScreen?,
    onSelectTab: (BottomTab) -> Unit,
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
            BottomTab.entries.forEach { tab ->
                val selected = currentScreen?.bottomTab == tab
                val label = stringResource(labelResFor(tab))
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            painter = painterResource(iconResFor(tab)),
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

@StringRes
private fun labelResFor(tab: BottomTab): Int = when (tab) {
    BottomTab.OVERVIEW -> R.string.nav_overview
    BottomTab.WORKOUTS -> R.string.nav_workouts
    BottomTab.MUSCLE_MAP -> R.string.nav_muscle_map
    BottomTab.PROGRESS -> R.string.nav_progress
}

@DrawableRes
private fun iconResFor(tab: BottomTab): Int = when (tab) {
    BottomTab.OVERVIEW -> R.drawable.ic_nav_overview
    BottomTab.WORKOUTS -> R.drawable.ic_nav_workout
    BottomTab.MUSCLE_MAP -> R.drawable.ic_nav_muscle_map
    BottomTab.PROGRESS -> R.drawable.ic_nav_progress
}

/** Alt sekme ise sekme yığını davranışıyla, değilse normal yığınla gider. */
internal fun navigateToScreen(
    navController: NavHostController,
    screen: FatigueLabScreen,
) {
    if (screen.bottomTab != null) {
        navController.navigate(screen.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    } else {
        navController.navigate(screen.route) {
            launchSingleTop = true
        }
    }
}

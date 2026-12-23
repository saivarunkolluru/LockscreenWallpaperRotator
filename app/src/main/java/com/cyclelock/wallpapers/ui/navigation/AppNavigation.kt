package com.cyclelock.wallpapers.ui.navigation

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cyclelock.wallpapers.ui.MainUiState
import com.cyclelock.wallpapers.ui.MainViewModel
import com.cyclelock.wallpapers.ui.screens.DashboardScreen
import com.cyclelock.wallpapers.ui.screens.HistoryScreen
import com.cyclelock.wallpapers.ui.screens.OnboardingScreen
import com.cyclelock.wallpapers.ui.screens.SettingsScreen
import com.cyclelock.wallpapers.ui.screens.WallpaperPoolScreen
import com.cyclelock.wallpapers.util.PermissionUtils

sealed class AppDestination(val route: String, val label: String, val icon: ImageVector) {
    data object Dashboard : AppDestination("dashboard", "Home", Icons.Rounded.Dashboard)
    data object Pool : AppDestination("pool", "Pool", Icons.Rounded.Collections)
    data object Settings : AppDestination("settings", "Settings", Icons.Rounded.Settings)
    data object History : AppDestination("history", "History", Icons.Rounded.History)

    companion object {
        val bottomTabs = listOf(Dashboard, Pool, Settings, History)
    }
}

@Composable
fun CycleLockAppScaffold(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showOnboardingManually by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val requestBatteryOptimization = {
        try {
            context.startActivity(PermissionUtils.createBatteryOptimizationIntent(context))
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(PermissionUtils.createBatterySettingsFallbackIntent())
            } catch (_: Exception) {
                // Ignore if device lacks battery settings activity
            }
        } catch (_: SecurityException) {
            try {
                context.startActivity(PermissionUtils.createBatterySettingsFallbackIntent())
            } catch (_: Exception) {
                // Ignore
            }
        }
    }

    val openNotificationSettings = {
        try {
            context.startActivity(PermissionUtils.createNotificationSettingsIntent(context))
        } catch (_: Exception) {
            // Ignore on restricted OEMs
        }
    }

    val requestNotificationPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !PermissionUtils.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    val requestLegacyStorageIfNeeded = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
            !PermissionUtils.hasLegacyStoragePermission(context)
        ) {
            legacyStorageLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    if (!uiState.settingsLoaded) {
        return
    }

    if (!uiState.settings.onboardingCompleted || showOnboardingManually) {
        OnboardingScreen(
            permissions = uiState.permissions,
            poolCount = uiState.wallpapers.size,
            onRequestNotificationPermission = requestNotificationPermission,
            onRequestBatteryOptimization = requestBatteryOptimization,
            onRequestLegacyStorageIfNeeded = requestLegacyStorageIfNeeded,
            onImportPhotos = viewModel::importWallpapers,
            onLoadSamplePack = viewModel::loadSampleWallpapers,
            onComplete = {
                showOnboardingManually = false
                viewModel.completeOnboarding()
            }
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val navigateTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                AppDestination.bottomTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = { navigateTab(tab.route) },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = AppDestination.Dashboard.route
            ) {
                composable(AppDestination.Dashboard.route) {
                    DashboardScreen(
                        uiState = uiState,
                        onToggleRotation = viewModel::toggleRotation,
                        onNextWallpaper = viewModel::skipToNextWallpaper,
                        onLoadSamples = viewModel::loadSampleWallpapers,
                        onOpenPool = { navigateTab(AppDestination.Pool.route) },
                        onOpenSettings = { navigateTab(AppDestination.Settings.route) },
                        onOpenOnboarding = { showOnboardingManually = true },
                        onRequestBatteryOptimization = requestBatteryOptimization,
                        onRequestNotificationPermission = requestNotificationPermission
                    )
                }

                composable(AppDestination.Pool.route) {
                    WallpaperPoolScreen(
                        uiState = uiState,
                        onImportUris = viewModel::importWallpapers,
                        onLoadSamples = viewModel::loadSampleWallpapers,
                        onDeleteIds = viewModel::deleteWallpapers,
                        onMoveWallpaper = viewModel::moveWallpaper,
                        onApplyNow = viewModel::applySpecificWallpaper,
                        onUpdateCropMode = viewModel::updateWallpaperCropMode
                    )
                }

                composable(AppDestination.Settings.route) {
                    SettingsScreen(
                        uiState = uiState,
                        onRotationModeChange = viewModel::setRotationMode,
                        onAvoidRepeatChange = viewModel::setAvoidImmediateRepeat,
                        onTargetScreenChange = viewModel::setTargetScreen,
                        onSwitchFrequencyChange = viewModel::setSwitchFrequency,
                        onTimedIntervalChange = viewModel::setTimedIntervalMinutes,
                        onDefaultCropModeChange = viewModel::setDefaultCropMode,
                        onPersistentNotificationChange = viewModel::setPersistentNotificationEnabled,
                        onThemeModeChange = viewModel::setThemeMode,
                        onDynamicColorsChange = viewModel::setDynamicColors,
                        onRequestBatteryOptimization = requestBatteryOptimization,
                        onOpenNotificationSettings = openNotificationSettings,
                        onOpenOnboarding = { showOnboardingManually = true }
                    )
                }

                composable(AppDestination.History.route) {
                    HistoryScreen(
                        uiState = uiState,
                        onClearHistory = viewModel::clearHistory
                    )
                }
            }
        }
    }
}

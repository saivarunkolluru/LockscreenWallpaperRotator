package com.cyclelock.wallpapers.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.ui.MainUiState
import com.cyclelock.wallpapers.ui.components.LockscreenPreviewCard
import com.cyclelock.wallpapers.ui.components.StatusPill
import com.cyclelock.wallpapers.util.TimeFormatters

@Composable
fun DashboardScreen(
    uiState: MainUiState,
    onToggleRotation: (Boolean) -> Unit,
    onNextWallpaper: () -> Unit,
    onLoadSamples: () -> Unit,
    onOpenPool: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val settings = uiState.settings
    val isActive = settings.isEnabled
    val missingCount = uiState.wallpapers.count { it.isMissing }
    val heroContainer by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(320),
        label = "hero_toggle_color"
    )
    val heroBorder by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(320),
        label = "hero_border_color"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CycleLock",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Lockscreen Wallpaper Rotator",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = if (isActive) "Active" else "Paused",
                    active = isActive
                )
            }
        }

        // Big Master Toggle Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = heroContainer,
                border = BorderStroke(1.dp, heroBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleRotation(!isActive) }
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Lockscreen Rotation",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isActive) {
                                when (settings.switchFrequency) {
                                    SwitchFrequency.EVERY_SCREEN_LOCK -> "Ready — switches automatically on screen off"
                                    SwitchFrequency.EVERY_UNLOCK -> "Ready — switches each time you unlock"
                                    SwitchFrequency.TIMED_INTERVAL -> "Scheduled — ${TimeFormatters.formatIntervalLabel(settings.timedIntervalMinutes)}"
                                }
                            } else {
                                "Paused — tap to start automatic switching"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isActive,
                        onCheckedChange = onToggleRotation,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                            checkedTrackColor = MaterialTheme.colorScheme.secondary
                        )
                    )
                }
            }
        }

        // Current Lockscreen Preview Card
        item {
            LockscreenPreviewCard(
                wallpaper = uiState.currentWallpaper,
                isBusy = uiState.isBusyRotating,
                hasPool = uiState.wallpapers.isNotEmpty(),
                onNextWallpaper = onNextWallpaper,
                onOpenPool = onOpenPool
            )
        }

        // Optional quick sample pack nudge when pool is empty
        if (uiState.wallpapers.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Try it instantly",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Load 6 curated high-res wallpapers",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onLoadSamples) {
                            Text("Load Pack")
                        }
                    }
                }
            }
        }

        // Quick Stats Card
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                QuickStatTile(
                    icon = Icons.Rounded.Collections,
                    label = "Wallpapers",
                    value = uiState.wallpapers.size.toString(),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenPool() }
                )
                QuickStatTile(
                    icon = if (settings.rotationMode == RotationMode.SHUFFLE) {
                        Icons.Rounded.Shuffle
                    } else {
                        Icons.Rounded.SortByAlpha
                    },
                    label = "Mode",
                    value = settings.rotationMode.label,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenSettings() }
                )
                QuickStatTile(
                    icon = Icons.Rounded.Schedule,
                    label = "Last Change",
                    value = TimeFormatters.formatRelative(settings.lastChangedAtMillis),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // System Status & Permissions Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Background Health",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onOpenOnboarding) {
                            Text("Setup Guide")
                        }
                    }

                    val serviceOk = !settings.isEnabled ||
                        uiState.isServiceRunning ||
                        settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL
                    HealthRow(
                        icon = if (serviceOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        title = "Background Listener",
                        subtitle = when {
                            !settings.isEnabled -> "Idle until rotation is enabled"
                            settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL && !uiState.isServiceRunning ->
                                "Scheduled via WorkManager"
                            uiState.isServiceRunning -> "Foreground service running"
                            else -> "Tap to restart service"
                        },
                        healthy = uiState.isServiceRunning ||
                            (settings.isEnabled && settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL),
                        neutral = !settings.isEnabled,
                        onClick = onOpenSettings
                    )

                    HealthRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Notifications (Android 13+)",
                        subtitle = if (uiState.permissions.notificationsGranted) {
                            "Allowed — silent service notification ready"
                        } else {
                            "Required for reliable foreground service"
                        },
                        healthy = uiState.permissions.notificationsGranted,
                        neutral = false,
                        onClick = onRequestNotificationPermission
                    )

                    HealthRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = "Battery Optimization",
                        subtitle = if (uiState.permissions.batteryOptimizationIgnored) {
                            "Unrestricted — protected from background kill"
                        } else {
                            "Tap to exempt CycleLock from battery limits"
                        },
                        healthy = uiState.permissions.batteryOptimizationIgnored,
                        neutral = false,
                        onClick = onRequestBatteryOptimization
                    )

                    if (missingCount > 0) {
                        HealthRow(
                            icon = Icons.Rounded.WarningAmber,
                            title = "$missingCount unreadable wallpaper${if (missingCount == 1) "" else "s"}",
                            subtitle = "Skipped automatically — open pool to remove",
                            healthy = false,
                            neutral = false,
                            onClick = onOpenPool
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun QuickStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HealthRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    healthy: Boolean,
    neutral: Boolean,
    onClick: () -> Unit
) {
    val tint = when {
        neutral -> MaterialTheme.colorScheme.onSurfaceVariant
        healthy -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.tertiary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

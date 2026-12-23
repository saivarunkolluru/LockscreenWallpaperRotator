package com.cyclelock.wallpapers.ui.screens

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.data.model.TargetScreen
import com.cyclelock.wallpapers.data.model.ThemeMode
import com.cyclelock.wallpapers.data.model.WallpaperCropMode
import com.cyclelock.wallpapers.ui.MainUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onRotationModeChange: (RotationMode) -> Unit,
    onAvoidRepeatChange: (Boolean) -> Unit,
    onTargetScreenChange: (TargetScreen) -> Unit,
    onSwitchFrequencyChange: (SwitchFrequency) -> Unit,
    onTimedIntervalChange: (Int) -> Unit,
    onDefaultCropModeChange: (WallpaperCropMode) -> Unit,
    onPersistentNotificationChange: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorsChange: (Boolean) -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenOnboarding: () -> Unit
) {
    val settings = uiState.settings

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Customize rotation order, target screen, and battery resilience",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Rotation Mode
        item {
            SettingsCard(title = "Rotation Mode") {
                RotationMode.entries.forEachIndexed { idx, mode ->
                    RadioOptionRow(
                        title = mode.label,
                        subtitle = mode.subtitle,
                        selected = settings.rotationMode == mode,
                        onClick = { onRotationModeChange(mode) }
                    )
                    if (idx < RotationMode.entries.lastIndex) SubtleDivider()
                }
                if (settings.rotationMode == RotationMode.SHUFFLE) {
                    SubtleDivider()
                    SwitchOptionRow(
                        title = "Avoid immediate repeat",
                        subtitle = "Skip showing the same wallpaper twice in a row",
                        checked = settings.avoidImmediateRepeat,
                        onCheckedChange = onAvoidRepeatChange
                    )
                }
            }
        }

        // Target Screen
        item {
            SettingsCard(title = "Target Screen") {
                TargetScreen.entries.forEachIndexed { idx, target ->
                    RadioOptionRow(
                        title = if (target == TargetScreen.LOCK_ONLY) "${target.label} (Default)" else target.label,
                        subtitle = target.subtitle,
                        selected = settings.targetScreen == target,
                        onClick = { onTargetScreenChange(target) }
                    )
                    if (idx < TargetScreen.entries.lastIndex) SubtleDivider()
                }
            }
        }

        // Switch Frequency
        item {
            SettingsCard(title = "Switch Frequency") {
                SwitchFrequency.entries.forEachIndexed { idx, freq ->
                    RadioOptionRow(
                        title = freq.label,
                        subtitle = freq.subtitle,
                        selected = settings.switchFrequency == freq,
                        onClick = { onSwitchFrequencyChange(freq) }
                    )
                    if (idx < SwitchFrequency.entries.lastIndex) SubtleDivider()
                }

                if (settings.switchFrequency == SwitchFrequency.EVERY_SCREEN_LOCK) {
                    SubtleDivider()
                    Text(
                        text = "Tip: CycleLock pre-renders the next wallpaper ahead of time for an instant swap on lock. If your phone still repaints the lock screen briefly after waking, switch to \"Every Unlock (Zero Flash)\" with Lock Screen Only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                }

                if (settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL) {
                    SubtleDivider()
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Interval duration",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val intervals = listOf(15 to "15m", 60 to "1h", 360 to "6h", 1440 to "24h")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            intervals.forEach { (minutes, label) ->
                                FilterChip(
                                    selected = settings.timedIntervalMinutes == minutes,
                                    onClick = { onTimedIntervalChange(minutes) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Default Fit / Alignment
        item {
            SettingsCard(title = "Default Framing") {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WallpaperCropMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultCropMode == mode,
                            onClick = { onDefaultCropModeChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Text(
                    text = "Applies to newly imported wallpapers. Individual photos can also be adjusted in full-screen preview.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
                )
            }
        }

        // Battery & Background Reliability
        item {
            SettingsCard(title = "Battery & Background") {
                ActionOptionRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Ignore Battery Optimizations",
                    subtitle = if (uiState.permissions.batteryOptimizationIgnored) {
                        "Exempt — background receiver protected"
                    } else {
                        "Recommended so Android won't kill screen lock listener"
                    },
                    onClick = onRequestBatteryOptimization
                )
                SubtleDivider()
                SwitchOptionRow(
                    title = "Persistent notification",
                    subtitle = if (settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL) {
                        "Shows silent quick-skip notification; off uses WorkManager only"
                    } else {
                        "Android requires a silent notification to listen for screen lock events immediately"
                    },
                    checked = settings.persistentNotificationEnabled,
                    onCheckedChange = onPersistentNotificationChange
                )
                SubtleDivider()
                ActionOptionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Notification Preferences",
                    subtitle = "Silence or configure CycleLock's foreground channel",
                    onClick = onOpenNotificationSettings
                )
                SubtleDivider()
                ActionOptionRow(
                    icon = Icons.Rounded.RocketLaunch,
                    title = "Re-open Setup & Permissions",
                    subtitle = "Walk through onboarding checklist again",
                    onClick = onOpenOnboarding
                )
            }
        }

        // Appearance
        item {
            SettingsCard(title = "Appearance") {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SubtleDivider()
                    SwitchOptionRow(
                        title = "Material You dynamic colors",
                        subtitle = "Match app accents to your system wallpaper palette",
                        checked = settings.dynamicColors,
                        onCheckedChange = onDynamicColorsChange,
                        icon = Icons.Rounded.Palette
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column {
                content()
            }
        }
    }
}

@Composable
private fun RadioOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 6.dp)
        ) {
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
    }
}

@Composable
private fun SwitchOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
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
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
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
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun SubtleDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 18.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
}

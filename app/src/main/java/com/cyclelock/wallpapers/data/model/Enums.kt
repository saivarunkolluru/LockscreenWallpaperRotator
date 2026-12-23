package com.cyclelock.wallpapers.data.model

enum class RotationMode(val label: String, val subtitle: String) {
    SHUFFLE("Shuffle", "Pick a random wallpaper each cycle"),
    SEQUENTIAL("Sequential", "Step through your pool in exact order");

    companion object {
        fun fromName(value: String?): RotationMode =
            entries.firstOrNull { it.name == value } ?: SHUFFLE
    }
}

enum class TargetScreen(val label: String, val subtitle: String) {
    LOCK_ONLY("Lock Screen Only", "Keep your home screen wallpaper untouched"),
    LOCK_AND_HOME("Lock & Home Screen", "Apply the same rotating wallpaper to both");

    companion object {
        fun fromName(value: String?): TargetScreen =
            entries.firstOrNull { it.name == value } ?: LOCK_ONLY
    }
}

enum class SwitchFrequency(val label: String, val subtitle: String) {
    EVERY_SCREEN_LOCK("Every Screen Lock", "Instant pre-rendered swap when the screen turns off"),
    EVERY_UNLOCK("Every Unlock (Zero Flash)", "Swaps silently while unlocked so waking never flashes"),
    TIMED_INTERVAL("Timed Interval", "Rotates on a schedule in the background");

    companion object {
        fun fromName(value: String?): SwitchFrequency =
            entries.firstOrNull { it.name == value } ?: EVERY_SCREEN_LOCK
    }
}

enum class WallpaperCropMode(val label: String, val subtitle: String) {
    FILL_CROP("Fill / Crop", "Scale uniformly to fill the entire lock screen"),
    CENTER("Center", "Keep original framing centered on dark backdrop"),
    FIT("Fit", "Show the entire image without cropping edges");

    companion object {
        fun fromName(value: String?): WallpaperCropMode =
            entries.firstOrNull { it.name == value } ?: FILL_CROP
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromName(value: String?): ThemeMode =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

enum class TriggerSource(val label: String) {
    SCREEN_OFF("Screen Lock"),
    USER_PRESENT("Unlock"),
    TIMED_INTERVAL("Scheduled"),
    MANUAL_SKIP("Manual Skip"),
    NOTIFICATION_ACTION("Notification"),
    SET_NOW("Applied Now");

    companion object {
        fun fromName(value: String?): TriggerSource =
            entries.firstOrNull { it.name == value } ?: MANUAL_SKIP
    }
}

data class RotationSettings(
    val isEnabled: Boolean = false,
    val rotationMode: RotationMode = RotationMode.SHUFFLE,
    val avoidImmediateRepeat: Boolean = true,
    val targetScreen: TargetScreen = TargetScreen.LOCK_ONLY,
    val switchFrequency: SwitchFrequency = SwitchFrequency.EVERY_SCREEN_LOCK,
    val timedIntervalMinutes: Int = 60,
    val defaultCropMode: WallpaperCropMode = WallpaperCropMode.FILL_CROP,
    val persistentNotificationEnabled: Boolean = true,
    val currentIndex: Int = 0,
    val lastWallpaperId: Long = -1L,
    val lastChangedAtMillis: Long = 0L,
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false
)

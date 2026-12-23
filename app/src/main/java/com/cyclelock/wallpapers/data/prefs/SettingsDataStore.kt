package com.cyclelock.wallpapers.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.data.model.RotationSettings
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.data.model.TargetScreen
import com.cyclelock.wallpapers.data.model.ThemeMode
import com.cyclelock.wallpapers.data.model.WallpaperCropMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cyclelock_settings"
)

class SettingsDataStore(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    private object Keys {
        val IS_ENABLED = booleanPreferencesKey("is_enabled")
        val ROTATION_MODE = stringPreferencesKey("rotation_mode")
        val AVOID_REPEAT = booleanPreferencesKey("avoid_immediate_repeat")
        val TARGET_SCREEN = stringPreferencesKey("target_screen")
        val SWITCH_FREQUENCY = stringPreferencesKey("switch_frequency")
        val TIMED_INTERVAL_MINUTES = intPreferencesKey("timed_interval_minutes")
        val DEFAULT_CROP_MODE = stringPreferencesKey("default_crop_mode")
        val PERSISTENT_NOTIFICATION = booleanPreferencesKey("persistent_notification")
        val CURRENT_INDEX = intPreferencesKey("current_index")
        val LAST_WALLPAPER_ID = longPreferencesKey("last_wallpaper_id")
        val LAST_CHANGED_AT = longPreferencesKey("last_changed_at_millis")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
    }

    val settingsFlow: Flow<RotationSettings> = dataStore.data.map { prefs ->
        RotationSettings(
            isEnabled = prefs[Keys.IS_ENABLED] ?: false,
            rotationMode = RotationMode.fromName(prefs[Keys.ROTATION_MODE]),
            avoidImmediateRepeat = prefs[Keys.AVOID_REPEAT] ?: true,
            targetScreen = TargetScreen.fromName(prefs[Keys.TARGET_SCREEN]),
            switchFrequency = SwitchFrequency.fromName(prefs[Keys.SWITCH_FREQUENCY]),
            timedIntervalMinutes = prefs[Keys.TIMED_INTERVAL_MINUTES] ?: 60,
            defaultCropMode = WallpaperCropMode.fromName(prefs[Keys.DEFAULT_CROP_MODE]),
            persistentNotificationEnabled = prefs[Keys.PERSISTENT_NOTIFICATION] ?: true,
            currentIndex = prefs[Keys.CURRENT_INDEX] ?: 0,
            lastWallpaperId = prefs[Keys.LAST_WALLPAPER_ID] ?: -1L,
            lastChangedAtMillis = prefs[Keys.LAST_CHANGED_AT] ?: 0L,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            dynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: false
        )
    }

    suspend fun getSnapshot(): RotationSettings = settingsFlow.first()

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.IS_ENABLED] = enabled }
    }

    suspend fun setRotationMode(mode: RotationMode) {
        dataStore.edit { it[Keys.ROTATION_MODE] = mode.name }
    }

    suspend fun setAvoidImmediateRepeat(avoid: Boolean) {
        dataStore.edit { it[Keys.AVOID_REPEAT] = avoid }
    }

    suspend fun setTargetScreen(target: TargetScreen) {
        dataStore.edit { it[Keys.TARGET_SCREEN] = target.name }
    }

    suspend fun setSwitchFrequency(frequency: SwitchFrequency) {
        dataStore.edit { it[Keys.SWITCH_FREQUENCY] = frequency.name }
    }

    suspend fun setTimedIntervalMinutes(minutes: Int) {
        dataStore.edit { it[Keys.TIMED_INTERVAL_MINUTES] = minutes.coerceAtLeast(15) }
    }

    suspend fun setDefaultCropMode(cropMode: WallpaperCropMode) {
        dataStore.edit { it[Keys.DEFAULT_CROP_MODE] = cropMode.name }
    }

    suspend fun setPersistentNotificationEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PERSISTENT_NOTIFICATION] = enabled }
    }

    suspend fun recordAppliedWallpaper(index: Int, wallpaperId: Long, timestampMillis: Long) {
        dataStore.edit {
            it[Keys.CURRENT_INDEX] = index
            it[Keys.LAST_WALLPAPER_ID] = wallpaperId
            it[Keys.LAST_CHANGED_AT] = timestampMillis
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setDynamicColors(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLORS] = enabled }
    }
}

package com.cyclelock.wallpapers.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cyclelock.wallpapers.CycleLockApp
import com.cyclelock.wallpapers.data.db.HistoryEntity
import com.cyclelock.wallpapers.data.db.WallpaperEntity
import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.data.model.RotationSettings
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.data.model.TargetScreen
import com.cyclelock.wallpapers.data.model.ThemeMode
import com.cyclelock.wallpapers.data.model.TriggerSource
import com.cyclelock.wallpapers.data.model.WallpaperCropMode
import com.cyclelock.wallpapers.service.WallpaperRotationService
import com.cyclelock.wallpapers.util.PermissionUtils
import com.cyclelock.wallpapers.util.ServiceStateTracker
import com.cyclelock.wallpapers.util.SystemPermissionsStatus
import com.cyclelock.wallpapers.wallpaper.RotationResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val settings: RotationSettings = RotationSettings(),
    val wallpapers: List<WallpaperEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val currentWallpaper: WallpaperEntity? = null,
    val permissions: SystemPermissionsStatus = SystemPermissionsStatus(
        notificationsGranted = true,
        batteryOptimizationIgnored = false,
        legacyStorageGranted = true
    ),
    val isServiceRunning: Boolean = false,
    val isBusyRotating: Boolean = false,
    val isImporting: Boolean = false,
    val settingsLoaded: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CycleLockApp
    private val repository = app.repository

    private val _permissions = MutableStateFlow(PermissionUtils.checkStatus(application))
    private val _isBusyRotating = MutableStateFlow(false)
    private val _isImporting = MutableStateFlow(false)
    private val _settingsLoaded = MutableStateFlow(false)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            val snapshot = repository.settingsFlow.first()
            _settingsLoaded.value = true
            // Ensure service/WorkManager state matches persisted toggle after process restart
            WallpaperRotationService.syncWithSettings(app, snapshot)
        }
    }

    val uiState: StateFlow<MainUiState> = combine(
        repository.settingsFlow,
        repository.wallpapersFlow,
        repository.historyFlow,
        _permissions,
        ServiceStateTracker.isRunning,
        _isBusyRotating,
        _isImporting,
        _settingsLoaded
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val settings = values[0] as RotationSettings
        @Suppress("UNCHECKED_CAST")
        val wallpapers = values[1] as List<WallpaperEntity>
        @Suppress("UNCHECKED_CAST")
        val history = values[2] as List<HistoryEntity>
        val permissions = values[3] as SystemPermissionsStatus
        val serviceRunning = values[4] as Boolean
        val isBusy = values[5] as Boolean
        val isImporting = values[6] as Boolean
        val loaded = values[7] as Boolean

        val current = wallpapers.firstOrNull { it.id == settings.lastWallpaperId }
            ?: wallpapers.getOrNull(settings.currentIndex.coerceIn(0, (wallpapers.size - 1).coerceAtLeast(0)))

        MainUiState(
            settings = settings,
            wallpapers = wallpapers,
            history = history,
            currentWallpaper = current,
            permissions = permissions,
            isServiceRunning = serviceRunning,
            isBusyRotating = isBusy,
            isImporting = isImporting,
            settingsLoaded = loaded
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(permissions = PermissionUtils.checkStatus(application))
    )

    fun refreshPermissions() {
        _permissions.value = PermissionUtils.checkStatus(app)
        viewModelScope.launch {
            val settings = repository.getSettingsSnapshot()
            if (settings.isEnabled && !ServiceStateTracker.isRunning.value) {
                WallpaperRotationService.syncWithSettings(app, settings)
            }
        }
    }

    fun toggleRotation(enabled: Boolean) {
        viewModelScope.launch {
            val poolCount = uiState.value.wallpapers.size
            if (enabled && poolCount == 0) {
                _messages.emit("Add at least one wallpaper before enabling rotation.")
                return@launch
            }
            repository.setEnabled(enabled)
            val updated = repository.getSettingsSnapshot()
            WallpaperRotationService.syncWithSettings(app, updated)
            _messages.emit(
                if (enabled) "Lockscreen rotation active" else "Lockscreen rotation paused"
            )
        }
    }

    fun skipToNextWallpaper() {
        if (_isBusyRotating.value) return
        viewModelScope.launch {
            _isBusyRotating.value = true
            try {
                when (val result = repository.rotateToNext(TriggerSource.MANUAL_SKIP)) {
                    is RotationResult.Success -> {
                        _messages.emit("Applied \"${result.wallpaper.displayName}\"")
                    }
                    is RotationResult.EmptyPool -> {
                        _messages.emit("Your pool is empty — add wallpapers first.")
                    }
                    is RotationResult.Failure -> {
                        _messages.emit("Couldn't change wallpaper: ${result.reason}")
                    }
                }
            } finally {
                _isBusyRotating.value = false
            }
        }
    }

    fun applySpecificWallpaper(wallpaperId: Long) {
        if (_isBusyRotating.value) return
        viewModelScope.launch {
            _isBusyRotating.value = true
            try {
                when (val result = repository.applySpecific(wallpaperId)) {
                    is RotationResult.Success -> {
                        _messages.emit("Set \"${result.wallpaper.displayName}\" now")
                    }
                    is RotationResult.EmptyPool -> {
                        _messages.emit("Wallpaper pool is empty")
                    }
                    is RotationResult.Failure -> {
                        _messages.emit("Failed: ${result.reason}")
                    }
                }
            } finally {
                _isBusyRotating.value = false
            }
        }
    }

    fun importWallpapers(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val summary = repository.importWallpapers(uris)
                val parts = mutableListOf<String>()
                if (summary.addedCount > 0) {
                    parts += "Added ${summary.addedCount} ${if (summary.addedCount == 1) "wallpaper" else "wallpapers"}"
                }
                if (summary.skippedDuplicates > 0) {
                    parts += "${summary.skippedDuplicates} duplicate${if (summary.skippedDuplicates == 1) "" else "s"} skipped"
                }
                if (summary.failedCount > 0) {
                    parts += "${summary.failedCount} failed"
                }
                _messages.emit(parts.joinToString(" · ").ifEmpty { "No new wallpapers added" })
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun loadSampleWallpapers() {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val count = repository.addSamplePack()
                if (count > 0) {
                    _messages.emit("Added $count aesthetic sample wallpapers")
                } else {
                    _messages.emit("All sample wallpapers are already in your pool")
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun deleteWallpapers(ids: List<Long>) {
        viewModelScope.launch {
            repository.deleteWallpapers(ids)
            _messages.emit(
                "Removed ${ids.size} ${if (ids.size == 1) "wallpaper" else "wallpapers"}"
            )
            // If pool is now empty, pause rotation cleanly.
            val remaining = uiState.value.wallpapers.size - ids.size
            if (remaining <= 0 && uiState.value.settings.isEnabled) {
                repository.setEnabled(false)
                WallpaperRotationService.syncWithSettings(app, repository.getSettingsSnapshot())
            }
        }
    }

    fun moveWallpaper(fromIndex: Int, toIndex: Int) {
        val current = uiState.value.wallpapers.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        viewModelScope.launch {
            repository.reorderWallpapers(current.map { it.id })
        }
    }

    fun updateWallpaperCropMode(wallpaperId: Long, cropMode: WallpaperCropMode) {
        viewModelScope.launch {
            repository.updateCropMode(wallpaperId, cropMode)
            _messages.emit("Fit updated to ${cropMode.label}")
        }
    }

    fun setRotationMode(mode: RotationMode) {
        viewModelScope.launch { repository.setRotationMode(mode) }
    }

    fun setAvoidImmediateRepeat(avoid: Boolean) {
        viewModelScope.launch { repository.setAvoidImmediateRepeat(avoid) }
    }

    fun setTargetScreen(target: TargetScreen) {
        viewModelScope.launch { repository.setTargetScreen(target) }
    }

    fun setSwitchFrequency(frequency: SwitchFrequency) {
        viewModelScope.launch {
            repository.setSwitchFrequency(frequency)
            val updated = repository.getSettingsSnapshot()
            if (updated.isEnabled) {
                WallpaperRotationService.syncWithSettings(app, updated)
            }
        }
    }

    fun setTimedIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.setTimedIntervalMinutes(minutes)
            val updated = repository.getSettingsSnapshot()
            if (updated.isEnabled && updated.switchFrequency == SwitchFrequency.TIMED_INTERVAL) {
                WallpaperRotationService.syncWithSettings(app, updated)
            }
        }
    }

    fun setDefaultCropMode(cropMode: WallpaperCropMode) {
        viewModelScope.launch { repository.setDefaultCropMode(cropMode) }
    }

    fun setPersistentNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPersistentNotificationEnabled(enabled)
            val updated = repository.getSettingsSnapshot()
            if (updated.isEnabled) {
                WallpaperRotationService.syncWithSettings(app, updated)
            }
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(themeMode) }
    }

    fun setDynamicColors(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColors(enabled) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { repository.setOnboardingCompleted(true) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _messages.emit("Rotation history cleared")
        }
    }
}

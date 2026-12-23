package com.cyclelock.wallpapers.data.repository

import android.net.Uri
import android.util.Log
import com.cyclelock.wallpapers.data.db.HistoryDao
import com.cyclelock.wallpapers.data.db.HistoryEntity
import com.cyclelock.wallpapers.data.db.WallpaperDao
import com.cyclelock.wallpapers.data.db.WallpaperEntity
import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.data.model.RotationSettings
import com.cyclelock.wallpapers.data.model.SampleWallpapers
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.data.model.TargetScreen
import com.cyclelock.wallpapers.data.model.ThemeMode
import com.cyclelock.wallpapers.data.model.TriggerSource
import com.cyclelock.wallpapers.data.model.WallpaperCropMode
import com.cyclelock.wallpapers.data.prefs.SettingsDataStore
import com.cyclelock.wallpapers.domain.ImageCacheManager
import com.cyclelock.wallpapers.wallpaper.RotationResult
import com.cyclelock.wallpapers.wallpaper.WallpaperEngine
import kotlinx.coroutines.flow.Flow

data class ImportSummary(
    val addedCount: Int,
    val skippedDuplicates: Int,
    val failedCount: Int
)

class WallpaperRepository(
    private val wallpaperDao: WallpaperDao,
    private val historyDao: HistoryDao,
    private val settingsDataStore: SettingsDataStore,
    private val imageCacheManager: ImageCacheManager,
    private val wallpaperEngine: WallpaperEngine
) {
    val wallpapersFlow: Flow<List<WallpaperEntity>> = wallpaperDao.observeAll()
    val historyFlow: Flow<List<HistoryEntity>> = historyDao.observeRecent()
    val settingsFlow: Flow<RotationSettings> = settingsDataStore.settingsFlow

    suspend fun getSettingsSnapshot(): RotationSettings = settingsDataStore.getSnapshot()

    suspend fun importWallpapers(uris: List<Uri>): ImportSummary {
        var added = 0
        var duplicates = 0
        var failed = 0
        var nextSortOrder = wallpaperDao.getMaxSortOrder() + 1
        val defaultCrop = settingsDataStore.getSnapshot().defaultCropMode

        for (uri in uris) {
            val uriString = uri.toString()
            if (wallpaperDao.countByUri(uriString) > 0) {
                duplicates++
                continue
            }

            val cached = imageCacheManager.importUserUri(uri)
            cached.onSuccess { result ->
                wallpaperDao.insert(
                    WallpaperEntity(
                        uri = uriString,
                        displayName = result.displayName,
                        cachedFilePath = result.cachedFilePath,
                        sortOrder = nextSortOrder++,
                        isBuiltIn = false,
                        cropMode = defaultCrop.name,
                        aspectRatio = result.aspectRatio,
                        isMissing = false
                    )
                )
                added++
            }.onFailure { err ->
                Log.w(TAG, "Import failed for $uri: ${err.message}")
                failed++
            }
        }

        if (added > 0) {
            wallpaperEngine.invalidatePrepared()
        }
        return ImportSummary(addedCount = added, skippedDuplicates = duplicates, failedCount = failed)
    }

    suspend fun addSamplePack(): Int {
        var added = 0
        var nextSortOrder = wallpaperDao.getMaxSortOrder() + 1
        val defaultCrop = settingsDataStore.getSnapshot().defaultCropMode

        for (spec in SampleWallpapers.all) {
            if (wallpaperDao.countByUri(spec.assetUri) > 0) continue
            wallpaperDao.insert(
                WallpaperEntity(
                    uri = spec.assetUri,
                    displayName = spec.displayName,
                    cachedFilePath = null,
                    sortOrder = nextSortOrder++,
                    isBuiltIn = true,
                    cropMode = defaultCrop.name,
                    aspectRatio = spec.aspectRatio,
                    isMissing = false
                )
            )
            added++
        }
        if (added > 0) {
            wallpaperEngine.invalidatePrepared()
        }
        return added
    }

    suspend fun deleteWallpapers(ids: List<Long>) {
        if (ids.isEmpty()) return
        val existing = ids.mapNotNull { wallpaperDao.getById(it) }
        wallpaperDao.deleteByIds(ids)
        existing.forEach { imageCacheManager.deleteCachedFile(it.cachedFilePath) }
        // Re-normalize sort order indices cleanly
        val remaining = wallpaperDao.getAll()
        wallpaperDao.reorderWallpapers(remaining.map { it.id })
        wallpaperEngine.invalidatePrepared()
    }

    suspend fun reorderWallpapers(orderedIds: List<Long>) {
        wallpaperDao.reorderWallpapers(orderedIds)
        wallpaperEngine.invalidatePrepared()
    }

    suspend fun updateCropMode(wallpaperId: Long, cropMode: WallpaperCropMode) {
        wallpaperDao.updateCropMode(wallpaperId, cropMode.name)
        wallpaperEngine.invalidatePrepared()
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }

    fun hasPreparedWallpaper(): Boolean = wallpaperEngine.hasPreparedWallpaper()

    fun invalidatePrepared() = wallpaperEngine.invalidatePrepared()

    suspend fun prepareNextWallpaper() = wallpaperEngine.prepareNextWallpaper()

    suspend fun rotateToNext(
        triggerSource: TriggerSource,
        prewarmNextAfter: Boolean = true,
        boostThreadPriority: Boolean = false
    ): RotationResult = wallpaperEngine.rotateToNext(
        triggerSource = triggerSource,
        prewarmNextAfter = prewarmNextAfter,
        boostThreadPriority = boostThreadPriority
    )

    suspend fun applySpecific(wallpaperId: Long): RotationResult =
        wallpaperEngine.applySpecific(wallpaperId, TriggerSource.SET_NOW)

    suspend fun setEnabled(enabled: Boolean) = settingsDataStore.setEnabled(enabled)
    suspend fun setRotationMode(mode: RotationMode) {
        settingsDataStore.setRotationMode(mode)
        wallpaperEngine.invalidatePrepared()
    }
    suspend fun setAvoidImmediateRepeat(avoid: Boolean) {
        settingsDataStore.setAvoidImmediateRepeat(avoid)
        wallpaperEngine.invalidatePrepared()
    }
    suspend fun setTargetScreen(target: TargetScreen) {
        settingsDataStore.setTargetScreen(target)
        wallpaperEngine.invalidatePrepared()
    }
    suspend fun setSwitchFrequency(freq: SwitchFrequency) = settingsDataStore.setSwitchFrequency(freq)
    suspend fun setTimedIntervalMinutes(minutes: Int) = settingsDataStore.setTimedIntervalMinutes(minutes)
    suspend fun setDefaultCropMode(mode: WallpaperCropMode) = settingsDataStore.setDefaultCropMode(mode)
    suspend fun setPersistentNotificationEnabled(enabled: Boolean) =
        settingsDataStore.setPersistentNotificationEnabled(enabled)
    suspend fun setOnboardingCompleted(completed: Boolean) =
        settingsDataStore.setOnboardingCompleted(completed)
    suspend fun setThemeMode(themeMode: ThemeMode) = settingsDataStore.setThemeMode(themeMode)
    suspend fun setDynamicColors(enabled: Boolean) = settingsDataStore.setDynamicColors(enabled)

    companion object {
        private const val TAG = "WallpaperRepository"
    }
}

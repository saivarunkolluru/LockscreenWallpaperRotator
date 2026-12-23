package com.cyclelock.wallpapers.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.cyclelock.wallpapers.data.db.HistoryDao
import com.cyclelock.wallpapers.data.db.HistoryEntity
import com.cyclelock.wallpapers.data.db.WallpaperDao
import com.cyclelock.wallpapers.data.db.WallpaperEntity
import com.cyclelock.wallpapers.data.model.TargetScreen
import com.cyclelock.wallpapers.data.model.TriggerSource
import com.cyclelock.wallpapers.data.prefs.SettingsDataStore
import com.cyclelock.wallpapers.domain.ImageCacheManager
import com.cyclelock.wallpapers.domain.RotationSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface RotationResult {
    data class Success(val wallpaper: WallpaperEntity, val index: Int) : RotationResult
    data object EmptyPool : RotationResult
    data class Failure(val reason: String) : RotationResult
}

/**
 * Core wallpaper engine invoking Android's WallpaperManager with FLAG_LOCK (default)
 * or FLAG_LOCK | FLAG_SYSTEM, with fallback skipping across corrupted pool items.
 */
class WallpaperEngine(
    private val context: Context,
    private val wallpaperDao: WallpaperDao,
    private val historyDao: HistoryDao,
    private val settingsDataStore: SettingsDataStore,
    private val imageCacheManager: ImageCacheManager
) {
    private val wallpaperManager: WallpaperManager = WallpaperManager.getInstance(context)
    private val applyMutex = Mutex()

    suspend fun rotateToNext(triggerSource: TriggerSource): RotationResult = applyMutex.withLock {
        withContext(Dispatchers.IO) {
            val pool = wallpaperDao.getAll()
            if (pool.isEmpty()) {
                Log.w(TAG, "Cannot rotate ($triggerSource): wallpaper pool is empty.")
                return@withContext RotationResult.EmptyPool
            }

            val settings = settingsDataStore.getSnapshot()
            val excludedIds = mutableSetOf<Long>()
            val itemIds = pool.map { it.id }

            // Retry through pool items if an image file has become unreadable or corrupted.
            while (excludedIds.size < pool.size) {
                val selection = RotationSelector.selectNext(
                    itemIds = itemIds,
                    mode = settings.rotationMode,
                    currentIndex = settings.currentIndex,
                    lastWallpaperId = settings.lastWallpaperId,
                    avoidImmediateRepeat = settings.avoidImmediateRepeat,
                    excludedIds = excludedIds
                ) ?: break

                val candidate = pool[selection.index]
                val applyOutcome = applyWallpaperInternal(
                    entity = candidate,
                    index = selection.index,
                    targetScreen = settings.targetScreen,
                    triggerSource = triggerSource
                )

                if (applyOutcome is RotationResult.Success) {
                    return@withContext applyOutcome
                }

                excludedIds.add(candidate.id)
                Log.w(TAG, "Skipping unreadable wallpaper '${candidate.displayName}' and trying next fallback.")
            }

            RotationResult.Failure("All wallpapers in the pool failed to load or apply.")
        }
    }

    suspend fun applySpecific(
        wallpaperId: Long,
        triggerSource: TriggerSource = TriggerSource.SET_NOW
    ): RotationResult = applyMutex.withLock {
        withContext(Dispatchers.IO) {
            val pool = wallpaperDao.getAll()
            val index = pool.indexOfFirst { it.id == wallpaperId }
            if (index < 0) {
                return@withContext RotationResult.Failure("Selected wallpaper was not found in pool.")
            }
            val settings = settingsDataStore.getSnapshot()
            applyWallpaperInternal(
                entity = pool[index],
                index = index,
                targetScreen = settings.targetScreen,
                triggerSource = triggerSource
            )
        }
    }

    private suspend fun applyWallpaperInternal(
        entity: WallpaperEntity,
        index: Int,
        targetScreen: TargetScreen,
        triggerSource: TriggerSource
    ): RotationResult {
        val (targetW, targetH) = getScreenDimensions()
        val cropMode = entity.resolvedCropMode

        val bitmapResult = imageCacheManager.loadForWallpaper(
            entity = entity,
            targetWidth = targetW,
            targetHeight = targetH,
            cropMode = cropMode
        )

        val bitmap = bitmapResult.getOrElse { error ->
            val msg = error.message ?: "Unable to read wallpaper image"
            wallpaperDao.updateMissing(entity.id, true)
            recordHistory(entity, triggerSource, targetScreen, success = false, errorMessage = msg)
            Log.e(TAG, "Failed to load '${entity.displayName}': $msg")
            return RotationResult.Failure(msg)
        }

        return try {
            val flags = when (targetScreen) {
                TargetScreen.LOCK_ONLY -> WallpaperManager.FLAG_LOCK
                TargetScreen.LOCK_AND_HOME -> WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM
            }

            wallpaperManager.setBitmap(bitmap, null, true, flags)
            val now = System.currentTimeMillis()
            wallpaperDao.updateMissing(entity.id, false)
            settingsDataStore.recordAppliedWallpaper(index, entity.id, now)
            recordHistory(entity, triggerSource, targetScreen, success = true, errorMessage = null)
            Log.i(TAG, "Applied '${entity.displayName}' (target=$targetScreen, trigger=$triggerSource)")
            RotationResult.Success(entity, index)
        } catch (e: Exception) {
            val msg = e.message ?: "WallpaperManager rejected bitmap"
            recordHistory(entity, triggerSource, targetScreen, success = false, errorMessage = msg)
            Log.e(TAG, "WallpaperManager error applying '${entity.displayName}': $msg", e)
            RotationResult.Failure(msg)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private suspend fun recordHistory(
        entity: WallpaperEntity,
        triggerSource: TriggerSource,
        targetScreen: TargetScreen,
        success: Boolean,
        errorMessage: String?
    ) {
        historyDao.insert(
            HistoryEntity(
                wallpaperId = entity.id,
                displayName = entity.displayName,
                previewModel = entity.displayModel,
                appliedAtMillis = System.currentTimeMillis(),
                triggerSource = triggerSource.name,
                targetScreen = targetScreen.name,
                success = success,
                errorMessage = errorMessage
            )
        )
        historyDao.trimOldEntries()
    }

    @Suppress("DEPRECATION")
    private fun getScreenDimensions(): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        windowManager?.defaultDisplay?.getRealMetrics(metrics)
        val width = if (metrics.widthPixels > 0) metrics.widthPixels else 1080
        val height = if (metrics.heightPixels > 0) metrics.heightPixels else 2400
        return width to height
    }

    companion object {
        private const val TAG = "WallpaperEngine"
    }
}

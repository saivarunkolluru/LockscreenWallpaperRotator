package com.cyclelock.wallpapers.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.cyclelock.wallpapers.data.db.HistoryDao
import com.cyclelock.wallpapers.data.db.HistoryEntity
import com.cyclelock.wallpapers.data.db.WallpaperDao
import com.cyclelock.wallpapers.data.db.WallpaperEntity
import com.cyclelock.wallpapers.data.model.RotationMode
import com.cyclelock.wallpapers.data.model.TargetScreen
import com.cyclelock.wallpapers.data.model.TriggerSource
import com.cyclelock.wallpapers.data.prefs.SettingsDataStore
import com.cyclelock.wallpapers.domain.ImageCacheManager
import com.cyclelock.wallpapers.domain.RotationSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

sealed interface RotationResult {
    data class Success(val wallpaper: WallpaperEntity, val index: Int) : RotationResult
    data object EmptyPool : RotationResult
    data class Failure(val reason: String) : RotationResult
}

/**
 * Core wallpaper engine invoking Android's WallpaperManager with FLAG_LOCK (default)
 * or FLAG_LOCK | FLAG_SYSTEM.
 *
 * Uses a pre-rendered, exact-screen-resolution JPEG byte buffer together with
 * WallpaperManager.setStream() to bypass synchronous PNG compression inside setBitmap(),
 * cutting screen-off swap latency from ~1-2s down to tens of milliseconds.
 */
class WallpaperEngine(
    private val context: Context,
    private val wallpaperDao: WallpaperDao,
    private val historyDao: HistoryDao,
    private val settingsDataStore: SettingsDataStore,
    private val imageCacheManager: ImageCacheManager
) {
    private data class PreparedWallpaper(
        val entity: WallpaperEntity,
        val index: Int,
        val targetScreen: TargetScreen,
        val rotationMode: RotationMode,
        val jpegBytes: ByteArray,
        val generation: Long
    )

    private val wallpaperManager: WallpaperManager = WallpaperManager.getInstance(context)
    private val applyMutex = Mutex()
    private val prepareMutex = Mutex()
    private val generation = AtomicLong(0L)

    @Volatile
    private var preparedNext: PreparedWallpaper? = null

    fun hasPreparedWallpaper(): Boolean = preparedNext != null

    /**
     * Invalidates any pre-rendered buffer whenever the pool order, framing, or rotation settings change.
     */
    fun invalidatePrepared() {
        generation.incrementAndGet()
        preparedNext = null
    }

    /**
     * Pre-selects and pre-encodes the next wallpaper ahead of time while the screen is awake
     * so ACTION_SCREEN_OFF / ACTION_USER_PRESENT can call setStream() immediately with zero I/O.
     */
    suspend fun prepareNextWallpaper() = prepareMutex.withLock {
        withContext(Dispatchers.IO) {
            val expectedGen = generation.get()
            if (preparedNext?.generation == expectedGen) return@withContext

            val pool = wallpaperDao.getAll()
            if (pool.isEmpty()) {
                preparedNext = null
                return@withContext
            }

            val settings = settingsDataStore.getSnapshot()
            val excludedIds = mutableSetOf<Long>()
            val itemIds = pool.map { it.id }
            val (targetW, targetH) = getScreenDimensions()

            while (excludedIds.size < pool.size) {
                if (generation.get() != expectedGen) return@withContext

                val selection = RotationSelector.selectNext(
                    itemIds = itemIds,
                    mode = settings.rotationMode,
                    currentIndex = settings.currentIndex,
                    lastWallpaperId = settings.lastWallpaperId,
                    avoidImmediateRepeat = settings.avoidImmediateRepeat,
                    excludedIds = excludedIds
                ) ?: break

                val candidate = pool[selection.index]
                val encodedResult = imageCacheManager.encodeForWallpaperStream(
                    entity = candidate,
                    targetWidth = targetW,
                    targetHeight = targetH,
                    cropMode = candidate.resolvedCropMode
                )

                val bytes = encodedResult.getOrNull()
                if (bytes != null) {
                    if (generation.get() == expectedGen) {
                        preparedNext = PreparedWallpaper(
                            entity = candidate,
                            index = selection.index,
                            targetScreen = settings.targetScreen,
                            rotationMode = settings.rotationMode,
                            jpegBytes = bytes,
                            generation = expectedGen
                        )
                        Log.d(
                            TAG,
                            "Pre-rendered next wallpaper '${candidate.displayName}' (${bytes.size / 1024} KB)"
                        )
                    }
                    return@withContext
                }

                excludedIds.add(candidate.id)
                wallpaperDao.updateMissing(candidate.id, true)
                Log.w(TAG, "Skipping unreadable candidate '${candidate.displayName}' during pre-render.")
            }
        }
    }

    /**
     * Switches to the next wallpaper. When [preferPrewarmed] is true and a matching pre-encoded
     * JPEG buffer is already in memory, it calls WallpaperManager.setStream() immediately before
     * touching Room or DataStore.
     */
    suspend fun rotateToNext(
        triggerSource: TriggerSource,
        prewarmNextAfter: Boolean = true,
        boostThreadPriority: Boolean = false
    ): RotationResult = applyMutex.withLock {
        withContext(Dispatchers.IO) {
            val prevPriority = if (boostThreadPriority) {
                try {
                    val current = Process.getThreadPriority(Process.myTid())
                    Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE)
                    current
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            try {
                // Fast path: consume pre-rendered in-memory JPEG before any DB/DataStore reads.
                val currentGen = generation.get()
                val cached = preparedNext
                if (cached != null && cached.generation == currentGen) {
                    invalidatePrepared()
                    val startMs = SystemClock.elapsedRealtime()
                    val fastOutcome = applyStreamBytes(
                        entity = cached.entity,
                        index = cached.index,
                        jpegBytes = cached.jpegBytes,
                        targetScreen = cached.targetScreen,
                        triggerSource = triggerSource
                    )
                    if (fastOutcome is RotationResult.Success) {
                        val elapsedMs = SystemClock.elapsedRealtime() - startMs
                        Log.i(
                            TAG,
                            "Fast-swapped '${cached.entity.displayName}' in ${elapsedMs}ms " +
                                "(target=${cached.targetScreen}, trigger=$triggerSource)"
                        )
                        if (prewarmNextAfter) {
                            prepareNextWallpaper()
                        }
                        return@withContext fastOutcome
                    }
                }

                // Fallback path: select and encode on demand via setStream (still faster than setBitmap).
                val pool = wallpaperDao.getAll()
                if (pool.isEmpty()) {
                    Log.w(TAG, "Cannot rotate ($triggerSource): wallpaper pool is empty.")
                    return@withContext RotationResult.EmptyPool
                }

                val settings = settingsDataStore.getSnapshot()
                val excludedIds = mutableSetOf<Long>()
                val itemIds = pool.map { it.id }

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
                    val applyOutcome = applyWallpaperOnDemand(
                        entity = candidate,
                        index = selection.index,
                        targetScreen = settings.targetScreen,
                        triggerSource = triggerSource
                    )

                    if (applyOutcome is RotationResult.Success) {
                        invalidatePrepared()
                        if (prewarmNextAfter) {
                            prepareNextWallpaper()
                        }
                        return@withContext applyOutcome
                    }

                    excludedIds.add(candidate.id)
                    Log.w(TAG, "Skipping unreadable wallpaper '${candidate.displayName}' and trying next fallback.")
                }

                RotationResult.Failure("All wallpapers in the pool failed to load or apply.")
            } finally {
                if (prevPriority != null) {
                    try {
                        Process.setThreadPriority(prevPriority)
                    } catch (_: Exception) {
                        // Best-effort restore
                    }
                }
            }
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
            val outcome = applyWallpaperOnDemand(
                entity = pool[index],
                index = index,
                targetScreen = settings.targetScreen,
                triggerSource = triggerSource
            )
            if (outcome is RotationResult.Success) {
                invalidatePrepared()
                prepareNextWallpaper()
            }
            outcome
        }
    }

    private suspend fun applyStreamBytes(
        entity: WallpaperEntity,
        index: Int,
        jpegBytes: ByteArray,
        targetScreen: TargetScreen,
        triggerSource: TriggerSource
    ): RotationResult {
        val flags = resolveFlags(targetScreen)
        return try {
            val wallpaperId = ByteArrayInputStream(jpegBytes).use { stream ->
                wallpaperManager.setStream(stream, null, true, flags)
            }
            if (wallpaperId == 0) {
                throw IOException("WallpaperManager.setStream returned 0")
            }
            persistSuccess(entity, index, targetScreen, triggerSource)
            RotationResult.Success(entity, index)
        } catch (e: Exception) {
            Log.w(TAG, "setStream failed for '${entity.displayName}': ${e.message}")
            RotationResult.Failure(e.message ?: "WallpaperManager rejected stream")
        }
    }

    private suspend fun applyWallpaperOnDemand(
        entity: WallpaperEntity,
        index: Int,
        targetScreen: TargetScreen,
        triggerSource: TriggerSource
    ): RotationResult {
        val startMs = SystemClock.elapsedRealtime()
        val (targetW, targetH) = getScreenDimensions()
        val cropMode = entity.resolvedCropMode

        val encoded = imageCacheManager.encodeForWallpaperStream(
            entity = entity,
            targetWidth = targetW,
            targetHeight = targetH,
            cropMode = cropMode
        )

        val jpegBytes = encoded.getOrNull()
        if (jpegBytes != null) {
            val streamOutcome = applyStreamBytes(entity, index, jpegBytes, targetScreen, triggerSource)
            if (streamOutcome is RotationResult.Success) {
                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                Log.i(
                    TAG,
                    "Applied '${entity.displayName}' via setStream in ${elapsedMs}ms " +
                        "(target=$targetScreen, trigger=$triggerSource)"
                )
                return streamOutcome
            }
        }

        // Emergency fallback to setBitmap if stream encoding or setStream failed unexpectedly.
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
            val flags = resolveFlags(targetScreen)
            wallpaperManager.setBitmap(bitmap, null, true, flags)
            persistSuccess(entity, index, targetScreen, triggerSource)
            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            Log.i(
                TAG,
                "Applied '${entity.displayName}' via fallback setBitmap in ${elapsedMs}ms " +
                    "(target=$targetScreen, trigger=$triggerSource)"
            )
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

    private suspend fun persistSuccess(
        entity: WallpaperEntity,
        index: Int,
        targetScreen: TargetScreen,
        triggerSource: TriggerSource
    ) {
        val now = System.currentTimeMillis()
        wallpaperDao.updateMissing(entity.id, false)
        settingsDataStore.recordAppliedWallpaper(index, entity.id, now)
        recordHistory(entity, triggerSource, targetScreen, success = true, errorMessage = null)
    }

    private fun resolveFlags(targetScreen: TargetScreen): Int = when (targetScreen) {
        TargetScreen.LOCK_ONLY -> WallpaperManager.FLAG_LOCK
        TargetScreen.LOCK_AND_HOME -> WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM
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

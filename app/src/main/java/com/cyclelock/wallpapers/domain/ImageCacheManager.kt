package com.cyclelock.wallpapers.domain

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.cyclelock.wallpapers.data.db.WallpaperEntity
import com.cyclelock.wallpapers.data.model.WallpaperCropMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Handles persistable URI permissions, internal resilient image caching, EXIF rotation,
 * OOM-safe downscaling, and portrait lockscreen crop/center/fit framing.
 */
class ImageCacheManager(private val context: Context) {

    private val cacheDir: File by lazy {
        File(context.filesDir, WALLPAPER_CACHE_DIR).apply { mkdirs() }
    }

    data class CachedImageResult(
        val displayName: String,
        val cachedFilePath: String,
        val aspectRatio: Float
    )

    fun tryTakePersistablePermission(uri: Uri): Boolean {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            Log.d(TAG, "Persisted URI read permission for $uri")
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Persistable URI grant unavailable for $uri (will rely on local cache): ${e.message}")
            false
        } catch (e: UnsupportedOperationException) {
            Log.w(TAG, "Provider does not support persistable grants for $uri")
            false
        }
    }

    suspend fun importUserUri(uri: Uri): Result<CachedImageResult> = withContext(Dispatchers.IO) {
        try {
            tryTakePersistablePermission(uri)

            val displayName = queryDisplayName(uri) ?: "Wallpaper ${System.currentTimeMillis() % 10_000}"
            val bitmap = decodeSampledBitmap(
                openStream = { context.contentResolver.openInputStream(uri) },
                reqWidth = MAX_CACHE_DIMENSION,
                reqHeight = MAX_CACHE_DIMENSION
            ) ?: return@withContext Result.failure(IOException("Unable to decode image from $uri"))

            val oriented = applyExifOrientation(
                openStream = { context.contentResolver.openInputStream(uri) },
                bitmap = bitmap
            )

            val aspectRatio = if (oriented.height > 0) {
                (oriented.width.toFloat() / oriented.height.toFloat()).coerceIn(0.35f, 2.2f)
            } else {
                0.5625f
            }

            val destFile = File(cacheDir, "${UUID.randomUUID()}.jpg")
            FileOutputStream(destFile).use { out ->
                oriented.compress(Bitmap.CompressFormat.JPEG, CACHE_JPEG_QUALITY, out)
            }
            if (oriented !== bitmap) bitmap.recycle()
            oriented.recycle()

            Log.d(TAG, "Cached imported wallpaper '$displayName' -> ${destFile.name}")
            Result.success(
                CachedImageResult(
                    displayName = displayName,
                    cachedFilePath = destFile.absolutePath,
                    aspectRatio = aspectRatio
                )
            )
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OutOfMemory while caching $uri", oom)
            Result.failure(IOException("Image is too large to process safely", oom))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import wallpaper $uri", e)
            Result.failure(e)
        }
    }

    fun deleteCachedFile(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists() && file.canonicalPath.startsWith(cacheDir.canonicalPath)) {
                file.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete cached file $path: ${e.message}")
        }
    }

    /**
     * Loads and prepares a bitmap tailored to the device's screen dimensions using the chosen crop mode.
     * Falls back seamlessly between local cache, bundled asset, and original content URI.
     */
    suspend fun loadForWallpaper(
        entity: WallpaperEntity,
        targetWidth: Int,
        targetHeight: Int,
        cropMode: WallpaperCropMode
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val safeW = targetWidth.coerceIn(720, 2160)
        val safeH = targetHeight.coerceIn(1080, 3840)

        val streamOpener: (() -> InputStream?)? = resolveStreamOpener(entity)
        if (streamOpener == null) {
            return@withContext Result.failure(IOException("Image source not found or unreadable"))
        }
        val skipExif = hasReadableCacheFile(entity)

        try {
            val decoded = decodeSampledBitmap(streamOpener, safeW, safeH)
                ?: return@withContext Result.failure(IOException("Failed to decode bitmap for ${entity.displayName}"))

            val oriented = if (skipExif) decoded else applyExifOrientation(streamOpener, decoded)
            val finalBitmap = transformToTarget(oriented, safeW, safeH, cropMode)

            if (oriented !== decoded && oriented !== finalBitmap) oriented.recycle()
            if (decoded !== finalBitmap && decoded !== oriented) decoded.recycle()

            Result.success(finalBitmap)
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OOM while loading wallpaper ${entity.displayName}, retrying at half resolution", oom)
            try {
                val halfW = (safeW / 2).coerceAtLeast(540)
                val halfH = (safeH / 2).coerceAtLeast(960)
                val fallback = decodeSampledBitmap(streamOpener, halfW, halfH)
                    ?: return@withContext Result.failure(IOException("OOM fallback decode failed", oom))
                val framed = transformToTarget(fallback, halfW, halfH, cropMode)
                if (fallback !== framed) fallback.recycle()
                Result.success(framed)
            } catch (e: Throwable) {
                Result.failure(IOException("Out of memory loading ${entity.displayName}", e))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading wallpaper ${entity.displayName}", e)
            Result.failure(e)
        }
    }

    /**
     * Pre-decodes, frames, and compresses a wallpaper once into JPEG bytes tailored to the exact
     * screen resolution so WallpaperManager.setStream() can bypass slow synchronous PNG encoding.
     */
    suspend fun encodeForWallpaperStream(
        entity: WallpaperEntity,
        targetWidth: Int,
        targetHeight: Int,
        cropMode: WallpaperCropMode
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val bitmapResult = loadForWallpaper(entity, targetWidth, targetHeight, cropMode)
        val bitmap = bitmapResult.getOrElse { return@withContext Result.failure(it) }
        try {
            val buffer = ByteArrayOutputStream(STREAM_INITIAL_BYTES)
            val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, STREAM_JPEG_QUALITY, buffer)
            if (!compressed) {
                return@withContext Result.failure(IOException("Failed to encode JPEG stream for ${entity.displayName}"))
            }
            Result.success(buffer.toByteArray())
        } catch (oom: OutOfMemoryError) {
            Result.failure(IOException("Out of memory encoding ${entity.displayName}", oom))
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun hasReadableCacheFile(entity: WallpaperEntity): Boolean {
        val cachedPath = entity.cachedFilePath ?: return false
        val file = File(cachedPath)
        return file.exists() && file.canRead() && file.length() > 0L
    }

    private fun resolveStreamOpener(entity: WallpaperEntity): (() -> InputStream?)? {
        val cachedPath = entity.cachedFilePath
        if (!cachedPath.isNullOrBlank()) {
            val file = File(cachedPath)
            if (file.exists() && file.canRead() && file.length() > 0L) {
                return { file.inputStream() }
            }
        }

        if (entity.uri.startsWith(ASSET_URI_PREFIX)) {
            val assetPath = entity.uri.removePrefix(ASSET_URI_PREFIX)
            return {
                try {
                    context.assets.open(assetPath)
                } catch (e: IOException) {
                    Log.e(TAG, "Missing bundled asset $assetPath", e)
                    null
                }
            }
        }

        return {
            try {
                context.contentResolver.openInputStream(Uri.parse(entity.uri))
            } catch (e: SecurityException) {
                Log.w(TAG, "Lost URI read permission for ${entity.uri}", e)
                null
            } catch (e: IOException) {
                Log.w(TAG, "IO error opening URI ${entity.uri}", e)
                null
            }
        }
    }

    private fun decodeSampledBitmap(
        openStream: () -> InputStream?,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = openStream() ?: return null
        boundsStream.use {
            BitmapFactory.decodeStream(it, null, boundsOptions)
        }

        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return null
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                boundsOptions.outWidth,
                boundsOptions.outHeight,
                reqWidth,
                reqHeight
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val pixelStream = openStream() ?: return null
        return pixelStream.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        }
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(openStream: () -> InputStream?, bitmap: Bitmap): Bitmap {
        val orientation = try {
            openStream()?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }

        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: OutOfMemoryError) {
            bitmap
        }
    }

    private fun transformToTarget(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        cropMode: WallpaperCropMode
    ): Bitmap {
        if (source.width == targetWidth && source.height == targetHeight) {
            return source
        }

        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()
        val dstW = targetWidth.toFloat()
        val dstH = targetHeight.toFloat()

        val dstRect = when (cropMode) {
            WallpaperCropMode.FILL_CROP -> {
                val scale = max(dstW / srcW, dstH / srcH)
                val scaledW = srcW * scale
                val scaledH = srcH * scale
                val left = (dstW - scaledW) / 2f
                val top = (dstH - scaledH) / 2f
                RectF(left, top, left + scaledW, top + scaledH)
            }

            WallpaperCropMode.FIT -> {
                val scale = min(dstW / srcW, dstH / srcH)
                val scaledW = srcW * scale
                val scaledH = srcH * scale
                val left = (dstW - scaledW) / 2f
                val top = (dstH - scaledH) / 2f
                RectF(left, top, left + scaledW, top + scaledH)
            }

            WallpaperCropMode.CENTER -> {
                val scale = if (srcW > dstW || srcH > dstH) {
                    min(dstW / srcW, dstH / srcH)
                } else {
                    1f
                }
                val scaledW = (srcW * scale).roundToInt().toFloat()
                val scaledH = (srcH * scale).roundToInt().toFloat()
                val left = (dstW - scaledW) / 2f
                val top = (dstH - scaledH) / 2f
                RectF(left, top, left + scaledW, top + scaledH)
            }
        }

        canvas.drawBitmap(source, null, dstRect, paint)
        return output
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.substringBeforeLast('.') else null
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "ImageCacheManager"
        private const val WALLPAPER_CACHE_DIR = "wallpapers"
        private const val ASSET_URI_PREFIX = "file:///android_asset/"
        private const val MAX_CACHE_DIMENSION = 2400
        private const val CACHE_JPEG_QUALITY = 90
        private const val STREAM_JPEG_QUALITY = 92
        private const val STREAM_INITIAL_BYTES = 384 * 1024
    }
}

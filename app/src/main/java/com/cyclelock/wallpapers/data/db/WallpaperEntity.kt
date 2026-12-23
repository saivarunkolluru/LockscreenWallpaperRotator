package com.cyclelock.wallpapers.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.cyclelock.wallpapers.data.model.WallpaperCropMode

@Entity(tableName = "wallpapers")
data class WallpaperEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val uri: String,
    val displayName: String,
    val cachedFilePath: String? = null,
    val sortOrder: Int = 0,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val isBuiltIn: Boolean = false,
    val cropMode: String = WallpaperCropMode.FILL_CROP.name,
    val aspectRatio: Float = 0.5625f,
    val isMissing: Boolean = false
) {
    /** Best URI/model string to pass into Coil for fast, reliable display. */
    val displayModel: String
        get() = cachedFilePath?.let { "file://$it" } ?: uri

    val resolvedCropMode: WallpaperCropMode
        get() = WallpaperCropMode.fromName(cropMode)
}

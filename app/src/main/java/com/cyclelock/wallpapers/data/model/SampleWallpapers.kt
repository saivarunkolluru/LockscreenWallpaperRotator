package com.cyclelock.wallpapers.data.model

data class SampleWallpaperSpec(
    val assetFileName: String,
    val displayName: String,
    val aspectRatio: Float = 9f / 16f
) {
    val assetUri: String get() = "file:///android_asset/samples/$assetFileName"
    val assetPath: String get() = "samples/$assetFileName"
}

object SampleWallpapers {
    val all: List<SampleWallpaperSpec> = listOf(
        SampleWallpaperSpec("alpine_dusk.jpg", "Alpine Dusk"),
        SampleWallpaperSpec("aurora_slate.jpg", "Nordic Aurora"),
        SampleWallpaperSpec("obsidian_waves.jpg", "Obsidian Glass"),
        SampleWallpaperSpec("desert_dunes.jpg", "Terracotta Dunes"),
        SampleWallpaperSpec("emerald_canopy.jpg", "Emerald Mist"),
        SampleWallpaperSpec("coastal_mist.jpg", "Coastal Dawn")
    )
}

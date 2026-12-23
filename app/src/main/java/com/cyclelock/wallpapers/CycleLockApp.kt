package com.cyclelock.wallpapers

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.cyclelock.wallpapers.data.db.AppDatabase
import com.cyclelock.wallpapers.data.prefs.SettingsDataStore
import com.cyclelock.wallpapers.data.repository.WallpaperRepository
import com.cyclelock.wallpapers.domain.ImageCacheManager
import com.cyclelock.wallpapers.wallpaper.WallpaperEngine

class CycleLockApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var settingsDataStore: SettingsDataStore
        private set
    lateinit var imageCacheManager: ImageCacheManager
        private set
    lateinit var wallpaperEngine: WallpaperEngine
        private set
    lateinit var repository: WallpaperRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        settingsDataStore = SettingsDataStore(this)
        imageCacheManager = ImageCacheManager(this)
        wallpaperEngine = WallpaperEngine(
            context = this,
            wallpaperDao = database.wallpaperDao(),
            historyDao = database.historyDao(),
            settingsDataStore = settingsDataStore,
            imageCacheManager = imageCacheManager
        )
        repository = WallpaperRepository(
            wallpaperDao = database.wallpaperDao(),
            historyDao = database.historyDao(),
            settingsDataStore = settingsDataStore,
            imageCacheManager = imageCacheManager,
            wallpaperEngine = wallpaperEngine
        )

        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "cyclelock_rotation_service"
    }
}

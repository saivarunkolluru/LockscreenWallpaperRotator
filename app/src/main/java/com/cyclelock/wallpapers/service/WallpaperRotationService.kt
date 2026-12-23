package com.cyclelock.wallpapers.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.cyclelock.wallpapers.CycleLockApp
import com.cyclelock.wallpapers.MainActivity
import com.cyclelock.wallpapers.R
import com.cyclelock.wallpapers.data.model.RotationSettings
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.data.model.TriggerSource
import com.cyclelock.wallpapers.util.ServiceStateTracker
import com.cyclelock.wallpapers.util.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Persistent Foreground Service that keeps a dynamic BroadcastReceiver registered for
 * ACTION_SCREEN_OFF and ACTION_USER_PRESENT so the lock screen wallpaper updates immediately.
 */
class WallpaperRotationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverRegistered = false
    private var observerJob: Job? = null
    private var isInForeground = false

    private val screenEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            Log.d(TAG, "Received system broadcast: $action")
            serviceScope.launch {
                val app = applicationContext as CycleLockApp
                val settings = app.repository.getSettingsSnapshot()
                if (!settings.isEnabled) return@launch

                when {
                    action == Intent.ACTION_SCREEN_OFF &&
                        settings.switchFrequency == SwitchFrequency.EVERY_SCREEN_LOCK -> {
                        rotateWithWakeLock(TriggerSource.SCREEN_OFF)
                    }

                    action == Intent.ACTION_USER_PRESENT &&
                        settings.switchFrequency == SwitchFrequency.EVERY_UNLOCK -> {
                        rotateWithWakeLock(TriggerSource.USER_PRESENT)
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Service created")
        ServiceStateTracker.setRunning(true)
        registerScreenReceiver()
        observeStateForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        Log.d(TAG, "onStartCommand action=$action")

        when (action) {
            ACTION_PAUSE -> {
                serviceScope.launch {
                    val app = applicationContext as CycleLockApp
                    app.repository.setEnabled(false)
                    TimedRotationWorker.cancel(applicationContext)
                    stopForegroundAndSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_STOP -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            ACTION_SKIP_NEXT -> {
                ensureForeground(buildNotification("Switching wallpaper…"))
                serviceScope.launch {
                    rotateWithWakeLock(TriggerSource.NOTIFICATION_ACTION)
                    val app = applicationContext as CycleLockApp
                    val settings = app.repository.getSettingsSnapshot()
                    if (!settings.isEnabled) {
                        stopForegroundAndSelf()
                    }
                }
            }

            else -> {
                ensureForeground(buildNotification("Listening for screen lock events"))
                serviceScope.launch {
                    val app = applicationContext as CycleLockApp
                    val settings = app.repository.getSettingsSnapshot()
                    if (!settings.isEnabled) {
                        Log.i(TAG, "Rotation disabled; stopping service.")
                        stopForegroundAndSelf()
                    } else if (settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL &&
                        !settings.persistentNotificationEnabled
                    ) {
                        Log.i(TAG, "Timed mode without persistent notification; handing off to WorkManager.")
                        TimedRotationWorker.schedule(applicationContext, settings.timedIntervalMinutes)
                        stopForegroundAndSelf()
                    }
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        Log.i(TAG, "Service destroyed")
        observerJob?.cancel()
        unregisterScreenReceiver()
        ServiceStateTracker.setRunning(false)
        isInForeground = false
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeStateForNotification() {
        val app = applicationContext as CycleLockApp
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            combine(
                app.repository.settingsFlow,
                app.repository.wallpapersFlow
            ) { settings, wallpapers ->
                settings to wallpapers.size
            }.collect { (settings, count) ->
                if (!isInForeground) return@collect
                val subtitle = formatStatusSubtitle(settings, count)
                val notification = buildNotification(subtitle)
                val nm = getSystemService(android.app.NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun formatStatusSubtitle(settings: RotationSettings, poolCount: Int): String {
        val triggerText = when (settings.switchFrequency) {
            SwitchFrequency.EVERY_SCREEN_LOCK -> "Rotates on every lock"
            SwitchFrequency.EVERY_UNLOCK -> "Rotates on every unlock"
            SwitchFrequency.TIMED_INTERVAL -> TimeFormatters.formatIntervalLabel(settings.timedIntervalMinutes)
        }
        val poolText = if (poolCount == 0) {
            "Add wallpapers to start"
        } else {
            "$poolCount ${if (poolCount == 1) "wallpaper" else "wallpapers"} · ${settings.rotationMode.label}"
        }
        return "$triggerText · $poolText"
    }

    private suspend fun rotateWithWakeLock(source: TriggerSource) {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "CycleLock:WallpaperSwap"
        )
        try {
            wakeLock?.acquire(WAKELOCK_TIMEOUT_MS)
            val app = applicationContext as CycleLockApp
            app.repository.rotateToNext(source)
        } catch (e: Exception) {
            Log.e(TAG, "Error during wallpaper rotation ($source): ${e.message}", e)
        } finally {
            try {
                if (wakeLock?.isHeld == true) {
                    wakeLock.release()
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "WakeLock already released: ${e.message}")
            }
        }
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenEventReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
        Log.d(TAG, "Registered dynamic screen event BroadcastReceiver")
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(screenEventReceiver)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Screen receiver already unregistered: ${e.message}")
        } finally {
            receiverRegistered = false
        }
    }

    private fun ensureForeground(notification: Notification) {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        isInForeground = true
    }

    private fun stopForegroundAndSelf() {
        isInForeground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val skipIntent = Intent(this, WallpaperRotationService::class.java).apply {
            action = ACTION_SKIP_NEXT
        }
        val skipPendingIntent = PendingIntent.getService(
            this,
            REQUEST_SKIP,
            skipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, WallpaperRotationService::class.java).apply {
            action = ACTION_PAUSE
        }
        val pausePendingIntent = PendingIntent.getService(
            this,
            REQUEST_PAUSE,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CycleLockApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_wallpaper)
            .setContentTitle(getString(R.string.notification_title_active))
            .setContentText(contentText)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                R.drawable.ic_notification_wallpaper,
                getString(R.string.notification_action_skip),
                skipPendingIntent
            )
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.notification_action_pause),
                pausePendingIntent
            )
            .build()
    }

    companion object {
        private const val TAG = "WallpaperService"
        private const val NOTIFICATION_ID = 4101
        private const val WAKELOCK_TIMEOUT_MS = 10_000L
        private const val REQUEST_OPEN_APP = 100
        private const val REQUEST_SKIP = 101
        private const val REQUEST_PAUSE = 102

        const val ACTION_START = "com.cyclelock.wallpapers.action.START"
        const val ACTION_STOP = "com.cyclelock.wallpapers.action.STOP"
        const val ACTION_PAUSE = "com.cyclelock.wallpapers.action.PAUSE"
        const val ACTION_SKIP_NEXT = "com.cyclelock.wallpapers.action.SKIP_NEXT"

        fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, WallpaperRotationService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start foreground service: ${e.message}", e)
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WallpaperRotationService::class.java)
            context.stopService(intent)
        }

        /**
         * Keeps the foreground service and WorkManager schedule synchronized with user settings.
         */
        fun syncWithSettings(context: Context, settings: RotationSettings) {
            if (!settings.isEnabled) {
                TimedRotationWorker.cancel(context)
                stop(context)
                return
            }

            if (settings.switchFrequency == SwitchFrequency.TIMED_INTERVAL) {
                TimedRotationWorker.schedule(context, settings.timedIntervalMinutes)
                if (settings.persistentNotificationEnabled) {
                    start(context)
                } else {
                    stop(context)
                }
            } else {
                TimedRotationWorker.cancel(context)
                start(context)
            }
        }
    }
}

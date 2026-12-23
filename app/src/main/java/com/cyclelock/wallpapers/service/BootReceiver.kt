package com.cyclelock.wallpapers.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.cyclelock.wallpapers.CycleLockApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automatically restores wallpaper rotation service and WorkManager schedules after device reboot
 * or app updates.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        Log.i(TAG, "Received $action — checking rotation settings")
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as CycleLockApp
                val settings = app.repository.getSettingsSnapshot()
                if (settings.isEnabled) {
                    Log.i(TAG, "Restarting wallpaper rotation after $action")
                    WallpaperRotationService.syncWithSettings(context.applicationContext, settings)
                } else {
                    Log.d(TAG, "Rotation is paused; skipping auto-start")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore rotation service on boot: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}

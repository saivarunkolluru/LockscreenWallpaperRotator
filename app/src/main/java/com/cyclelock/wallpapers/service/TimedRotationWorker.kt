package com.cyclelock.wallpapers.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cyclelock.wallpapers.CycleLockApp
import com.cyclelock.wallpapers.data.model.SwitchFrequency
import com.cyclelock.wallpapers.data.model.TriggerSource
import java.util.concurrent.TimeUnit

/**
 * WorkManager periodic worker providing battery-friendly timed wallpaper rotation fallback.
 */
class TimedRotationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as CycleLockApp
        val settings = app.repository.getSettingsSnapshot()
        if (!settings.isEnabled || settings.switchFrequency != SwitchFrequency.TIMED_INTERVAL) {
            Log.d(TAG, "Skipping timed work (enabled=${settings.isEnabled}, freq=${settings.switchFrequency})")
            return Result.success()
        }

        Log.i(TAG, "Running scheduled wallpaper rotation")
        app.repository.rotateToNext(TriggerSource.TIMED_INTERVAL)
        return Result.success()
    }

    companion object {
        private const val TAG = "TimedRotationWorker"
        private const val UNIQUE_WORK_NAME = "cyclelock_timed_rotation"

        fun schedule(context: Context, intervalMinutes: Int) {
            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val request = PeriodicWorkRequestBuilder<TimedRotationWorker>(
                safeMinutes,
                TimeUnit.MINUTES
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
            Log.i(TAG, "Scheduled timed rotation every $safeMinutes min")
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
            Log.d(TAG, "Cancelled timed rotation worker")
        }
    }
}

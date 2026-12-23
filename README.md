# CycleLock Wallpapers (`LockscreenWallpaperRotator`)

Native Android application built with **Kotlin**, **Jetpack Compose**, and **Material Design 3** that automatically rotates your lock screen wallpaper every time your screen turns off.

## Key Features
- **Lock Screen Only by Default**: Uses `WallpaperManager.setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)` with an optional toggle in Settings to update both Lock & Home screens (`FLAG_LOCK | FLAG_SYSTEM`).
- **Immediate Screen-Off Rotation**: Persistent `specialUse` Foreground Service (`WallpaperRotationService`) dynamically registers a `BroadcastReceiver` for `Intent.ACTION_SCREEN_OFF` (and `Intent.ACTION_USER_PRESENT` for the *Every Unlock* option), protected by a timed partial `WakeLock`.
- **Notification Controls**: Low-priority silent ongoing notification with **Next Wallpaper** and **Pause** actions.
- **Timed Interval Fallback**: Uses `WorkManager` (`TimedRotationWorker`) for 15m / 1h / 6h / 24h schedules.
- **Reboot Resilience**: `BootReceiver` listens for `BOOT_COMPLETED`, `QUICKBOOT_POWERON`, and `MY_PACKAGE_REPLACED` to restore active rotation.
- **Persistent Storage & Resilient Caching**:
  - **Room Database** (`wallpapers`, `rotation_history`) stores pool order, framing mode, error status, and history logs.
  - **Jetpack DataStore** stores rotation settings, current index, last wallpaper ID, and onboarding status.
  - Calls `contentResolver.takePersistableUriPermission()` and caches a high-res oriented copy inside `filesDir/wallpapers/` so images survive reboots and provider revocations.
- **Memory-Safe Bitmap Pipeline**: `inJustDecodeBounds` + `inSampleSize` downscaling, EXIF rotation correction, `Fill/Crop`, `Center`, and `Fit` framing, OOM retry at half resolution, and automatic fallback to the next valid wallpaper.
- **6 Bundled Sample Wallpapers**: Stored in `app/src/main/assets/samples/` for one-tap testing before importing personal photos.
- **5 Compose Screens**: Dashboard, Wallpaper Pool (staggered grid, Photo Picker, multi-select delete, reorder dialog, full-screen pager preview w/ framing selector), Settings, History & Logs, and 4-step Onboarding.

## Build & Install
Requires JDK 17+ and Android SDK 35.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Architecture
- `data/db`: Room database, entities, and DAOs
- `data/prefs`: Preferences DataStore wrapper
- `data/repository`: Coordinates DB, prefs, image caching, and wallpaper engine
- `domain`: `RotationSelector` (pure Kotlin testable logic) and `ImageCacheManager`
- `wallpaper`: `WallpaperEngine` (`WallpaperManager` wrapper with mutex & fallback)
- `service`: `WallpaperRotationService`, `BootReceiver`, and `TimedRotationWorker`
- `ui`: Material 3 theme, `MainViewModel`, navigation scaffold, reusable cards/dialogs, and 5 screens

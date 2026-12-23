# Keep Room entities/DAOs and DataStore models
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep class com.cyclelock.wallpapers.service.TimedRotationWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-dontwarn androidx.room.paging.**
-dontwarn okhttp3.**
-dontwarn okio.**

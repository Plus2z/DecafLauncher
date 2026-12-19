-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

-keepclassmembers enum dev.decaf.launcher.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-dontwarn com.google.errorprone.annotations.**

-dontwarn java.lang.instrument.**
-dontwarn sun.misc.Signal
-dontwarn sun.misc.SignalHandler

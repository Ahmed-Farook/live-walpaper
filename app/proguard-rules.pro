# Glance pulls in WorkManager, whose Room database is created by class name at startup.
# Without this, R8 renames WorkDatabase_Impl and release builds crash on launch.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

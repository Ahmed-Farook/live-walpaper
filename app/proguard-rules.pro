# The widget runs on Glance and WorkManager, which create these by class name. Their own rules cover
# this with android.r8.strictFullModeForKeepRules=false (gradle.properties); these make it explicit.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

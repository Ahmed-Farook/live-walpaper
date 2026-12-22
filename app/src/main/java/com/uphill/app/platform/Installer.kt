package com.uphill.app.platform

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.uphill.app.BuildConfig
import com.uphill.app.data.Updates
import java.io.File

/** This system's file in every GitHub release. Installed apps look for this exact name, so it must not change. */
const val INSTALLER = "Uphill-Android.apk"

/** Test builds only (-PupdateFeed=…): reads update.json and the APK from there instead of GitHub. */
val UPDATE_FEED: String? = BuildConfig.UPDATE_FEED.ifEmpty { null }

const val CAN_INSTALL_UPDATES = true

const val UPDATE_ENDING = "Your phone may ask you to confirm. Uphill closes when it's done, so open it again."

@SuppressLint("StaticFieldLeak") // the application, which lives as long as the process
private lateinit var app: Context

fun prepareUpdates(context: Context) { app = context.applicationContext }

fun updateFolder(): File = File(app.cacheDir, "update")

/**
 * Hands the APK to Android, which checks that it is signed like this app and asks the user. From
 * Android 12 on, it no longer asks once an update has been installed this way before.
 */
fun installUpdate(file: File) {
    val installer = app.packageManager.packageInstaller
    installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(app.packageName)
        setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    installer.openSession(installer.createSession(params)).use { session ->
        session.openWrite("uphill.apk", 0, file.length()).use { out ->
            file.inputStream().use { it.copyTo(out) }
            session.fsync(out)
        }
        file.delete()
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0 // Android adds the outcome to it
        val report = Intent(app, UpdateReceiver::class.java)
        session.commit(PendingIntent.getBroadcast(app, 0, report, PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender)
    }
}

/** Hears from Android how the installation is going. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val question = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return Updates.installEnded(failed = true)
                runCatching { context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Updates.installEnded(failed = true) }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Updates.installEnded(failed = false)
            else -> Updates.installEnded(failed = true)
        }
    }
}

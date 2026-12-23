package com.uphill.app.platform

import android.accounts.Account
import android.content.Context
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.uphill.app.BuildConfig
import com.uphill.app.data.SignInNeeded
import com.uphill.app.data.Sync
import com.uphill.app.data.TaskStore
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** For tests only: a stand-in for Google at this address. */
val GOOGLE_TEST: String? = BuildConfig.GOOGLE_TEST.ifEmpty { null }

/** False in a build made without Google's client id, which can't sync. */
val SYNC_AVAILABLE = BuildConfig.SYNC || GOOGLE_TEST != null

private val SCOPES = listOf(Scope("https://www.googleapis.com/auth/drive.appdata"))

private lateinit var app: Context
/** From signing in, until it is known which account that was and Play services can be asked for more. */
@Volatile private var first: String? = null

fun prepareGoogle(context: Context) {
    app = context.applicationContext
}

/** Google Play services keeps the user signed in, and knows this app by its signature. */
internal suspend fun googleToken(email: String, rejected: String?): String {
    if (GOOGLE_TEST != null) return "test"
    first?.let { if (it != rejected) return it }
    first = null
    val client = Identity.getAuthorizationClient(app)
    try {
        if (rejected != null) Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(rejected).build()), 20, TimeUnit.SECONDS)
        val request = AuthorizationRequest.builder().setRequestedScopes(SCOPES)
        if (email.isNotEmpty()) request.setAccount(Account(email, "com.google"))
        val result = Tasks.await(client.authorize(request.build()), 20, TimeUnit.SECONDS)
        return result.accessToken?.takeUnless { result.hasResolution() } ?: throw SignInNeeded()
    } catch (e: ExecutionException) {
        throw IOException(e)
    } catch (e: java.util.concurrent.TimeoutException) {
        throw IOException(e)
    }
}

internal fun forgetGoogle() { first = null }

@Composable
fun rememberGoogleSignIn(): () -> Unit {
    val context = LocalContext.current
    val client = remember(context) { Identity.getAuthorizationClient(context) }
    fun done(result: AuthorizationResult) {
        first = result.accessToken
        if (first != null) Sync.turnOn() else Sync.signingIn(false)
    }
    fun failed(e: Throwable) {
        Log.w("Uphill", "Google sign-in", e)
        Sync.signingIn(false)
    }
    val screen = rememberLauncherForActivityResult(StartIntentSenderForResult()) { answer ->
        runCatching { client.getAuthorizationResultFromIntent(answer.data) }.fold(::done, ::failed)
    }
    return {
        Sync.signingIn(true)
        if (GOOGLE_TEST != null) Sync.turnOn() else {
            val request = AuthorizationRequest.builder().setRequestedScopes(SCOPES).setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT).build()
            client.authorize(request)
                .addOnSuccessListener { result ->
                    val question = result.pendingIntent
                    if (result.hasResolution() && question != null) screen.launch(IntentSenderRequest.Builder(question.intentSender).build()) else done(result)
                }
                .addOnFailureListener(::failed)
        }
    }
}

/** Sends what was changed from the widget, or without a connection, even if Android has since closed Uphill. */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        TaskStore.init(applicationContext)
        return if (Sync.now() || runAttemptCount > 5) Result.success() else Result.retry()
    }
}

internal fun syncSoon(context: Context) {
    if (!Sync.state.value.on) return
    val work = OneTimeWorkRequestBuilder<SyncWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInitialDelay(10, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.REPLACE, work)
}

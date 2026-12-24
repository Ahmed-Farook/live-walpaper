package com.uphill.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uphill.app.data.GoogleCalendar
import com.uphill.app.data.Sync
import com.uphill.app.data.SyncProblem
import com.uphill.app.data.SyncState
import com.uphill.app.platform.rememberGoogleSignIn
import kotlinx.coroutines.delay

/** The same tasks on every device, through the user's own Google Drive. */
@Composable
internal fun SyncSettings() {
    val sync by Sync.state.collectAsState()
    val signIn = rememberGoogleSignIn(Sync)
    SyncGroup(sync, signIn, onCancel = { Sync.signingIn(false) }, onTurnOff = Sync::turnOff)
}

@Composable
internal fun SyncGroup(sync: SyncState, onSignIn: () -> Unit, onCancel: () -> Unit, onTurnOff: () -> Unit) {
    if (!sync.on) {
        Group(
            "Sync",
            "Keeps your tasks the same on all your devices, through your own Google Drive. Uphill gets a hidden folder there, and can't see your other files.",
        ) {
            if (sync.signingIn) SecondaryButton("Waiting for Google. Cancel?", onClick = onCancel)
            else SecondaryButton("Continue with Google", onClick = onSignIn)
        }
        return
    }
    AccountGroup("Sync", sync, null, { news(sync, it) }, onSignIn, onTurnOff)
}

/** Today's and tomorrow's events, shown above the tasks. */
@Composable
internal fun CalendarSettings() {
    val calendar by GoogleCalendar.state.collectAsState()
    CalendarGroup(calendar, rememberGoogleSignIn(GoogleCalendar), onCancel = { GoogleCalendar.signingIn(false) }, onTurnOff = GoogleCalendar::turnOff)
}

@Composable
internal fun CalendarGroup(calendar: SyncState, onSignIn: () -> Unit, onCancel: () -> Unit, onTurnOff: () -> Unit) {
    if (!calendar.on) {
        Group(
            "Google Calendar",
            "Shows today's and tomorrow's events above your tasks. Uphill only reads titles and times from your main calendar. It can't change anything there, and the events stay on this device.",
        ) {
            if (calendar.signingIn) SecondaryButton("Waiting for Google. Cancel?", onClick = onCancel)
            else SecondaryButton("Connect Google Calendar", onClick = onSignIn)
        }
        return
    }
    AccountGroup("Google Calendar", calendar, "Turn it on once on each device where you want to see your events.", { calendarNews(calendar, it) }, onSignIn, onTurnOff)
}

/** Which account it is, how things are going, and the way out. */
@Composable
private fun AccountGroup(title: String, sync: SyncState, note: String?, news: (Long) -> String, onSignIn: () -> Unit, onTurnOff: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sync.syncedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(20_000)
        }
    }
    Group(title, note) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(sync.account.ifEmpty { "On" }, style = Type.body, color = P.text)
                Text(news(now), style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp))
            }
            if (sync.problem == SyncProblem.SIGN_IN) PillButton("Sign in", primary = true, onClick = onSignIn)
            PillButton("Turn off", primary = false, onClick = onTurnOff)
        }
    }
}

private fun news(sync: SyncState, now: Long): String {
    val minutes = (now - sync.syncedAt) / 60_000
    return when {
        sync.problem == SyncProblem.SIGN_IN -> "Google wants you to sign in again."
        sync.problem == SyncProblem.OFFLINE -> "Can't reach Google Drive. Your changes are safe and will sync later."
        sync.problem == SyncProblem.REFUSED -> "Google Drive refused. Try turning sync off and on again."
        sync.syncedAt == 0L -> "Syncing"
        minutes < 1 -> "Synced just now"
        minutes < 60 -> "Synced $minutes min ago"
        else -> "Synced a while ago"
    }
}

private fun calendarNews(calendar: SyncState, now: Long): String {
    val minutes = (now - calendar.syncedAt) / 60_000
    return when {
        calendar.problem == SyncProblem.SIGN_IN -> "Google wants you to sign in again."
        calendar.problem == SyncProblem.OFFLINE -> "Can't reach Google Calendar. You see your events as they were last time."
        calendar.problem == SyncProblem.REFUSED -> "Google Calendar refused. Try turning it off and on again."
        calendar.syncedAt == 0L -> "Getting your events"
        minutes < 1 -> "Updated just now"
        minutes < 60 -> "Updated $minutes min ago"
        else -> "Updated a while ago"
    }
}

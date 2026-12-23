package com.uphill.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.Check
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Update
import com.uphill.app.data.UpdateStep
import com.uphill.app.data.Updates
import com.uphill.app.platform.CAN_INSTALL_UPDATES
import com.uphill.app.platform.UPDATE_ENDING

/**
 * Slides in above the screen when a newer version is out. Closing it hides that version for good; it
 * also stays away during a focus session, when nothing should ask for attention.
 */
@Composable
fun UpdateBanner(state: AppState, version: String) {
    LaunchedEffect(version) { Updates.watch(version) }
    val inFront = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(inFront) { if (inFront) Updates.returned() }
    val available by Updates.available.collectAsState()
    val step by Updates.step.collectAsState()
    val update = available?.takeIf { it.version != state.settings.dismissedUpdate && state.focus == null }
    // Kept while the banner slides away, or it would empty first.
    var shown by remember { mutableStateOf<Update?>(null) }
    if (update != null) shown = update

    AnimatedVisibility(update != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        shown?.let { UpdateCard(it, step, onClose = { TaskStore.dismissUpdate(it.version) }) }
    }
}

@Composable
internal fun UpdateCard(update: Update, step: UpdateStep?, onClose: () -> Unit) {
    val links = LocalUriHandler.current
    val busy = step is UpdateStep.Downloading || step == UpdateStep.Installing
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth()
            .clip(RoundedCornerShape(M.corner + 2.dp)).background(P.surface),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    when (step) {
                        is UpdateStep.Downloading -> "Downloading ${update.version}"
                        UpdateStep.Installing -> "Installing ${update.version}"
                        UpdateStep.Failed -> "The update didn't go through"
                        null -> "Version ${update.version} is here"
                    },
                    style = Type.body.copy(fontWeight = FontWeight.Bold), color = P.text,
                )
                Text(
                    when (step) {
                        is UpdateStep.Downloading, UpdateStep.Installing -> UPDATE_ENDING
                        UpdateStep.Failed -> "Try again, or download it from the website."
                        null -> update.summary
                    },
                    style = Type.caption.copy(lineHeight = 19.sp), color = P.textSecondary,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                )
                if (step == UpdateStep.Failed) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Try again", primary = true) { Updates.install(update) }
                        PillButton("Website", primary = false) { runCatching { links.openUri(update.url) } }
                    }
                }
            }
            when {
                step is UpdateStep.Downloading ->
                    Text("${(step.fraction * 100).toInt()}%", style = Type.body, color = P.textSecondary, modifier = Modifier.padding(end = 10.dp))
                step == null -> PillButton("Update", primary = true) {
                    // A copy that can't replace itself, or a release without a checksum, is left to the browser.
                    if (CAN_INSTALL_UPDATES && update.sha256 != null) Updates.install(update) else runCatching { links.openUri(update.url) }
                }
            }
            if (!busy) {
                Box(
                    Modifier.padding(start = 2.dp).size(M.hit).clip(RoundedCornerShape(50)).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Close, "Hide this update", tint = P.textTertiary, modifier = Modifier.size(if (M.desktop) 16.dp else 20.dp))
                }
            }
        }
        if (busy) {
            val fraction = (step as? UpdateStep.Downloading)?.fraction ?: 1f
            Box(Modifier.fillMaxWidth().height(3.dp).background(P.surfaceStrong)) {
                Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(P.primary))
            }
        }
    }
}

/** The foot of Settings: the running version, and a way to look for a newer one without waiting. */
@Composable
internal fun VersionRow(version: String) {
    val check by Updates.check.collectAsState()
    val available by Updates.available.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Uphill $version", style = Type.body, color = P.text)
            val news = when {
                check == Check.LOOKING -> "Looking for updates"
                available != null -> "Version ${available!!.version} is here"
                check == Check.DONE -> "You have the newest version"
                check == Check.OFFLINE -> "Couldn't reach GitHub. Try again in a moment."
                else -> null
            }
            if (news != null) Text(news, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp))
        }
        if (check != Check.LOOKING) {
            PillButton(if (available != null) "Show update" else "Check for updates", primary = false) {
                // Brings back a banner that was closed.
                TaskStore.dismissUpdate("")
                if (available == null) Updates.ask()
            }
        }
    }
}

package com.uphill.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Update
import com.uphill.app.data.Updates

/**
 * Slides in above the screen when a newer version is out. Closing it hides that version for good; it
 * also stays away during a focus session, when nothing should ask for attention.
 */
@Composable
fun UpdateBanner(state: AppState, version: String) {
    LaunchedEffect(version) { Updates.watch(version) }
    val available by Updates.available.collectAsState()
    val update = available?.takeIf { it.version != state.settings.dismissedUpdate && state.focus == null }
    // Kept while the banner slides away, or it would empty first.
    var shown by remember { mutableStateOf<Update?>(null) }
    if (update != null) shown = update

    AnimatedVisibility(update != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        shown?.let { UpdateCard(it, onClose = { TaskStore.dismissUpdate(it.version) }) }
    }
}

@Composable
internal fun UpdateCard(update: Update, onClose: () -> Unit) {
    val links = LocalUriHandler.current
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth()
            .clip(RoundedCornerShape(M.corner + 2.dp)).background(P.surface)
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Version ${update.version} is here", style = Type.body.copy(fontWeight = FontWeight.Bold), color = P.text)
            Text(
                update.summary, style = Type.caption.copy(lineHeight = 19.sp), color = P.textSecondary,
                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
            )
        }
        PillButton("Update", primary = true) { runCatching { links.openUri(update.url) } }
        Box(
            Modifier.padding(start = 2.dp).size(M.hit).clip(RoundedCornerShape(50)).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Close, "Hide this update", tint = P.textTertiary, modifier = Modifier.size(if (M.desktop) 16.dp else 20.dp))
        }
    }
}

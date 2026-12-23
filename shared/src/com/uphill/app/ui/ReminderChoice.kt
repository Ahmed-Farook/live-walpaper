package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.data.parseTime
import com.uphill.app.data.timeText
import com.uphill.app.platform.rememberNotifications

private val TIMES = listOf(9 * 60, 13 * 60, 18 * 60)

/** When to remind of a task: never, at a usual time, or at any other one typed in. [past] tells which times have gone by. */
@Composable
fun ReminderChoice(time: Int, past: (Int) -> Boolean, onSet: (Int) -> Unit) {
    val notifications = rememberNotifications()
    var custom by remember { mutableStateOf(time >= 0 && time !in TIMES) }
    var field by remember { mutableStateOf(TextFieldValue(if (custom) timeText(time) else "")) }
    val typed = field.text
    // Counts the presses of "Other": each puts the cursor in the field, ready to replace what is there.
    var asked by remember { mutableStateOf(0) }
    fun set(value: Int) {
        onSet(value)
        if (value >= 0 && !notifications.allowed) notifications.ask()
    }
    Column {
        Segmented(
            listOf(-1) + TIMES + null, if (custom) null else time,
            { if (it == null) "Other" else if (it < 0) "Off" else timeText(it).replace(":00", "") },
            {
                custom = it == null
                if (it != null) set(it) else asked++
            },
            track = P.surfaceStrong, thumb = if (P.dark) P.textTertiary else androidx.compose.ui.graphics.Color.White,
        )
        if (custom) {
            val focus = remember { FocusRequester() }
            val focusManager = LocalFocusManager.current
            LaunchedEffect(asked) {
                if (asked == 0) return@LaunchedEffect
                focus.requestFocus()
                field = field.copy(selection = TextRange(0, field.text.length))
            }
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().height(if (M.desktop) 40.dp else 48.dp)
                    .clip(RoundedCornerShape(M.corner)).background(P.surfaceStrong).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = field,
                    onValueChange = { new ->
                        if (new.text.length <= 9) {
                            field = new
                            parseTime(new.text)?.let(onSet)
                        }
                    },
                    singleLine = true,
                    textStyle = Type.body.copy(color = P.text, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(P.text),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        parseTime(typed)?.let(::set)
                        focusManager.clearFocus()
                    }),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Reminder time" },
                    decorationBox = { inner ->
                        Box {
                            if (typed.isEmpty()) Text("Type a time, like 7:30 pm", style = Type.body, color = P.textSecondary)
                            inner()
                        }
                    },
                )
            }
        }
        val now = if (custom) parseTime(typed) else time.takeIf { it >= 0 }
        val note = when {
            custom && typed.isNotEmpty() && now == null -> "That isn't a time. Try 7:30 pm or 19:30."
            now == null -> null
            !notifications.allowed -> null
            past(now) -> "${timeText(now)} has already passed today."
            custom -> "Reminds you at ${timeText(now)}."
            else -> null
        }
        if (note != null) Text(note, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        if (now != null && !notifications.allowed) NotificationsOff(notifications.ask)
    }
}

@Composable
private fun NotificationsOff(onAsk: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Uphill can't show notifications yet.", style = Type.caption, color = P.textSecondary, modifier = Modifier.weight(1f).padding(end = 12.dp))
        PillButton("Allow", primary = true, onClick = onAsk)
    }
}

/** One nudge in the evening, and only on a day that isn't finished. */
@Composable
fun ReminderSettings(state: AppState) {
    val notifications = rememberNotifications()
    val hour = state.settings.eveningNudge
    Group("Evening nudge", "One reminder, only if today's climb isn't finished. To be reminded of a single task, press \u22EF on it." + notifications.limits) {
        Segmented(listOf(0, 18, 19, 20, 21), hour, { if (it == 0) "Off" else "${it - 12} PM" }, {
            TaskStore.setEveningNudge(it)
            if (it != 0 && !notifications.allowed) notifications.ask()
        })
        if (hour != 0 && !notifications.allowed) NotificationsOff(notifications.ask)
    }
}

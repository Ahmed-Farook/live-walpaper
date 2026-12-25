package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uphill.app.data.MAX_NOTE_LENGTH
import com.uphill.app.data.MAX_STEPS
import com.uphill.app.data.MAX_STEP_LENGTH
import com.uphill.app.data.Step
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore

/**
 * A text that already exists, to change. It counts once the field is left: by pressing Enter, going
 * somewhere else, or closing what it is in. One that [wraps] is a single line of text, shown on as many as it needs.
 */
@Composable
internal fun EditField(
    value: String, description: String, style: TextStyle, modifier: Modifier = Modifier, hint: String = "",
    lines: Int = 1, limit: Int = Int.MAX_VALUE, needed: Boolean = false, wraps: Boolean = false, onDone: (String) -> Unit,
) {
    var field by remember(value) { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val text = field.text
    val focusManager = LocalFocusManager.current
    val latest by rememberUpdatedState(text)
    val before by rememberUpdatedState(value)
    val done by rememberUpdatedState(onDone)
    DisposableEffect(Unit) { onDispose { if (latest != before) done(latest) } }
    BasicTextField(
        value = field,
        onValueChange = { new ->
            // Enter on a real keyboard ends it; line breaks that are pasted become spaces.
            if (wraps && new.text.length == text.length + 1 && new.text.count { it == '\n' } == 1) focusManager.clearFocus()
            else field = new.copy(text = (if (wraps) new.text.replace('\n', ' ') else new.text).take(limit))
        },
        singleLine = lines == 1 && !wraps,
        maxLines = if (wraps) Int.MAX_VALUE else lines,
        textStyle = style.copy(color = P.text),
        cursorBrush = SolidColor(P.text),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier.semantics { contentDescription = description }
            .onFocusChanged { if (!it.isFocused && text != value) if (needed && text.isBlank()) field = TextFieldValue(value) else onDone(text) },
        decorationBox = { inner ->
            Box {
                if (text.isEmpty()) Text(hint, style = style, color = P.textSecondary)
                inner()
            }
        },
    )
}

private val box @Composable get() = Modifier.clip(RoundedCornerShape(M.corner)).background(P.surfaceStrong)
private val inset @Composable get() = Modifier.padding(horizontal = 14.dp, vertical = if (M.desktop) 10.dp else 13.dp)

/** The note and the steps among a task's options. */
@Composable
internal fun NoteAndSteps(task: Task) {
    EditField(
        task.note, "Note", Type.body, Modifier.fillMaxWidth().then(box).then(inset), hint = "Add a note",
        lines = 5, limit = MAX_NOTE_LENGTH,
    ) { TaskStore.setNote(task.id, it) }
    Column(Modifier.fillMaxWidth().then(box)) {
        task.steps.forEachIndexed { i, step ->
            key(i) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StepCircle(step.done, 16.dp)
                    EditField(
                        step.text, "Step ${i + 1}", Type.body, Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp), limit = MAX_STEP_LENGTH,
                    ) { new -> TaskStore.setSteps(task.id) { steps -> steps.mapIndexed { at, s -> if (at == i) s.copy(text = new) else s } } }
                    Box(
                        Modifier.size(M.hit).clip(CircleShape).clickable { TaskStore.setSteps(task.id) { steps -> steps.filterIndexed { at, _ -> at != i } } },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Close, "Remove step ${i + 1}", tint = P.textSecondary, modifier = Modifier.size(16.dp)) }
                }
            }
        }
        if (task.steps.size < MAX_STEPS) NewStep(task)
    }
}

@Composable
private fun NewStep(task: Task) {
    var text by remember { mutableStateOf("") }
    fun add() {
        if (text.isNotBlank()) TaskStore.setSteps(task.id) { it + Step(text) }
        text = ""
    }
    DisposableEffect(Unit) { onDispose { add() } }
    Row(Modifier.fillMaxWidth().then(inset), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Add, null, tint = P.textSecondary, modifier = Modifier.size(16.dp))
        BasicTextField(
            value = text,
            onValueChange = { text = it.take(MAX_STEP_LENGTH) },
            singleLine = true,
            textStyle = Type.body.copy(color = P.text),
            cursorBrush = SolidColor(P.text),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            // The cursor stays, ready for the next one.
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f).padding(start = 12.dp).semantics { contentDescription = "New step" }.onFocusChanged { if (!it.isFocused) add() },
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text(if (task.steps.isEmpty()) "Break it into small steps" else "Add a step", style = Type.body, color = P.textSecondary)
                    field()
                }
            },
        )
    }
}

/** Below a task in the list: its steps, to tick one by one. Those of a later day only show. */
@Composable
internal fun StepLines(task: Task, planned: Boolean) {
    Column(Modifier.fillMaxWidth().padding(start = M.textStart - 10.dp, end = 12.dp, bottom = 8.dp)) {
        task.steps.forEachIndexed { i, step ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .then(if (planned) Modifier else Modifier.toggleable(step.done, role = Role.Checkbox) { TaskStore.tickStep(task.id, i) })
                    .heightIn(min = if (M.desktop) 30.dp else 44.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepCircle(step.done, if (M.desktop) 15.dp else 18.dp)
                Text(
                    step.text, style = Type.caption, color = if (step.done) P.textTertiary else P.text,
                    textDecoration = if (step.done) TextDecoration.LineThrough else null, modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun StepCircle(done: Boolean, size: Dp) {
    if (done) Box(Modifier.size(size).clip(CircleShape).background(P.accent)) else Box(Modifier.size(size).border(1.5.dp, P.textTertiary, CircleShape))
}

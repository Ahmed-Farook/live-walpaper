package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * A few usual numbers side by side, and "Custom" to type any other within [range]. A typed number
 * counts as soon as it is valid. [advice] may have something to say about it.
 */
@Composable
fun NumberChoice(
    presets: List<Int>,
    value: Int,
    label: (Int) -> String,
    unit: String,
    range: IntRange,
    onSet: (Int) -> Unit,
    modifier: Modifier = Modifier,
    advice: (Int) -> String? = { null },
) {
    var custom by remember { mutableStateOf(value !in presets) }
    var tapped by remember { mutableStateOf(false) }
    Column(modifier) {
        Segmented(
            presets + null, if (custom) null else value, { if (it == null) "Custom" else label(it) },
            {
                custom = it == null
                tapped = custom
                if (it != null) onSet(it)
            },
        )
        if (custom) NumberField(value, unit, range, onSet, advice, takeFocus = tapped)
    }
}

@Composable
private fun NumberField(value: Int, unit: String, range: IntRange, onSet: (Int) -> Unit, advice: (Int) -> String?, takeFocus: Boolean) {
    // Selected at first, so typing replaces the number instead of adding digits to it.
    var text by remember { mutableStateOf(TextFieldValue("$value", TextRange(0, "$value".length))) }
    val typed = text.text.toIntOrNull()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (takeFocus) focus.requestFocus() }

    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth().height(M.field)
            .clip(RoundedCornerShape(M.corner + 2.dp)).background(P.surface).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { new ->
                val digits = new.text.filter { it in '0'..'9' }.take("${range.last}".length)
                text = if (digits == new.text) new else TextFieldValue(digits, TextRange(digits.length))
                digits.toIntOrNull()?.takeIf { it in range }?.let(onSet)
            },
            singleLine = true,
            textStyle = Type.body.copy(color = P.text, fontWeight = FontWeight.Bold),
            cursorBrush = SolidColor(P.text),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.width(48.dp).focusRequester(focus)
                .semantics { contentDescription = "Number of $unit" }
                // Leaving an empty or impossible number behind goes back to the one in use.
                .onFocusChanged { if (!it.isFocused && text.text != "$value") text = TextFieldValue("$value") },
        )
        Text(unit, style = Type.body, color = P.textSecondary)
    }
    val message = if (typed == null || typed !in range) "Type a number from ${range.first} to ${range.last}." else advice(typed)
    if (message != null) {
        // It would otherwise appear below the window's edge, or under a phone's keyboard, and go unread.
        val view = remember { BringIntoViewRequester() }
        LaunchedEffect(message) { view.bringIntoView() }
        Text(
            message, style = Type.caption, color = P.text,
            modifier = Modifier.bringIntoViewRequester(view).padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 12.dp),
        )
    }
}

package com.uphill.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uphill.app.platform.IS_MAC
import com.uphill.app.platform.PROGRAM
import com.uphill.app.ui.Group
import com.uphill.app.ui.P
import com.uphill.app.ui.PillButton
import com.uphill.app.ui.Type
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

/** The Claude app's list of programs it may work with, of which Uphill is one entry. Everything else in it is left as it is. */
class ClaudeApp(private val folder: File) {
    private val file = File(folder, "claude_desktop_config.json")

    val installed get() = folder.isDirectory

    private fun read(): JSONObject? = if (!file.exists() || file.length() == 0L) JSONObject() else runCatching { JSONObject(file.readText()) }.getOrNull()

    fun connected(program: String): Boolean =
        read()?.optJSONObject("mcpServers")?.optJSONObject("uphill")?.optString("command") == program

    /** False when the file can't be understood; then it stays untouched. */
    fun set(program: String?): Boolean = runCatching {
        val json = read() ?: return false
        if (json.has("mcpServers") && json.optJSONObject("mcpServers") == null) return false
        val servers = json.optJSONObject("mcpServers") ?: JSONObject().also { json.put("mcpServers", it) }
        if (program == null) servers.remove("uphill")
        else servers.put("uphill", JSONObject().put("command", program).put("args", JSONArray(listOf("--mcp"))))
        if (file.exists()) Files.copy(file.toPath(), File(folder, "claude_desktop_config.before-uphill.json").toPath(), StandardCopyOption.REPLACE_EXISTING)
        val part = File(folder, "claude_desktop_config.json.uphill").apply { writeText(json.toString(2)) }
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        true
    }.getOrDefault(false)

    companion object {
        fun here() = ClaudeApp(
            if (IS_MAC) File(System.getProperty("user.home"), "Library/Application Support/Claude")
            else File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Claude"),
        )
    }
}

internal fun claudeCommand(program: String) = "claude mcp add --scope user uphill -- \"$program\" --mcp"

/** Lets an AI app on this computer work with the tasks. */
@Composable
fun AssistantSettings(claude: ClaudeApp = remember { ClaudeApp.here() }, program: String? = PROGRAM?.path) {
    if (program == null) return
    var connected by remember { mutableStateOf(claude.connected(program)) }
    var note by remember { mutableStateOf<String?>(null) }
    fun connect(on: Boolean) {
        note = when {
            !claude.set(if (on) program else null) -> "Uphill couldn't change Claude's settings file, so it left it alone."
            on -> "Connected. Quit Claude completely, open it again, and ask it to plan your day in Uphill."
            else -> "Disconnected. Claude forgets Uphill the next time it is opened."
        }
        connected = claude.connected(program)
    }
    Group(
        "AI assistants",
        "Lets Claude on this computer read and change your tasks when you ask it to. What it reads is sent to Anthropic, the company behind Claude. Off until you connect it.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (claude.installed) PillButton(if (connected) "Disconnect Claude app" else "Connect Claude app", primary = false) { connect(!connected) }
            PillButton("Copy command for Claude Code", primary = false) {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(claudeCommand(program)), null)
                note = "Copied. Paste it into a terminal and press Enter."
            }
        }
        note?.let { Text(it, style = Type.caption, color = P.text, modifier = Modifier.padding(start = 4.dp, top = 10.dp)) }
    }
}

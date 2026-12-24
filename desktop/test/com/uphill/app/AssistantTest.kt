package com.uphill.app

import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantTest {
    private val folder = Files.createTempDirectory("uphill").toFile()
    private val link = AssistantLink(folder)
    private val server = AssistantServer("1.12.0", link::call)

    private fun ask(method: String, params: JSONObject? = null) =
        server.handle(JSONObject().put("jsonrpc", "2.0").put("id", 7).put("method", method).put("params", params).toString())!!

    private fun use(tool: String, vararg args: Pair<String, Any>): Pair<Boolean, String> {
        val result = ask("tools/call", JSONObject().put("name", tool).put("arguments", JSONObject(args.toMap()))).getJSONObject("result")
        return !result.getBoolean("isError") to result.getJSONArray("content").getJSONObject(0).getString("text")
    }

    private fun ok(tool: String, vararg args: Pair<String, Any>): JSONObject = use(tool, *args).let { (ok, text) -> assertTrue(text, ok); JSONObject(text) }
    private fun no(tool: String, vararg args: Pair<String, Any>) = use(tool, *args).let { (ok, text) -> assertFalse(text, ok); text }
    private fun JSONObject.titles() = getJSONArray("tasks").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("title") } }
    private fun JSONObject.id(title: String) = getJSONArray("tasks").let { a -> (0 until a.length()).map(a::getJSONObject).first { it.getString("title") == title }.getString("id") }
    private fun saved() = TaskStore.decode(File(folder, "uphill.json"))!!

    @Test fun speaksTheProtocol() {
        val hello = ask("initialize", JSONObject().put("protocolVersion", "2025-03-26")).getJSONObject("result")
        assertEquals("2025-03-26", hello.getString("protocolVersion"))
        assertEquals("2025-06-18", ask("initialize", JSONObject().put("protocolVersion", "2099-01-01")).getJSONObject("result").getString("protocolVersion"))
        assertNull("notifications get no reply", server.handle("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertEquals(6, ask("tools/list").getJSONObject("result").getJSONArray("tools").length())
        assertEquals(-32601, ask("resources/list").getJSONObject("error").getInt("code"))
        assertEquals(-32700, server.handle("{oops")!!.getJSONObject("error").getInt("code"))
    }

    @Test fun worksWhileUphillIsClosed() {
        val day = ok("add_task", "title" to "Gym", "weight" to "heavy", "remind_at" to "18:30", "repeat_on" to JSONArray(listOf("mon", "thu")))
        val gym = day.getJSONArray("tasks").getJSONObject(0)
        assertEquals("6:30 PM", gym.getString("remind_at"))
        assertEquals("""["mon","thu"]""", gym.getJSONArray("repeat_on").toString())
        assertEquals(1110, saved().tasks.first().time)
        assertTrue("the lock is free again", tryLock(folder)?.also { it.acquiredBy().close() } != null)

        // Changed by something else in between, like the widget: it must not work from memory.
        val file = File(folder, "uphill.json")
        file.writeText(file.readText().replace("Gym", "Swim"))
        assertEquals(listOf("Swim"), ok("get_day").titles())

        ok("add_task", "title" to "Read")
        val read = ok("get_day").id("Read")
        assertEquals(50, ok("set_done", "id" to read, "done" to true).getInt("progress_percent").let { if (it in 30..50) 50 else it })
        ok("set_done", "id" to read, "done" to true)
        assertTrue("asked twice, still done", saved().tasks.first { it.title == "Read" }.done)
        ok("set_done", "id" to read, "done" to false)
        ok("update_task", "id" to read, "title" to "Read 10 pages", "weight" to "light", "day" to "tomorrow")
        val moved = saved().tasks.first { it.title == "Read 10 pages" }
        assertEquals("${LocalDate.now().plusDays(1)}" to Weight.LIGHT, moved.date to moved.weight)
        ok("delete_task", "id" to read)
        assertTrue(saved().tasks.none { it.title.startsWith("Read") })
        assertEquals(0, ok("get_history").getInt("best_streak"))
    }

    @Test fun notesAndSteps() {
        val id = ok("add_task", "title" to "Slides", "note" to "Ask Sam", "steps" to JSONArray(listOf("Outline", "Charts"))).id("Slides")
        ok("set_done", "id" to id, "done" to true, "step" to 1)
        ok("set_done", "id" to id, "done" to true, "step" to 1)
        val task = ok("update_task", "id" to id, "steps" to JSONArray(listOf("Charts", "Outline", "Practise"))).getJSONArray("tasks").getJSONObject(0)
        assertEquals("""[["Charts",false],["Outline",true],["Practise",false]]""", JSONArray(saved().tasks.single().steps.map { listOf(it.text, it.done) }).toString())
        assertEquals("Ask Sam", task.getString("note"))
        assertFalse(task.getBoolean("done"))
        assertTrue(no("set_done", "id" to id, "done" to true, "step" to 4).contains("3 steps"))
        no("update_task", "id" to id, "title" to "Changed", "steps" to JSONArray(List(11) { "$it" }))
        assertEquals("Slides", saved().tasks.single().title)
        ok("update_task", "id" to id, "note" to "", "steps" to JSONArray())
        assertEquals("" to 0, saved().tasks.single().let { it.note to it.steps.size })
    }

    @Test fun refusesWhatMakesNoSense() {
        ok("add_task", "title" to "One")
        val before = saved()
        val id = "id" to ok("get_day").id("One")
        no("add_task", "title" to "  ")
        no("add_task", "title" to "x", "day" to "someday")
        no("add_task", "title" to "x", "day" to "2020-01-01")
        no("add_task", "title" to "x", "remind_at" to "25:00")
        no("add_task", "title" to "x", "weight" to "huge")
        no("add_task", "title" to "x", "repeat_on" to JSONArray(listOf("someday")))
        no("update_task", id, "title" to "")
        no("update_task", id, "weight" to "light", "remind_at" to "nope")
        no("set_done", id)
        no("set_done", "id" to "1", "done" to true)
        no("delete_task", "id" to "all")
        no("format_disk")
        assertEquals("nothing changed", before.tasks, saved().tasks)
        repeat(4) { ok("add_task", "title" to "Fill $it") }
        assertTrue(no("add_task", "title" to "Too many").contains("5"))
    }

    @Test fun asksTheAppWhileItIsOpen() {
        val held = tryLock(folder)!! // as the app does
        TaskStore.visit(folder) { TaskStore.add("In memory", Weight.LIGHT) }
        val before = saved().tasks
        var on = true
        val app = thread { while (on) { link.answerAll(); Thread.sleep(20) } }
        assertEquals(listOf("In memory", "From Claude"), ok("add_task", "title" to "From Claude").titles())
        on = false; app.join()
        assertEquals(listOf("In memory", "From Claude"), TaskStore.state.value.tasksOn(LocalDate.now()).map(Task::title))
        assertEquals("the app saves in its own time; nobody else touched the file", before, saved().tasks)
        assertEquals("nothing is left lying around", 0, File(folder, "assistant-requests").list()!!.size)
        // An old request, from someone who has given up.
        File(folder, "assistant-requests/old.json").apply { writeText("""{"name":"add_task","arguments":{"title":"Late"}}"""); setLastModified(System.currentTimeMillis() - 60_000) }
        link.answerAll()
        assertEquals(2, TaskStore.state.value.tasks.size)
        held.acquiredBy().close()
    }

    @Test fun connectsClaudeWithoutHarm() {
        val claude = ClaudeApp(Files.createTempDirectory("claude").toFile())
        val dir = ClaudeApp::class.java.getDeclaredField("folder").apply { isAccessible = true }.get(claude) as File
        val config = File(dir, "claude_desktop_config.json")
        assertTrue(claude.set("/A/Uphill")); assertTrue(claude.connected("/A/Uphill"))
        config.writeText("""{"theme":"dark","mcpServers":{"other":{"command":"x","args":["1"]}}}""")
        val original = JSONObject(config.readText())
        assertFalse(claude.connected("/A/Uphill"))
        assertTrue(claude.set("/A/Uphill"))
        assertTrue(claude.connected("/A/Uphill"))
        assertTrue(claude.set(null))
        assertTrue("back to what it was", original.similar(JSONObject(config.readText())))
        config.writeText("{ // a comment\n")
        assertFalse("not understood", claude.set("/A/Uphill"))
        assertEquals("so untouched", "{ // a comment\n", config.readText())
    }
}

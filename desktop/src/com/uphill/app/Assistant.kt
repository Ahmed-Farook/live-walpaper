package com.uphill.app

import com.uphill.app.data.AppState
import com.uphill.app.data.MAX_STEPS
import com.uphill.app.data.Repeat
import com.uphill.app.data.Step
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.bestStreak
import com.uphill.app.data.focusByDay
import com.uphill.app.data.parseTime
import com.uphill.app.data.repeatOf
import com.uphill.app.data.timeText
import com.uphill.app.platform.Notifier
import com.uphill.app.scene.SceneModel
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

/**
 * What an AI assistant on this computer can do with the tasks. It starts Uphill as `Uphill --mcp` and
 * talks to it over standard input and output, in the Model Context Protocol; nothing listens on the network.
 */
object AssistantTools {
    class Refused(message: String) : Exception(message)

    private val DAYS = DayOfWeek.entries.associateBy { it.name.take(3).lowercase() }

    private fun text(description: String) = JSONObject().put("type", "string").put("description", description)
    private val id = text("The task's id, from get_day.")
    private val day = text("today, tomorrow, or a date like 2026-01-31. Today if left out.")
    private val weight = text("How much work it is.").put("enum", JSONArray(Weight.entries.map { it.name.lowercase() }))
    private val time = text("When to remind of it on its day, like 18:30, or off for never.")
    private val repeat = JSONObject().put("type", "array").put("items", JSONObject().put("type", "string").put("enum", JSONArray(DAYS.keys.toList())))
        .put("description", "The weekdays it comes back on. An empty list stops it repeating.")
    private val title = text("A short name.")
    private val note = text("Anything worth keeping with it. Empty for none.")
    private val steps = JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("maxItems", MAX_STEPS)
        .put("description", "Small parts of the task, in order, each a few words. Replaces the ones there; those with the same text stay ticked.")

    private fun tool(name: String, description: String, required: List<String>, readOnly: Boolean, destructive: Boolean, vararg properties: Pair<String, JSONObject>) = JSONObject()
        .put("name", name).put("description", description)
        .put("inputSchema", JSONObject().put("type", "object").put("properties", JSONObject(properties.toMap())).put("required", JSONArray(required)).put("additionalProperties", false))
        .put("annotations", JSONObject().put("readOnlyHint", readOnly).put("destructiveHint", destructive).put("openWorldHint", false))

    val list: JSONArray = JSONArray(listOf(
        tool("get_day", "The to-do list of one day in Uphill, with progress and how many tasks still fit.", emptyList(), true, false, "day" to day),
        tool("get_history", "Finished days, streaks and focus time in Uphill.", emptyList(), true, false,
            "days" to JSONObject().put("type", "integer").put("description", "How many days to look back, 30 if left out.")),
        tool("add_task", "Adds a task to a day. Fails if that day is full: the user limits how many tasks a day holds.", listOf("title"), false, false,
            "title" to title, "weight" to weight, "day" to day, "remind_at" to time, "repeat_on" to repeat, "note" to note, "steps" to steps),
        tool("update_task", "Changes only what is given: a task's name, weight, day, reminder, repeating, note or steps.", listOf("id"), false, false,
            "id" to id, "title" to title, "weight" to weight, "day" to day, "remind_at" to time, "repeat_on" to repeat, "note" to note, "steps" to steps),
        tool("set_done", "Marks one of today's tasks, or one of its steps, as done or as not done.", listOf("id", "done"), false, false,
            "id" to id, "done" to JSONObject().put("type", "boolean"), "step" to JSONObject().put("type", "integer").put("description", "Which step, counting from 1. The whole task if left out.")),
        tool("delete_task", "Deletes a task for good. For one that repeats, this skips only that day.", listOf("id"), false, true, "id" to id),
    ))

    /** Runs a tool on the open [TaskStore]. Throws [Refused], with a message for the assistant, when it can't. */
    fun run(name: String, args: JSONObject): JSONObject = when (name) {
        "get_day" -> day(readDay(args) ?: TaskStore.today())
        "get_history" -> history(args.optInt("days", 30).coerceIn(1, 366))
        "add_task" -> add(args)
        "update_task" -> update(args)
        "set_done" -> {
            val task = find(args)
            val done = args.opt("done") as? Boolean ?: throw Refused("done must be true or false.")
            if (task.date != "${TaskStore.today()}") throw Refused("Only today's tasks can be ticked, and this one is for ${task.date}.")
            if (args.has("step")) {
                val step = args.optInt("step") - 1
                if (step !in task.steps.indices) throw Refused("That task has ${task.steps.size} steps.")
                if (task.steps[step].done != done) TaskStore.tickStep(task.id, step)
            } else if (task.done != done) TaskStore.toggle(task.id)
            day(TaskStore.today())
        }
        "delete_task" -> {
            val task = find(args)
            TaskStore.delete(task.id)
            JSONObject().put("deleted", task.title)
        }
        else -> throw Refused("Uphill has no tool called $name.")
    }

    private fun add(args: JSONObject): JSONObject {
        val title = args.optString("title").trim()
        if (title.isEmpty()) throw Refused("The task needs a title.")
        val day = readDay(args) ?: TaskStore.today()
        checkAhead(day)
        // All read before anything is changed, so a mistake leaves nothing half done.
        val weight = readWeight(args) ?: Weight.MEDIUM
        val time = readTime(args)
        val repeat = readRepeat(args)
        val steps = readSteps(args)
        val before = TaskStore.state.value.tasks.mapTo(HashSet()) { it.id }
        if (!TaskStore.add(title, weight, day)) throw Refused("That day already has ${TaskStore.state.value.settings.dailyCap} tasks, the most the user wants in one day.")
        val task = TaskStore.state.value.tasks.first { it.id !in before && it.title == title && it.date == "$day" }
        if (time != null && time >= 0) TaskStore.setTime(task.id, time)
        setDetails(task.id, args, steps)
        if (repeat != null && repeat != 0) TaskStore.setRepeat(task.id, repeat)
        return day(day)
    }

    private fun update(args: JSONObject): JSONObject {
        val task = find(args)
        val title = args.opt("title")?.toString()?.trim()
        if (title?.isEmpty() == true) throw Refused("The title can't be empty.")
        val weight = readWeight(args)
        val time = readTime(args)
        val repeat = readRepeat(args)
        val steps = readSteps(args)
        val day = readDay(args)?.takeIf { "$it" != task.date }
        val state = TaskStore.state.value
        if (day != null) {
            checkAhead(day)
            if (task.done) throw Refused("It is done already, so it stays on its day.")
            if ((state.repeatOf(task)?.days ?: 0) != 0) throw Refused("It repeats, so it can't move to another day. Change the days it repeats on instead.")
            if (state.tasksOn(day).size >= state.settings.dailyCap) throw Refused("That day is full.")
        }
        title?.let { TaskStore.setTitle(task.id, it) }
        weight?.let { TaskStore.setWeight(task.id, it) }
        time?.let { TaskStore.setTime(task.id, it) }
        setDetails(task.id, args, steps)
        day?.let { TaskStore.move(task.id, it) }
        when {
            repeat == null -> {}
            repeat != 0 -> TaskStore.setRepeat(task.id, repeat)
            else -> TaskStore.stopRepeat(task.id)
        }
        return day(day ?: LocalDate.parse(task.date))
    }

    private fun readSteps(args: JSONObject): List<String>? = args.opt("steps")?.let { given ->
        val list = (given as? JSONArray ?: throw Refused("steps is a list of short texts.")).map { "$it" }
        if (list.size > MAX_STEPS) throw Refused("A task has at most $MAX_STEPS steps.")
        list
    }

    private fun setDetails(id: Long, args: JSONObject, steps: List<String>?) {
        if (args.has("note")) TaskStore.setNote(id, args.optString("note"))
        if (steps != null) TaskStore.setSteps(id) { old -> steps.map { text -> Step(text, old.any { it.done && it.text == text.trim() }) } }
    }

    private fun day(day: LocalDate): JSONObject {
        val state = TaskStore.state.value
        val tasks = state.listOn(day)
        val json = JSONObject().put("date", "$day").put("weekday", day.dayOfWeek.name.lowercase())
            .put("tasks", JSONArray(tasks.map { describe(state, it) })).put("room_for", (state.settings.dailyCap - tasks.size).coerceAtLeast(0))
        if (day == TaskStore.today()) json.put("progress_percent", (SceneModel.target(state).progress * 100).roundToInt()).put("day_streak", state.streak(day))
        return json
    }

    private fun describe(state: AppState, task: Task) = JSONObject().put("id", "${task.id}").put("title", task.title).put("weight", task.weight.name.lowercase()).put("done", task.done).apply {
        if (task.time >= 0) put("remind_at", timeText(task.time))
        if (task.note.isNotEmpty()) put("note", task.note)
        if (task.steps.isNotEmpty()) put("steps", JSONArray(task.steps.map { JSONObject().put("text", it.text).put("done", it.done) }))
        val days = state.repeatOf(task)?.days ?: 0
        if (days != 0) put("repeat_on", JSONArray(DAYS.filterValues { days and (1 shl it.ordinal) != 0 }.keys.toList()))
    }

    private fun history(days: Int): JSONObject {
        val state = TaskStore.state.value
        val today = TaskStore.today()
        val first = today.minusDays(days - 1L)
        val focus = state.focusByDay().filterKeys { it >= first }.toSortedMap()
        return JSONObject().put("from", "$first").put("to", "$today")
            .put("finished_days", JSONArray(state.summits.filter { it >= "$first" }.sorted()))
            .put("day_streak", state.streak(today)).put("best_streak", state.bestStreak()).put("finished_days_ever", state.summits.size)
            .put("focus_minutes", JSONObject().apply { focus.forEach { (day, minutes) -> put("$day", minutes) } })
    }

    private fun find(args: JSONObject): Task {
        val id = args.optString("id")
        return TaskStore.state.value.tasks.firstOrNull { "${it.id}" == id } ?: throw Refused("There is no task with the id \"$id\". get_day lists them.")
    }

    private fun checkAhead(day: LocalDate) {
        val today = TaskStore.today()
        if (day < today || day > today.plusYears(1)) throw Refused("The day must be today or within a year from now.")
    }

    private fun readDay(args: JSONObject): LocalDate? = when (val day = args.optString("day").trim().lowercase()) {
        "" -> null
        "today" -> TaskStore.today()
        "tomorrow" -> TaskStore.today().plusDays(1)
        else -> runCatching { LocalDate.parse(day) }.getOrElse { throw Refused("\"$day\" isn't a day. Use today, tomorrow or a date like 2026-01-31.") }
    }

    private fun readWeight(args: JSONObject): Weight? = args.opt("weight")?.toString()?.let { given ->
        Weight.entries.firstOrNull { it.name.equals(given, ignoreCase = true) } ?: throw Refused("The weight is light, medium or heavy.")
    }

    private fun readTime(args: JSONObject): Int? = args.opt("remind_at")?.toString()?.let { given ->
        if (given.equals("off", ignoreCase = true)) -1 else parseTime(given) ?: throw Refused("\"$given\" isn't a time. Use one like 18:30, or off.")
    }

    private fun readRepeat(args: JSONObject): Int? = args.opt("repeat_on")?.let { given ->
        val days = given as? JSONArray ?: throw Refused("repeat_on is a list of days, like [\"mon\", \"thu\"].")
        days.fold(0) { bits, d -> bits or (1 shl (DAYS["$d".lowercase().take(3)] ?: throw Refused("\"$d\" isn't a weekday.")).ordinal) }
    }
}

/**
 * How `Uphill --mcp`, a process of its own, reaches the tasks. While the app is open it holds them in
 * memory, so the request goes through a folder that the app watches; otherwise this opens them itself.
 */
class AssistantLink(private val dataFolder: File) {
    private val requests = File(dataFolder, "assistant-requests")

    fun call(name: String, args: JSONObject): JSONObject {
        requests.mkdirs()
        val key = UUID.randomUUID().toString()
        val request = File(requests, "$key.json")
        val reply = File(requests, "$key.reply")
        write(request, JSONObject().put("name", name).put("arguments", args))
        try {
            val until = System.currentTimeMillis() + PATIENCE
            while (System.currentTimeMillis() < until) {
                if (reply.exists()) return JSONObject(reply.readText())
                val lock = tryLock(dataFolder)
                if (lock != null) try {
                    // Not if the app took it just before it closed.
                    if (request.delete()) return TaskStore.visit(dataFolder) { answer(name, args) }.also { tellOthers() }
                } finally {
                    lock.acquiredBy().close()
                }
                Thread.sleep(50)
            }
            return failure("Uphill is open but didn't answer. Ask the user to update it, or to close and open it again.")
        } finally {
            request.delete()
            reply.delete()
        }
    }

    /** What the app does after any change, on behalf of the app. */
    private fun tellOthers() {
        runCatching { MacWidget(dataFolder).reload() }
        runCatching { Notifier.refresh() }
    }

    /** The app's side: answers for as long as it runs. */
    suspend fun watch() {
        while (true) {
            runCatching { answerAll() }
            delay(200)
        }
    }

    internal fun answerAll() {
        requests.listFiles()?.sortedBy { it.lastModified() }?.forEach { file ->
            val old = System.currentTimeMillis() - file.lastModified() > PATIENCE
            if (file.extension != "json") {
                if (System.currentTimeMillis() - file.lastModified() > 60_000) file.delete() // nobody came back for it
                return@forEach
            }
            val request = runCatching { JSONObject(file.readText()) }.getOrNull()
            // Whoever asked has given up on an old one: carrying it out now would only surprise.
            if (!file.delete() || old || request == null) return@forEach
            write(File(requests, file.nameWithoutExtension + ".reply"), answer(request.optString("name"), request.optJSONObject("arguments") ?: JSONObject()))
        }
    }

    private fun answer(name: String, args: JSONObject): JSONObject = try {
        JSONObject().put("text", AssistantTools.run(name, args).toString(1)).put("failed", false)
    } catch (e: AssistantTools.Refused) {
        failure(e.message!!)
    } catch (e: Exception) {
        failure("Uphill couldn't do that.")
    }

    private fun failure(text: String) = JSONObject().put("text", text).put("failed", true)

    /** In one step, so the other side never reads half a file. */
    private fun write(file: File, json: JSONObject) {
        val part = File(file.parentFile, file.name + ".part").apply { writeText(json.toString()) }
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object { const val PATIENCE = 8_000L }
}

/** The protocol itself: one JSON message per line, each way. Ends when the assistant closes its side. */
class AssistantServer(private val version: String, private val call: (String, JSONObject) -> JSONObject) {
    fun serve(input: java.io.InputStream, output: PrintStream) {
        input.bufferedReader(Charsets.UTF_8).forEachLine { line ->
            if (line.isNotBlank()) handle(line)?.let {
                output.write((it.toString() + "\n").toByteArray(Charsets.UTF_8))
                output.flush()
            }
        }
    }

    /** The reply, or null for a message that wants none. */
    internal fun handle(line: String): JSONObject? {
        val message = runCatching { JSONObject(line) }.getOrNull() ?: return error(JSONObject.NULL, -32700, "Not JSON")
        val id = message.opt("id") ?: return null
        val params = message.optJSONObject("params") ?: JSONObject()
        return when (val method = message.optString("method")) {
            "" -> null // an answer, though nothing was asked
            "initialize" -> {
                val wanted = params.optString("protocolVersion")
                result(id, JSONObject().put("protocolVersion", if (wanted in VERSIONS) wanted else VERSIONS.last())
                    .put("capabilities", JSONObject().put("tools", JSONObject()))
                    .put("serverInfo", JSONObject().put("name", "uphill").put("title", "Uphill").put("version", version))
                    .put("instructions", "Uphill is the user's to-do list. A day holds a few tasks, each light, medium or heavy, and finishing them pushes a boulder up a hill. " +
                        "Keep titles short, and don't add, change or delete tasks the user didn't ask about."))
            }
            "ping" -> result(id, JSONObject())
            "tools/list" -> result(id, JSONObject().put("tools", AssistantTools.list))
            "tools/call" -> {
                val reply = call(params.optString("name"), params.optJSONObject("arguments") ?: JSONObject())
                result(id, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", reply.getString("text")))).put("isError", reply.getBoolean("failed")))
            }
            else -> error(id, -32601, "Unknown method $method")
        }
    }

    private fun result(id: Any, result: JSONObject) = JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)
    private fun error(id: Any, code: Int, text: String) = JSONObject().put("jsonrpc", "2.0").put("id", id).put("error", JSONObject().put("code", code).put("message", text))

    private companion object { val VERSIONS = listOf("2024-11-05", "2025-03-26", "2025-06-18") }
}

/** `Uphill --mcp`. */
fun serveAssistant(folder: File, version: String) {
    System.setProperty("java.awt.headless", "true") // no window, and no icon in the Dock
    // Only the protocol may be written to standard output; anything else a library prints goes elsewhere.
    val output = System.out
    System.setOut(System.err)
    folder.mkdirs()
    val link = AssistantLink(folder)
    AssistantServer(version, link::call).serve(System.`in`, output)
}

package com.uphill.app.data

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/**
 * What one device tells the others: its tasks, what it deleted, its summits, and the settings that
 * shape the scene. Every device keeps one of these in the user's Drive and reads the rest, so no two
 * devices ever write the same file.
 */
internal data class SyncDoc(
    val tasks: List<Task>,
    val gone: Map<Long, Long>,
    val summits: Set<String>,
    val light: LightMode,
    val dailyCap: Int,
    val settingsAt: Long,
    val repeats: List<Repeat> = emptyList(),
    val focused: Map<Long, Int> = emptyMap(),
    /** Null from a device older than 1.12, which has no say in it. */
    val scene: Scene? = null,
) {
    /** The same content always gives the same text, so unchanged files are easy to spot. */
    fun encode(): String {
        val tasks = tasks.sortedBy { it.id }.joinToString(",") { t ->
            """{"id":${t.id},"title":${JSONObject.quote(t.title)},"weight":${t.weight.units},"date":"${t.date}","done":${t.done},"changedAt":${t.changedAt},"tickedAt":${t.tickedAt}${timeField(t.time)}${if (t.rank > 0) ",\"rank\":${t.rank}" else ""}${noteFields(t.note, t.steps, t.notedAt)}}"""
        }
        val gone = gone.toSortedMap().entries.joinToString(",") { "\"${it.key}\":${it.value}" }
        val summits = JSONArray(summits.sorted())
        // 1.9 doesn't know this part and skips it, but still gets the tasks that come of it.
        val repeats = if (repeats.isEmpty()) "" else ",\"repeats\":[" + repeats.sortedBy { it.id }.joinToString(",") { it.encode() } + "]"
        val focused = if (focused.isEmpty()) "" else ",\"focused\":{" + focused.toSortedMap().entries.joinToString(",") { "\"${it.key}\":${it.value}" } + "}"
        val scene = if (scene == null) "" else ",\"scene\":\"$scene\""
        return """{"v":1,"tasks":[$tasks],"gone":{$gone},"summits":$summits,"light":"$light","dailyCap":$dailyCap,"settingsAt":$settingsAt$repeats$focused$scene}"""
    }

    companion object {
        fun of(s: AppState) = SyncDoc(s.tasks, s.gone, s.summits, s.settings.light, s.settings.dailyCap, s.settingsAt, s.repeats, s.focused,
            s.settings.scene.takeIf { it != Scene.MOUNTAIN || s.settingsAt > 0 })

        /** Null for anything damaged, or written by a later version in a way this one doesn't know. */
        fun decode(text: String): SyncDoc? = runCatching {
            val json = JSONObject(text)
            if (json.getInt("v") != 1) return null
            val gone = json.getJSONObject("gone")
            SyncDoc(
                tasks = json.getJSONArray("tasks").let { a -> (0 until a.length()).map { readTask(a.getJSONObject(it)) } }
                    .onEach { LocalDate.parse(it.date) },
                gone = gone.keys().asSequence().associate { it.toLong() to gone.getLong(it) },
                summits = json.getJSONArray("summits").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() },
                light = LightMode.valueOf(json.getString("light")),
                dailyCap = json.getInt("dailyCap").coerceIn(1, 99),
                settingsAt = json.getLong("settingsAt"),
                repeats = readRepeats(json),
                focused = readFocused(json),
                scene = Scene.entries.firstOrNull { it.name == json.optString("scene") },
            )
        }.getOrNull()
    }
}

internal fun readRepeats(json: JSONObject): List<Repeat> =
    json.optJSONArray("repeats")?.let { a -> (0 until a.length()).map { readRepeat(a.getJSONObject(it)) } } ?: emptyList()

internal fun readFocused(json: JSONObject): Map<Long, Int> =
    json.optJSONObject("focused")?.let { f -> f.keys().asSequence().associate { it.toLong() to f.getInt(it) } } ?: emptyMap()

internal fun readTask(t: JSONObject) = Task(
    id = t.getLong("id"),
    title = t.getString("title"),
    weight = Weight.fromUnits(t.optInt("weight", 2)),
    date = t.getString("date"),
    done = t.optBoolean("done"),
    changedAt = t.optLong("changedAt"),
    tickedAt = t.optLong("tickedAt"),
    time = t.optInt("time", -1),
    rank = t.optLong("rank"),
    note = t.optString("note"),
    steps = readSteps(t),
    notedAt = t.optLong("notedAt"),
)

/**
 * Brings in what another device knows. The later change wins, for a tick, for the note and steps, and for
 * the rest of a task separately, and a deleted task stays deleted. The order devices are heard in makes no difference,
 * and hearing the same thing twice changes nothing.
 */
internal fun AppState.merge(other: SyncDoc): AppState {
    val gone = (gone.keys + other.gone.keys).associateWith { maxOf(gone[it] ?: 0, other.gone[it] ?: 0) }
    val mine = tasks.associateBy { it.id }
    val theirs = other.tasks.associateBy { it.id }
    val merged = (mine.keys + theirs.keys).filter { it !in gone }.sorted().map { id ->
        val a = mine[id]
        val b = theirs[id]
        if (a == null || b == null) a ?: b!! else {
            val rest = maxOf(a, b, compareBy({ it.changedAt }, { it.date }, { it.weight }, { it.time }, { it.rank }, { it.title }))
            val tick = maxOf(a, b, compareBy({ it.tickedAt }, { it.done }))
            val more = maxOf(a, b, compareBy({ it.notedAt }, { it.note }, { stepsKey(it.steps) }))
            rest.copy(done = tick.done, tickedAt = tick.tickedAt, note = more.note, steps = more.steps, notedAt = more.notedAt)
        }
    }
    val unfinished = merged.filter { !it.done }.map { it.date }.toSet()
    val here = SyncDoc.of(this)
    val theirSettings = compareValuesBy(other, here, { it.settingsAt }, { it.light }, { it.dailyCap }, { it.scene }) > 0
    return copy(
        tasks = merged,
        gone = gone,
        summits = (summits + other.summits) - unfinished,
        settings = if (theirSettings) settings.copy(light = other.light, dailyCap = other.dailyCap, scene = other.scene ?: settings.scene) else settings,
        settingsAt = maxOf(settingsAt, other.settingsAt),
        repeats = (repeats + other.repeats).groupBy { it.id }.toSortedMap().values.map { same ->
            val more = same.maxWith(compareBy({ it.notedAt }, { it.note }, { stepsKey(it.steps) }))
            same.maxWith(compareBy({ it.changedAt }, { it.days }, { it.weight }, { it.from }, { it.time }, { it.title }))
                .copy(note = more.note, steps = more.steps, notedAt = more.notedAt)
        },
        focused = (focused.keys + other.focused.keys).associateWith { maxOf(focused[it] ?: 0, other.focused[it] ?: 0) },
        // A task finished or deleted elsewhere needs no more focus here.
        focus = focus?.takeIf { f -> merged.any { it.id == f.taskId && (!it.done || mine[f.taskId]?.done == true) } },
    )
}

/**
 * Makes this device's tasks ready to meet the others' for the first time. Until 1.9 every device counted
 * its tasks from 1, so those need numbers of their own; and a task the user had typed on two devices
 * becomes one.
 */
internal fun AppState.join(others: List<SyncDoc>, now: Long): AppState {
    val known = others.flatMap { it.tasks }.associateBy { it.id }
    val free = known.values.filter { t -> tasks.none { it.id == t.id && it.id >= FIRST_SHARED_ID } }.toMutableList()
    var next = maxOf(now * 1000, (tasks.maxOfOrNull { it.id } ?: 0) + 1000)
    val ids = HashMap<Long, Long>()
    // The same goes for what repeats: theirs stays, and with it the tasks it makes.
    val theirs = others.flatMap { it.repeats }.filter { it.days != 0 }
    val doubles = repeats.filter { r -> theirs.any { it.id != r.id && it.title.equals(r.title, ignoreCase = true) } }
    val joined = tasks.mapNotNull { t ->
        if (t.id in known && t.id >= FIRST_SHARED_ID) return@mapNotNull t
        if (!t.done && doubles.any { it.id != t.id && it.made(t) }) return@mapNotNull null
        val same = free.firstOrNull { it.date == t.date && it.title.equals(t.title, ignoreCase = true) }
        val new = when {
            same != null -> {
                free -= same
                same.copy(done = same.done || t.done, tickedAt = if (t.done && !same.done) maxOf(now, same.tickedAt + 1) else same.tickedAt)
            }
            t.id < FIRST_SHARED_ID -> t.copy(id = next + (0..999).random()).also { next += 1000 }
            else -> t
        }
        ids[t.id] = new.id
        new
    }
    return copy(tasks = joined, repeats = repeats - doubles.toSet(), focus = focus?.let { it.copy(taskId = ids[it.taskId] ?: it.taskId) })
}

/** Task numbers are the moment of creation in microseconds, more or less; far smaller ones are from before 1.9. */
internal const val FIRST_SHARED_ID = 1_000_000_000_000L

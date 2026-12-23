package com.uphill.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.uphill.app.data.AppState
import com.uphill.app.data.Repeat
import com.uphill.app.data.SyncDoc
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.join
import com.uphill.app.data.merge
import com.uphill.app.data.repeatOf
import com.uphill.app.data.withRepeats
import com.uphill.app.ui.App
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val ID = 1_790_000_000_000_000L
private val MONDAY = LocalDate.of(2026, 1, 5)

class RepeatTest {
    @get:Rule val rule = createComposeRule()

    private fun AppState.change(day: LocalDate, f: (AppState) -> AppState) = TaskStore.stamp(this, f(this)).withRepeats(day)
    private fun AppState.doc() = SyncDoc.decode(SyncDoc.of(this).encode())!!
    private fun gym(days: Int, from: LocalDate = MONDAY.plusDays(1)) = Repeat(ID, "Gym", Weight.HEAVY, days, from.toString(), 1)
    private fun start(days: Int) = AppState(listOf(Task(ID, "Gym", Weight.HEAVY, "$MONDAY")), repeats = listOf(gym(days))).withRepeats(MONDAY)
    private fun AppState.days() = tasks.map { it.date.takeLast(2).toInt() }

    @Test fun comesBackOnItsDays() {
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 11), start(Repeat.EVERY_DAY).days())
        val some = start(1 or 4) // Monday and Wednesday
        assertEquals(listOf(5, 7), some.days())
        assertEquals(listOf(5, 7, 12), some.withRepeats(MONDAY.plusDays(1)).withRepeats(MONDAY.plusDays(7)).days().filter { it <= 12 })
        assertEquals("again changes nothing", some, some.withRepeats(MONDAY))
        assertTrue(some.tasks.all { some.repeatOf(it) != null })

        // Skipping one leaves the rest, and it doesn't return.
        val skipped = some.change(MONDAY) { s -> s.copy(tasks = s.tasks.filterNot { it.date == "2026-01-07" }) }
        assertEquals(listOf(5, 12), skipped.withRepeats(MONDAY.plusDays(1)).days())
        // Stopping takes away what was still to come, but not what is done or past.
        val stopped = some.copy(repeats = listOf(gym(0))).withRepeats(MONDAY)
        assertEquals(listOf(5), stopped.days())
        assertEquals("and can start again", some.tasks, stopped.copy(repeats = some.repeats).withRepeats(MONDAY).tasks)
        assertEquals("missed ones aren't offered again", emptyList<Task>(), some.leftovers(MONDAY.plusDays(4)))
        assertEquals("a heavier one stays heavy", Weight.LIGHT, some.copy(repeats = listOf(gym(5).copy(weight = Weight.LIGHT))).withRepeats(MONDAY).tasks.last().weight)
    }

    /** West of Greenwich, an evening task has an id that belongs to the next day. */
    @Test fun neverSharesAnIdWithItsFirstTask() = repeat(48) { half ->
        val id = MONDAY.toEpochDay() * 86_400_000_000 + half * 3_600_000_000 - 43_200_000_000 + 7
        val s = AppState(listOf(Task(id, "Gym", Weight.HEAVY, "$MONDAY")), repeats = listOf(gym(127).copy(id = id))).withRepeats(MONDAY)
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 11), s.days())
        assertEquals(7, s.tasks.map { it.id }.toSet().size)
    }

    /** Three devices, on which days pass at different times, hear from each other late or twice, yet end up the same. */
    @Test fun devicesAlwaysAgree() = repeat(300) { seed ->
        val random = Random(seed)
        val devices = Array(3) { AppState() }
        val days = Array(3) { MONDAY }
        val old = mutableListOf<SyncDoc>()
        var id = ID
        repeat(60) {
            val i = random.nextInt(3)
            val day = days[i]
            val some = devices[i].tasks.randomOrNull(random)
            devices[i] = when (random.nextInt(9)) {
                0 -> devices[i].change(day) { it.copy(tasks = it.tasks + Task(++id * 1, "$id", Weight.MEDIUM, "$day")) }
                1 -> if (some == null) devices[i] else devices[i].change(day) { s -> s.copy(tasks = s.tasks.map { if (it.id == some.id && it.date <= "$day") it.copy(done = !it.done) else it }) }
                2 -> if (some == null) devices[i] else devices[i].change(day) { s -> s.copy(tasks = s.tasks - some) }
                3, 4 -> if (some == null) devices[i] else devices[i].change(day) { s ->
                    val r = s.repeatOf(some)
                    val week = random.nextInt(128)
                    val from = LocalDate.parse(some.date).plusDays(1).toString()
                    if (r == null) s.copy(repeats = s.repeats + Repeat(some.id, some.title, some.weight, week, from))
                    else s.copy(repeats = s.repeats.map { if (it.id == r.id) it.copy(days = week, from = from, weight = Weight.entries.random(random)) else it })
                }
                5 -> { days[i] = day.plusDays(1); devices[i].withRepeats(days[i]) }
                6, 7 -> devices[i].merge(devices[random.nextInt(3)].doc()).withRepeats(day).also { old += it.doc() }
                else -> old.randomOrNull(random)?.let { devices[i].merge(it).withRepeats(day) } ?: devices[i]
            }
        }
        val today = days.max()
        repeat(2) { val last = devices.map { it.doc() }; for (i in 0..2) devices[i] = last.shuffled(random).fold(devices[i]) { s, d -> s.merge(d).withRepeats(today) } }
        assertEquals("seed $seed", 1, devices.map { SyncDoc.of(it).encode() }.toSet().size)
        assertEquals(devices[0].tasks.size, devices[0].tasks.map { it.id }.toSet().size)
    }

    @Test fun lateDevicesDontUndoTicks() {
        val phone = start(127).change(MONDAY) { s -> s.copy(tasks = s.tasks.map { if (it.date == "2026-01-06") it.copy(done = true) else it }) }
        val mac = AppState(repeats = listOf(gym(127))).withRepeats(MONDAY.plusDays(1))
        assertTrue(mac.merge(phone.doc()).tasks.first { it.date == "2026-01-06" }.done)
        assertTrue(phone.merge(mac.doc()).tasks.first { it.date == "2026-01-06" }.done)
    }

    /** A device still on 1.9 passes the tasks on without knowing why they come back. */
    @Test fun worksBesideOlderVersions() {
        val new = start(127)
        val older = new.doc().copy(repeats = emptyList())
        assertEquals(new.doc(), new.merge(older).withRepeats(MONDAY).doc())
        assertTrue("\"repeats\"" !in SyncDoc.of(AppState(new.tasks)).encode())
    }

    @Test fun sameHabitOnTwoDevicesBecomesOne() {
        val phone = start(127)
        val other = ID + 5_000_000_123
        val mac = AppState(listOf(Task(other, "gym", Weight.HEAVY, "$MONDAY")), repeats = listOf(gym(127).copy(id = other, title = "gym"))).withRepeats(MONDAY)
        val both = mac.join(listOf(phone.doc()), 1_790_000_100_000).merge(phone.doc()).withRepeats(MONDAY)
        assertEquals(phone.tasks.map { it.id }.sorted(), both.tasks.map { it.id }.sorted())
        assertEquals(1, both.repeats.size)
    }

    @Test fun plansAndRepeatsOnScreen() {
        val folder = Files.createTempDirectory("uphill").toFile()
        TaskStore.init(folder) // or already by another test, which is as good
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        val today = TaskStore.today()
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            UphillTheme(state.settings.theme, desktop = true) { App(state, "test", allowTwoPane = true) }
        }
        fun add(title: String) { rule.onNode(hasSetTextAction()).performTextInput(title); rule.onNode(hasSetTextAction()).performImeAction(); rule.waitForIdle() }
        fun shot(name: String) = ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/$name.png"))
        fun tasks(day: LocalDate) = TaskStore.state.value.tasksOn(day).map { it.title }

        add("Gym")
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Every day").performClick()
        assertEquals(listOf("Gym"), tasks(today.plusDays(1)))
        assertEquals(listOf("Gym"), tasks(today.plusDays(6)))
        rule.waitForIdle(); shot("repeat")
        rule.onNodeWithContentDescription("More").performClick()

        rule.onNodeWithText("Tomorrow").performClick()
        add("Buy milk")
        assertEquals(listOf("Gym", "Buy milk"), tasks(today.plusDays(1)))
        assertEquals(listOf("Gym"), tasks(today))
        rule.onNodeWithText("Buy milk").performClick()
        assertTrue("tomorrow's can't be ticked", TaskStore.state.value.tasks.none { it.done })
        rule.waitForIdle(); shot("tomorrow")
        rule.onNodeWithText("Move to today").performClick()
        assertEquals(listOf("Gym", "Buy milk"), tasks(today))

        rule.onNodeWithText("Gym").performClick()
        rule.onNodeWithText("Skip tomorrow").performClick()
        assertEquals(emptyList<String>(), tasks(today.plusDays(1)))
        assertEquals(listOf("Gym"), tasks(today.plusDays(2)))

        TaskStore.save()
        val file = File(folder, "uphill.json")
        if (file.exists()) assertEquals(TaskStore.state.value.repeats, TaskStore.decode(file)!!.repeats)
        TaskStore.stopRepeat(TaskStore.state.value.tasksOn(today).first { it.title == "Gym" }.id)
        assertEquals(listOf("Gym", "Buy milk"), TaskStore.state.value.tasks.map { it.title })
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        assertNotEquals(0, TaskStore.state.value.gone.size)
    }
}

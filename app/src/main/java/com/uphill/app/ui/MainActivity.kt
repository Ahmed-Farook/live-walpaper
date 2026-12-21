package com.uphill.app.ui

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import com.uphill.app.data.AppState
import com.uphill.app.data.MAX_TASKS_PER_DAY
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import com.uphill.app.wallpaper.UphillWallpaperService
import kotlinx.coroutines.delay

private val Ink = Color(0xFF0E1330)
private val Card = Color(0xFF1A1F45)
private val CardLine = Color(0xFF2C3366)
private val Ember = Color(0xFFFFB067)
private val Muted = Color(0xFF9AA3C7)
private val Cream = Color(0xFFF1EEDC)

private const val FOCUS_MINUTES = 25

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Ember, onPrimary = Ink, background = Ink, surface = Card, onSurface = Cream,
                ),
            ) {
                val state by TaskStore.state.collectAsStateWithLifecycle()
                TodayScreen(state)
            }
        }
    }
}

@Composable
private fun TodayScreen(state: AppState) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Tick each second while a focus timer runs; it also completes the task when time is up.
    LaunchedEffect(state.focus) {
        while (state.focus != null) {
            TaskStore.settle()
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    var wallpaperActive by remember { mutableStateOf(isOurWallpaper(context)) }
    LifecycleResumeEffect(Unit) {
        wallpaperActive = isOurWallpaper(context)
        TaskStore.settle()
        onPauseOrDispose { }
    }

    val today = TaskStore.today()
    val tasks = state.tasksOn(today)
    val leftovers = state.leftovers(today)
    val target = SceneModel.target(state)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Ink).imePadding(),
        contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Box(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp)) {
                ScenePreview(
                    state,
                    Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(24.dp)),
                )
                Column(Modifier.padding(18.dp)) {
                    Text("Uphill", color = Cream, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(summaryLine(target.total, target.done, target.progress), color = Cream.copy(alpha = 0.85f), fontSize = 14.sp)
                    if (target.streak > 0) {
                        Text("${target.streak}-day streak · ${target.cairns} cairns on the ridge", color = Ember, fontSize = 13.sp)
                    }
                }
            }
        }

        if (!wallpaperActive) {
            item {
                Banner(
                    title = "Put the hill on your home screen",
                    body = "Set Uphill as your live wallpaper. The boulder moves every time you finish a task.",
                    action = "Set as wallpaper",
                    onAction = { setWallpaper(context) },
                )
            }
        }

        if (leftovers.isNotEmpty()) {
            item {
                Banner(
                    title = "${leftovers.size} unfinished from before",
                    body = "Carry them up today's hill, or let them go. The boulder always starts the day in the valley.",
                    action = "Carry over",
                    onAction = { TaskStore.carryOver() },
                    secondary = "Let go",
                    onSecondary = { TaskStore.dismissLeftovers() },
                )
            }
        }

        item {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
                Text("Today's rocks", color = Cream, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("${tasks.size} / $MAX_TASKS_PER_DAY", color = Muted, fontSize = 14.sp)
            }
        }

        if (tasks.isEmpty()) {
            item {
                Text(
                    "Morning. Pick 3 to 5 rocks for today: the things that would make it a good day.",
                    color = Muted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        items(tasks, key = { it.id }) { task ->
            TaskRow(task, focusEndsAt = state.focus?.takeIf { it.taskId == task.id }?.endsAt, now = now, anyFocus = state.focus != null)
        }

        item {
            if (tasks.size < MAX_TASKS_PER_DAY) AddTask()
            else Text(
                "That's a full hill. Finish these before adding more.",
                color = Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

private fun summaryLine(total: Int, done: Int, progress: Float): String = when {
    total == 0 -> "The boulder rests in the valley."
    done == total -> "Summit. Enjoy the view."
    else -> "$done of $total done · ${(progress * 100).roundToInt()}% up the hill"
}

@Composable
private fun ScenePreview(state: AppState, modifier: Modifier) {
    val renderer = remember { SceneRenderer() }
    val animator = remember { SceneAnimator() }
    // Draw the first frame straight away rather than waiting for the animation loop.
    var frame by remember { mutableStateOf<Frame?>(animator.step(SceneModel.target(state), 0f).first) }
    LaunchedEffect(state) {
        var last = 0L
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f)
            last = t
            val (f, animating) = animator.step(SceneModel.target(state), dt)
            frame = f
            if (!animating) {
                delay(30_000)
                last = 0L
            }
        }
    }
    Canvas(modifier) {
        val f = frame ?: return@Canvas
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, f) }
        // Darken the top so the title stays readable over a bright noon sky.
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), endY = size.height * 0.4f))
    }
}

@Composable
private fun TaskRow(task: Task, focusEndsAt: Long?, now: Long, anyFocus: Boolean) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Card)
            .border(1.dp, if (focusEndsAt != null) Ember else CardLine, RoundedCornerShape(16.dp))
            .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = task.done,
            onCheckedChange = { TaskStore.toggle(task.id) },
            colors = CheckboxDefaults.colors(checkedColor = Ember, checkmarkColor = Ink, uncheckedColor = Muted),
        )
        Column(Modifier.weight(1f)) {
            Text(
                task.title,
                color = if (task.done) Muted else Cream,
                fontSize = 16.sp,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${task.weight.label} rock",
                color = Muted,
                fontSize = 12.sp,
                modifier = Modifier.clickable(enabled = !task.done) {
                    val next = Weight.entries[(task.weight.ordinal + 1) % Weight.entries.size]
                    TaskStore.setWeight(task.id, next)
                },
            )
        }
        when {
            focusEndsAt != null -> {
                val left = ((focusEndsAt - now) / 1000).coerceAtLeast(0)
                TextButton(onClick = { TaskStore.stopFocus() }) {
                    Text("%d:%02d  Stop".format(left / 60, left % 60), color = Ember)
                }
            }
            !task.done && !anyFocus -> TextButton(onClick = { TaskStore.startFocus(task.id, FOCUS_MINUTES) }) {
                Text("Focus", color = Muted)
            }
        }
        Text(
            "✕",
            color = Muted,
            modifier = Modifier.clip(CircleShape).clickable { TaskStore.delete(task.id) }.padding(10.dp),
        )
    }
}

@Composable
private fun AddTask() {
    var title by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf(Weight.MEDIUM) }
    fun submit() {
        if (TaskStore.add(title, weight)) {
            title = ""
            weight = Weight.MEDIUM
        }
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(80) },
            placeholder = { Text("Add a rock…", color = Muted) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Cream, unfocusedTextColor = Cream,
                focusedBorderColor = Ember, unfocusedBorderColor = CardLine, cursorColor = Ember,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Weight.entries.forEach { w ->
                val selected = w == weight
                Text(
                    w.label,
                    color = if (selected) Ink else Muted,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) Ember else Card)
                        .clickable { weight = w }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { submit() },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Ember, contentColor = Ink),
            ) { Text("Add") }
        }
    }
}

@Composable
private fun Banner(
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Card)
            .border(1.dp, CardLine, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, color = Cream, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = Muted, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAction, colors = ButtonDefaults.buttonColors(containerColor = Ember, contentColor = Ink)) {
                Text(action)
            }
            if (secondary != null) {
                TextButton(onClick = onSecondary) { Text(secondary, color = Muted) }
            }
        }
    }
}

private fun isOurWallpaper(context: Context): Boolean =
    WallpaperManager.getInstance(context).wallpaperInfo?.packageName == context.packageName

private fun setWallpaper(context: Context) {
    val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
        ComponentName(context, UphillWallpaperService::class.java),
    )
    try {
        context.startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
    }
}

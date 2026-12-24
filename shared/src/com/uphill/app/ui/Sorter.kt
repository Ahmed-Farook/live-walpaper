package com.uphill.app.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.uphill.app.data.TaskStore
import kotlinx.coroutines.flow.collectLatest

/** Dragging tasks into another order: which one is held, where it is, and the order as it would be if let go now. */
class Sorter(private val list: LazyListState) {
    var dragged by mutableStateOf<Long?>(null)
        private set
    var order by mutableStateOf<List<Long>?>(null)
        private set
    /** The top edge of the dragged task, measured from the list's. */
    private var top by mutableFloatStateOf(0f)

    private fun item(id: Long) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }

    /** How far to draw [id] from the place the list gives it. */
    fun lift(id: Long): Float = item(id)?.let { top - it.offset } ?: 0f

    internal fun start(id: Long, ids: List<Long>) {
        top = item(id)?.offset?.toFloat() ?: return
        dragged = id
        order = ids
    }

    internal fun drag(by: Float) {
        top += by
        val id = dragged ?: return
        val ids = order ?: return
        val height = item(id)?.size ?: return
        // It takes another's place once it covers half of it.
        val from = ids.indexOf(id)
        val to = ids.indexOfLast { other -> other != id && ids.indexOf(other) > from && (item(other)?.let { top + height > it.offset + it.size / 2 } ?: false) }
            .takeIf { it >= 0 }
            ?: ids.indexOfFirst { other -> other != id && ids.indexOf(other) < from && (item(other)?.let { top < it.offset + it.size / 2 } ?: false) }
        if (to < 0) return
        // The list holds on to its first visible item, and would scroll along if that is the one to move.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        order = ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    internal fun end(keep: Boolean) {
        val ids = order
        dragged = null
        order = null
        if (keep && ids != null) TaskStore.arrange(ids)
    }

    /** How far the dragged task sticks out of the list: negative at the top, positive at the bottom. */
    private fun past(): Float {
        val height = dragged?.let(::item)?.size ?: return 0f
        val info = list.layoutInfo
        return minOf(top - info.viewportStartOffset, 0f) + maxOf(top + height - info.viewportEndOffset, 0f)
    }

    /** At an edge the list scrolls on by itself, until it ends. */
    internal suspend fun scrollAtEdges() = snapshotFlow { past() != 0f }.collectLatest { atEdge ->
        while (atEdge) {
            withFrameNanos { }
            if (list.scrollBy((past() * 0.15f).coerceIn(-20f, 20f)) == 0f) break
            drag(0f)
        }
    }
}

/** Lets one of [ids] be dragged: straight away with a mouse, after a long press with a finger, which otherwise scrolls. */
fun Modifier.sortable(sorter: Sorter, id: Long, ids: List<Long>, onStart: () -> Unit): Modifier = composed {
    val current by rememberUpdatedState(ids)
    val begin by rememberUpdatedState(onStart)
    val haptic = LocalHapticFeedback.current
    val desktop = M.desktop
    if (sorter.dragged == id) LaunchedEffect(Unit) { sorter.scrollAtEdges() }
    val at = ids.indexOf(id)
    pointerInput(sorter, id, desktop) {
        val start = { _: Offset ->
            begin()
            if (!desktop) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            sorter.start(id, current)
        }
        val move = { change: PointerInputChange, by: Offset ->
            change.consume()
            sorter.drag(by.y)
        }
        if (desktop) detectDragGestures(start, { sorter.end(true) }, { sorter.end(false) }, move)
        else detectDragGesturesAfterLongPress(start, { sorter.end(true) }, { sorter.end(false) }, move)
    }.semantics {
        // For screen readers, which can't drag.
        fun swap(label: String, to: Int) = CustomAccessibilityAction(label) {
            TaskStore.arrange(ids.toMutableList().apply { add(to, removeAt(at)) })
            true
        }
        customActions = buildList {
            if (at > 0) add(swap("Move up", at - 1))
            if (at in 0 until ids.lastIndex) add(swap("Move down", at + 1))
        }
    }
}

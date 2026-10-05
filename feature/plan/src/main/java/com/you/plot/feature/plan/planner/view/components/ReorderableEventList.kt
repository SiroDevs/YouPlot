package com.you.plot.feature.plan.planner.view.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.you.plot.core.domain.entity.Event

/**
 * Tracks one long-press-and-drag gesture over a [LazyColumn] whose first [itemCount] items are
 * the events (index N of the list == index N of the day's events).
 *
 * Rows swap with their neighbour as soon as the dragged row's centre crosses the neighbour's
 * centre, so the list reorders live under the finger. The dragged row is drawn with a
 * translation that cancels out the layout jump of each swap.
 */
@Stable
class EventDragState internal constructor(
    private val listState: LazyListState,
    private val itemCount: () -> Int,
    private val canDrag: (Int) -> Boolean,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onDrop: () -> Unit,
) {
    var draggingIndex by mutableStateOf<Int?>(null)
        private set
    private var dragDelta by mutableFloatStateOf(0f)
    private var initialOffset by mutableIntStateOf(0)

    /** Returns true if a drag actually started (anchors can't be dragged). */
    fun onDragStart(index: Int): Boolean {
        if (index >= itemCount() || !canDrag(index)) return false
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
        draggingIndex = index
        initialOffset = info.offset
        dragDelta = 0f
        return true
    }

    fun onDrag(dy: Float) {
        val current = draggingIndex ?: return
        dragDelta += dy
        val items = listState.layoutInfo.visibleItemsInfo
        val info = items.firstOrNull { it.index == current } ?: return
        val centre = initialOffset + dragDelta + info.size / 2f

        val below = items.firstOrNull { it.index == current + 1 }
        val above = items.firstOrNull { it.index == current - 1 }
        when {
            below != null && current + 1 < itemCount() && canDrag(current + 1) &&
                centre > below.offset + below.size / 2f -> move(current, current + 1)

            above != null && canDrag(current - 1) &&
                centre < above.offset + above.size / 2f -> move(current, current - 1)
        }
    }

    fun onDragEnd() {
        if (draggingIndex != null) onDrop()
        reset()
    }

    fun onDragCancel() {
        if (draggingIndex != null) onDrop()
        reset()
    }

    /** Vertical translation to draw the dragged row at, so it stays under the finger. */
    fun translationFor(index: Int): Float {
        if (draggingIndex != index) return 0f
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return 0f
        return initialOffset + dragDelta - info.offset
    }

    private fun move(from: Int, to: Int) {
        onMove(from, to)
        draggingIndex = to
    }

    private fun reset() {
        draggingIndex = null
        dragDelta = 0f
    }
}

/**
 * Day schedule list: tap a row to edit it, long-press and drag to rearrange.
 *
 * [footer] adds non-draggable items (summary card, spacers) after the events.
 */
@Composable
fun ReorderableEventList(
    events: List<Event>,
    isCustom: (Event) -> Boolean,
    canMove: (index: Int) -> Boolean,
    onMove: (from: Int, to: Int) -> Unit,
    onDrop: () -> Unit,
    onEdit: (Event) -> Unit,
    onRemove: (Event) -> Unit,
    modifier: Modifier = Modifier,
    footer: LazyListScope.() -> Unit = {},
) {
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current

    val latestCount by rememberUpdatedState(events.size)
    val latestCanMove by rememberUpdatedState(canMove)
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnDrop by rememberUpdatedState(onDrop)

    val dragState = remember(listState) {
        EventDragState(
            listState = listState,
            itemCount = { latestCount },
            canDrag = { latestCanMove(it) },
            onMove = { from, to -> latestOnMove(from, to) },
            onDrop = { latestOnDrop() },
        )
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(events, key = { _, e -> e.id }) { index, event ->
            val isDragging = dragState.draggingIndex == index
            val currentIndex by rememberUpdatedState(index)
            val latestEvent by rememberUpdatedState(event)

            EventRow(
                event = event,
                isCustom = isCustom(event),
                isDragging = isDragging,
                onRemove = { onRemove(event) },
                modifier = Modifier
                    .then(if (isDragging) Modifier else Modifier.animateItem())
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer { translationY = dragState.translationFor(currentIndex) }
                    // Tap -> edit. Using a tap detector (not clickable) so that lifting a finger
                    // after a long-press never also counts as a tap.
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onEdit(latestEvent) },
                            onLongPress = { /* handled by the drag detector below */ },
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                if (dragState.onDragStart(currentIndex)) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onDrag = { change, amount ->
                                if (dragState.draggingIndex != null) change.consume()
                                dragState.onDrag(amount.y)
                            },
                            onDragEnd = { dragState.onDragEnd() },
                            onDragCancel = { dragState.onDragCancel() },
                        )
                    },
            )
        }
        footer()
    }
}

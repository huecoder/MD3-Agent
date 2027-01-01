package dev.huecoder.md3agent.feature.home

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

fun Modifier.dragToSelect(
    list: LazyListState,
    scope: CoroutineScope,
    isSelectable: (Any) -> Boolean,
    onRange: (anchor: String, current: String) -> Unit,
    onEnd: () -> Unit,
): Modifier = dragSelect(list, { list.layoutInfo.orientation }, scope, { list.keyAt(it) }, isSelectable, onRange, onEnd)

fun Modifier.dragToSelect(
    grid: LazyGridState,
    scope: CoroutineScope,
    isSelectable: (Any) -> Boolean,
    onRange: (anchor: String, current: String) -> Unit,
    onEnd: () -> Unit,
): Modifier = dragSelect(grid, { Orientation.Vertical }, scope, { grid.keyAt(it) }, isSelectable, onRange, onEnd)

private fun Modifier.dragSelect(
    scrollable: ScrollableState,
    orientation: () -> Orientation,
    scope: CoroutineScope,
    keyAt: (Offset) -> Any?,
    isSelectable: (Any) -> Boolean,
    onRange: (anchor: String, current: String) -> Unit,
    onEnd: () -> Unit,
): Modifier = pointerInput(scrollable) {
    val edge = AUTO_SCROLL_EDGE.toPx()
    val maxSpeed = AUTO_SCROLL_SPEED.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val anchor = keyAt(down.position)?.takeIf(isSelectable) as? String ?: return@awaitEachGesture
        val letGo = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitReleaseOrSlide(down) }
        if (letGo != null) return@awaitEachGesture

        val horizontal = orientation() == Orientation.Horizontal
        var finger = down.position
        fun speed(): Float {
            val position = if (horizontal) finger.x else finger.y
            val length = if (horizontal) size.width else size.height
            return edgeSpeed(position, length.toFloat(), edge, maxSpeed)
        }
        var autoScroll: Job? = null
        fun extendTo(position: Offset) {
            val key = keyAt(position)?.takeIf(isSelectable) as? String ?: return
            onRange(anchor, key)
        }
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if (change.positionChange() == Offset.Zero) continue
                change.consume()
                finger = change.position
                extendTo(finger)
                if (speed() != 0f && autoScroll?.isActive != true) {
                    autoScroll = scope.launch {
                        while (isActive) {
                            val current = speed()
                            if (current == 0f) break
                            scrollable.scrollBy(current)
                            extendTo(finger)
                            withFrameNanos { }
                        }
                    }
                }
            }
        } finally {
            autoScroll?.cancel()
            onEnd()
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitReleaseOrSlide(down: PointerInputChange) {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return
        if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return
    }
}

private fun edgeSpeed(position: Float, length: Float, edge: Float, maxSpeed: Float): Float = when {
    position < edge -> -maxSpeed * (1f - (position / edge).coerceIn(0f, 1f))
    position > length - edge -> maxSpeed * (1f - ((length - position) / edge).coerceIn(0f, 1f))
    else -> 0f
}

private fun LazyListState.keyAt(position: Offset): Any? {
    val along = if (layoutInfo.orientation == Orientation.Horizontal) position.x else position.y
    val content = (along + layoutInfo.viewportStartOffset).toInt()
    return layoutInfo.visibleItemsInfo.firstOrNull { content in it.offset until it.offset + it.size }?.key
}

private fun LazyGridState.keyAt(position: Offset): Any? {
    val x = position.x.toInt()
    val y = (position.y + layoutInfo.viewportStartOffset).toInt()
    return layoutInfo.visibleItemsInfo.firstOrNull { item ->
        x in item.offset.x until item.offset.x + item.size.width && y in item.offset.y until item.offset.y + item.size.height
    }?.key
}

private val AUTO_SCROLL_EDGE = 72.dp
private val AUTO_SCROLL_SPEED = 18.dp

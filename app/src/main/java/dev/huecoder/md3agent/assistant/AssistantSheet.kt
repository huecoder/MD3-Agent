package dev.huecoder.md3agent.assistant

import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

class AssistantSheetState internal constructor(internal val draggable: AnchoredDraggableState<SheetValue>) {
    val value: SheetValue get() = draggable.settledValue

    val target: SheetValue get() = draggable.targetValue

    val isPlaced: Boolean get() = !draggable.offset.isNaN()

    suspend fun settleAt(value: SheetValue, spec: AnimationSpec<Float>) = draggable.animateTo(value, spec)

    suspend fun hide() = draggable.animateTo(SheetValue.Hidden)
}

@Composable
fun rememberAssistantSheetState(key: Any?): AssistantSheetState =
    remember(key) { AssistantSheetState(AnchoredDraggableState(SheetValue.Hidden)) }

@Composable
fun AssistantSheet(
    state: AssistantSheetState,
    compactContentHeight: Dp?,
    onDismissRequest: () -> Unit,
    onDismissed: () -> Unit,
    content: @Composable ColumnScope.(chrome: () -> Float) -> Unit,
) {
    val draggable = state.draggable
    val density = LocalDensity.current
    val view = LocalView.current
    val statusBarTop = WindowInsets.statusBars.getTop(density)
    val fullScreenCorner = remember(view, density) {
        view.systemTopCornerRadius() ?: with(density) { CORNER.toPx() }
    }
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val keyboard = WindowInsets.ime
    val keyboardFillRamp = with(density) { KEYBOARD_FILL_RAMP.toPx() }
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(draggable, animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
    val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val flingThreshold = with(density) { FLING_THRESHOLD.toPx() }
    val nestedScroll = remember(draggable, settleSpec, flingThreshold) { SheetNestedScroll(draggable, settleSpec, flingThreshold) }
    val openingValue = if (compactContentHeight == null) SheetValue.Half else SheetValue.Compact

    LaunchedEffect(draggable) {
        snapshotFlow { draggable.settledValue }.first { it != SheetValue.Hidden }
        snapshotFlow { draggable.settledValue }.first { it == SheetValue.Hidden }
        onDismissed()
    }

    LaunchedEffect(draggable) {
        snapshotFlow { draggable.anchors.hasPositionFor(openingValue) }.first { it }
        draggable.animateTo(openingValue)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val windowHeight = constraints.maxHeight.toFloat()
        val sheetFillsWindowWidth = constraints.maxWidth <= with(density) { SHEET_MAX_WIDTH.roundToPx() }
        val compactHeight = compactContentHeight?.let { with(density) { it.toPx() } }
        val geometry = remember(windowHeight, compactHeight) {
            SheetGeometry(windowHeight, windowHeight * SheetGeometry.HALF_HEIGHT_FRACTION, compactHeight)
        }

        LaunchedEffect(draggable, geometry) {
            val resting = if (draggable.offset.isNaN()) SheetValue.Hidden else draggable.targetValue
            draggable.updateAnchors(geometry.anchors(), resting)
        }

        fun offset() = draggable.offset.takeUnless { it.isNaN() } ?: windowHeight
        val chrome = { geometry.chrome(offset()) }

        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = SCRIM_ALPHA * geometry.openness(offset()) * chrome()) }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismissRequest),
        )
        Box(
            Modifier.fillMaxSize().drawBehind {
                val keyboardHeight = keyboard.getBottom(this)
                if (keyboardHeight > 0) {
                    val sheetHeight = size.height - keyboardHeight - geometry.top(offset(), keyboard = keyboardHeight.toFloat())
                    drawRect(
                        surface,
                        topLeft = Offset(0f, size.height - keyboardHeight),
                        size = Size(size.width, keyboardHeight.toFloat()),
                        alpha = chrome() * (sheetHeight / keyboardFillRamp).coerceIn(0f, 1f),
                    )
                }
            },
        )
        Box(Modifier.fillMaxSize().imePadding()) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = SHEET_MAX_WIDTH)
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val available = constraints.maxHeight.toFloat()
                        val top = geometry.top(offset(), keyboard = windowHeight - available)
                        val height = (available - top).roundToInt().coerceIn(0, constraints.maxHeight)
                        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                        layout(placeable.width, height) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        val towardsFull = if (geometry.halfOffset <= 0f) 1f else (1f - offset() / geometry.halfOffset).coerceIn(0f, 1f)
                        val expandedCorner = if (sheetFillsWindowWidth) fullScreenCorner else CORNER.toPx()
                        val corner = lerp(CORNER.toPx(), expandedCorner, towardsFull)
                        shape = RoundedCornerShape(topStart = corner, topEnd = corner)
                        clip = chrome() > 0f
                    }
                    .drawBehind { drawRect(surface, alpha = chrome()) }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .nestedScroll(nestedScroll)
                    .anchoredDraggable(draggable, Orientation.Vertical, flingBehavior = flingBehavior)
                    .layout { measurable, constraints ->
                        val inset = (statusBarTop - offset()).roundToInt().coerceIn(0, statusBarTop)
                        val placeable = measurable.measure(constraints.copy(maxHeight = (constraints.maxHeight - inset).coerceAtLeast(0), minHeight = 0))
                        layout(placeable.width, constraints.maxHeight) { placeable.place(0, inset) }
                    }
                    .navigationBarsPadding(),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).collapsing(chrome)) { SheetHandle() }
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    content(chrome)
                }
            }
        }
    }
}

@Composable
internal fun SheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(vertical = HANDLE_PADDING)
            .size(HANDLE_WIDTH, HANDLE_HEIGHT)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HANDLE_ALPHA)),
    )
}

fun Modifier.collapsing(progress: () -> Float): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, (placeable.height * progress()).roundToInt()) { placeable.place(0, 0) }
    }
    .graphicsLayer {
        alpha = progress()
        clip = true
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

internal class RestingSlots {
    private val slots = IntArray(SheetValue.entries.size) { UNKNOWN }
    private var lastOffset = Float.NaN

    fun frozenHeight(state: AnchoredDraggableState<SheetValue>, slot: Int): Int {
        val offset = state.offset
        val anchors = state.anchors
        val previous = lastOffset
        lastOffset = offset
        if (offset.isNaN() || anchors.size == 0) return slot
        val nearest = anchors.closestAnchor(offset)
        if (nearest != null && abs(anchors.positionOf(nearest) - offset) < STILL_PX) {
            slots[nearest.ordinal] = slot
            return slot
        }
        if (!state.isAnimationRunning && abs(offset - previous) < STILL_PX) return slot
        val above = anchors.closestAnchor(offset, searchUpwards = true)
        val below = anchors.closestAnchor(offset, searchUpwards = false)
        return maxOf(slot, recorded(above), recorded(below))
    }

    private fun recorded(value: SheetValue?): Int = value?.let { slots[it.ordinal] } ?: UNKNOWN

    private companion object {
        const val UNKNOWN = -1
        const val STILL_PX = 0.5f
    }
}

@Composable
internal fun Modifier.frozenViewport(state: AssistantSheetState): Modifier {
    val resting = remember(state) { RestingSlots() }
    return this
        .clipToBounds()
        .layout { measurable, constraints ->
            if (!constraints.hasBoundedHeight) {
                val placeable = measurable.measure(constraints)
                return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            val slot = constraints.maxHeight
            val height = resting.frozenHeight(state.draggable, slot)
            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
            layout(constraints.maxWidth, slot) { placeable.place(0, slot - height) }
        }
}

private class SheetNestedScroll(
    private val state: AnchoredDraggableState<SheetValue>,
    private val settleSpec: AnimationSpec<Float>,
    private val flingThreshold: Float,
) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        return Offset(0f, state.dispatchRawDelta(available.y))
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        return Offset(0f, state.dispatchRawDelta(available.y))
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val isExpanding = available.y < 0f && state.offset > state.anchors.minPosition()
        if (!isExpanding) return Velocity.Zero
        settle(available.y)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        settle(available.y)
        return available
    }

    private suspend fun settle(velocity: Float) {
        val offset = state.offset.takeUnless { it.isNaN() } ?: return
        val target = when {
            velocity <= -flingThreshold -> state.anchors.closestAnchor(offset, searchUpwards = false)
            velocity >= flingThreshold -> state.anchors.closestAnchor(offset, searchUpwards = true)
            else -> state.anchors.closestAnchor(offset)
        } ?: return
        state.animateTo(target, settleSpec)
    }
}

private const val SCRIM_ALPHA = 0.32f
private const val HANDLE_ALPHA = 0.4f
private val CORNER = 28.dp
private val HANDLE_WIDTH = 32.dp
private val HANDLE_HEIGHT = 4.dp
private val HANDLE_PADDING = 10.dp
private val FLING_THRESHOLD = 125.dp
private val KEYBOARD_FILL_RAMP = 48.dp
private val SHEET_MAX_WIDTH = 500.dp

private fun View.systemTopCornerRadius(): Float? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val insets = rootWindowInsets ?: return null
    val radius = maxOf(
        insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0,
        insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0,
    )
    return radius.takeIf { it > 0 }?.toFloat()
}

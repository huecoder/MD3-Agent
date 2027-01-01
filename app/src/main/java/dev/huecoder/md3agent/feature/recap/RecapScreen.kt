package dev.huecoder.md3agent.feature.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_forward
import com.composables.icons.materialsymbols.rounded.Close
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.haptics.rememberHaptics
import kotlinx.coroutines.flow.first
import kotlin.math.abs

@Composable
fun RecapScreen(onClose: () -> Unit) {
    val viewModel = appViewModel { RecapViewModel(it.recap, it.recapWriter, it.settings) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = rememberRecapPalette()
    LaunchedEffect(state.isMissing) { if (state.isMissing) onClose() }
    Box(Modifier.fillMaxSize().background(palette.background)) {
        if (state.stats != null) {
            CompositionLocalProvider(LocalRecapPalette provides palette, LocalRecapAgent provides state.agent) {
                Stage { RecapPlayer(state, onClose) }
            }
        }
    }
}

@Composable
private fun Stage(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth.value / STAGE_WIDTH, maxHeight.value / STAGE_HEIGHT)
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, fontScale = 1f)) {
            Box(Modifier.requiredSize(STAGE_WIDTH.dp, STAGE_HEIGHT.dp)) { content() }
        }
    }
}

@Composable
private fun RecapPlayer(state: RecapState, onClose: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(RecapPage.COVER) }
    val current by rememberUpdatedState(state)
    val haptics = rememberHaptics()
    val clocks = remember { HashMap<RecapPage, RecapClock>() }
    fun go(step: Int) {
        val target = RecapPage.entries.drop(page.ordinal + 1).firstOrNull(current::shows).takeIf { step > 0 }
            ?: RecapPage.entries.take(page.ordinal).lastOrNull(current::shows).takeIf { step < 0 }
            ?: return
        clocks.remove(target)
        haptics.tick()
        page = target
    }
    val clock = clocks.getOrPut(page) { clockFor(page) }

    LaunchedEffect(page) {
        val lasts = page.lasts ?: return@LaunchedEffect
        snapshotFlow { clock.now >= lasts }.first { it }
        go(1)
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val held = clocks.getValue(page)
                held.isPaused = true
                var end = down
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    end = change
                    if (change.changedToUp() || !change.pressed) break
                }
                held.isPaused = false
                val moved = end.position.x - down.position.x
                when {
                    abs(moved) > SWIPE.toPx() -> go(if (moved < 0) 1 else -1)
                    end.uptimeMillis - down.uptimeMillis > HOLD_MS -> Unit
                    down.position.x < size.width * BACK_ZONE -> go(-1)
                    !held.skip() -> go(1)
                }
            }
        },
    ) {
        AnimatedVisibility(
            visible = page.showsBackdrop,
            enter = slideInHorizontally(PAGE_SPRING) { it },
            exit = slideOutHorizontally(PAGE_SPRING) { -it },
        ) { RecapBackdrop() }
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val way = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                slideInHorizontally(PAGE_SPRING) { it * way } togetherWith slideOutHorizontally(PAGE_SPRING) { -it * way } using null
            },
            label = "recapPage",
        ) { shown ->
            val own = remember(shown) { clocks.getOrPut(shown) { clockFor(shown) } }
            LaunchedEffect(own) { own.run() }
            CompositionLocalProvider(LocalRecapClock provides own) {
                Box(Modifier.fillMaxSize()) { RecapPageContent(shown, state, onNext = { go(1) }) }
            }
        }
        RecapHeader(page, state.pages, clock, onClose = onClose, onNext = { go(1) })
    }
}

private fun clockFor(page: RecapPage) = RecapClock(
    when (page) {
        RecapPage.AGENTS -> listOf(300)
        RecapPage.SURPRISE -> listOf(200, 1_700, 3_100, 4_500)
        RecapPage.LETTER -> listOf(60, LETTER_SIGNED)
        RecapPage.THANKS -> listOf(150)
        else -> null
    },
)

@Composable
private fun RecapHeader(page: RecapPage, pages: List<RecapPage>, clock: RecapClock, onClose: () -> Unit, onNext: () -> Unit) {
    val palette = LocalRecapPalette.current
    Row(Modifier.place(MARGIN, 14, CONTENT, 3), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val index = pages.indexOf(page)
        pages.forEachIndexed { at, _ ->
            Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(palette.main.text.copy(alpha = 0.22f))) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val share = when {
                            at < index || at == index && index == pages.lastIndex -> 1f
                            at > index -> 0f
                            else -> page.lasts?.let { (clock.now / it).coerceIn(0f, 1f) } ?: 0f
                        }
                        translationX = (share - 1f) * size.width
                    }.background(palette.main.text),
                )
            }
        }
    }
    Box(
        Modifier.place(MARGIN, 28, 44, 44).clip(CircleShape).background(palette.chip).clickable(role = Role.Button, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Icon(MaterialSymbols.Rounded.Close, contentDescription = stringResource(R.string.recap_close), tint = palette.main.text, modifier = Modifier.size(22.dp))
    }
    if (page.lasts != null) {
        Row(
            Modifier.place(STAGE_WIDTH - MARGIN - NEXT_WIDTH, 28, NEXT_WIDTH, 44).clip(CircleShape).background(palette.chip)
                .clickable(role = Role.Button, onClick = onNext),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(stringResource(R.string.recap_next), palette.main.text, Modifier.weight(1f, fill = false), size = 17, smallest = 12)
            Icon(MaterialSymbols.Rounded.Arrow_forward, contentDescription = null, tint = palette.main.text, modifier = Modifier.size(22.dp))
        }
    }
}

private val PAGE_SPRING = spring(dampingRatio = 0.9f, stiffness = 300f, visibilityThreshold = IntOffset.VisibilityThreshold)
private val SWIPE = 36.dp
private const val HOLD_MS = 260L
private const val BACK_ZONE = 0.28f
private const val NEXT_WIDTH = 116

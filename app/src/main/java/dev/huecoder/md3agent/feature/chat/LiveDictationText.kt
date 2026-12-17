package dev.huecoder.md3agent.feature.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveDictationText(base: String, live: String, onLineCount: (Int) -> Unit, modifier: Modifier = Modifier) {
    val baseWords = remember(base) { base.split(WHITESPACE).filter { it.isNotEmpty() } }
    val liveWords = remember(live) { live.split(WHITESPACE).filter { it.isNotEmpty() } }
    val style = MaterialTheme.typography.bodyLarge
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val maxHeight = with(density) { (style.lineHeight * MAX_LINES).toDp() }
    val lineHeightPx = with(density) { style.lineHeight.toPx() }
    LaunchedEffect(scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }

    Box(modifier.heightIn(min = FIELD_MIN_HEIGHT), contentAlignment = Alignment.CenterStart) {
        if (baseWords.isEmpty() && liveWords.isEmpty()) {
            Text(stringResource(R.string.dictation_listening), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(WORD_GAP),
            modifier = Modifier
                .heightIn(max = maxHeight)
                .verticalScroll(scroll)
                .padding(vertical = FIELD_VERTICAL_PAD)
                .onSizeChanged { onLineCount(((it.height - with(density) { FIELD_VERTICAL_PAD.toPx() * 2 }) / lineHeightPx).roundToInt()) },
        ) {
            baseWords.forEachIndexed { index, word ->
                key("b$index") { Text(word, style = style, color = MaterialTheme.colorScheme.onSurface) }
            }
            liveWords.forEachIndexed { index, word -> key("l$index") { LiveWord(word, style) } }
        }
    }
}

@Composable
private fun LiveWord(word: String, style: androidx.compose.ui.text.TextStyle) {
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = appear,
        enter = fadeIn(tween(ENTER_MS, easing = FastOutSlowInEasing)) + slideInVertically(tween(ENTER_MS, easing = FastOutSlowInEasing)) { it / 2 },
    ) {
        AnimatedContent(
            targetState = word,
            transitionSpec = {
                (fadeIn(tween(SWAP_MS, delayMillis = SWAP_OUT_MS)) + slideInVertically(tween(SWAP_MS, delayMillis = SWAP_OUT_MS, easing = FastOutSlowInEasing)) { it / 3 }) togetherWith
                    (fadeOut(tween(SWAP_OUT_MS)) + slideOutVertically(tween(SWAP_OUT_MS)) { -it / 3 }) using SizeTransform(clip = false)
            },
            label = "live-word",
        ) { shown -> Text(shown, style = style, color = MaterialTheme.colorScheme.onSurface) }
    }
}

private val WHITESPACE = Regex("\\s+")
private val WORD_GAP = 5.dp
private val FIELD_VERTICAL_PAD = 12.dp
private const val MAX_LINES = 8
private const val ENTER_MS = 320
private const val SWAP_MS = 240
private const val SWAP_OUT_MS = 120

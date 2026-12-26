package dev.huecoder.md3agent.feature.chat

import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.text.asString
import dev.huecoder.md3agent.voice.DictationState
import dev.huecoder.md3agent.voice.DictationViewModel
import java.util.Locale
import kotlin.math.min

@Composable
fun DictationStrip(
    state: DictationState,
    levels: State<List<Float>>,
    elapsedMs: State<Long>,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.heightIn(min = FIELD_MIN_HEIGHT).padding(horizontal = 12.dp),
    ) {
        when (state) {
            is DictationState.Recording -> {
                RecordingDot()
                ElapsedLabel(elapsedMs)
                Waveform(levels, Modifier.weight(1f).height(WaveformHeight))
            }
            DictationState.Transcribing -> {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.dictation_transcribing), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is DictationState.Failed -> Text(
                state.message.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(onClick = onDismissError).padding(vertical = 8.dp),
            )
            DictationState.Idle -> Unit
        }
    }
}

@Composable
private fun ElapsedLabel(elapsedMs: State<Long>) {
    Text(elapsedLabel(elapsedMs.value), style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun RecordingDot() {
    val pulse by rememberInfiniteTransition(label = "rec").animateFloat(
        initialValue = 1f,
        targetValue = DOT_DIM_ALPHA,
        animationSpec = infiniteRepeatable(tween(DOT_PULSE_MS), RepeatMode.Reverse),
        label = "rec-alpha",
    )
    Box(Modifier.size(10.dp).alpha(pulse).background(MaterialTheme.colorScheme.error, CircleShape))
}

@Composable
private fun Waveform(levels: State<List<Float>>, modifier: Modifier = Modifier) {
    val currentLevels = levels.value
    // Bars carry an absolute index; `shift` only ever grows towards the newest index.
    // Resetting the offset to 0 on every sample (the previous approach) makes the whole
    // waveform jump right whenever a sample arrives mid-animation, i.e. it twitches.
    val bars = remember { mutableStateOf(WaveformBars(emptyList(), 0L)) }
    val shift = remember { Animatable(0f) }
    LaunchedEffect(currentLevels) {
        val newest = currentLevels.lastOrNull() ?: return@LaunchedEffect
        val previous = bars.value
        val merged = (previous.levels + newest).takeLast(MAX_WAVEFORM_BARS)
        val next = WaveformBars(
            levels = merged,
            firstIndex = previous.firstIndex + (previous.levels.size + 1 - merged.size),
        )
        bars.value = next
        // Never below the current value, so the animation can only move bars leftwards.
        val target = (next.firstIndex + next.levels.size - 1).toFloat()
        shift.animateTo(
            targetValue = target,
            animationSpec = tween(WAVEFORM_SHIFT_MS, easing = LinearEasing),
        )
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().clipToBounds()) {
        val barWidth = BAR_WIDTH.toPx()
        val pitch = barWidth + BAR_GAP.toPx()
        val current = bars.value
        val scroll = shift.value
        val fadeWidth = EDGE_FADE_WIDTH.toPx().coerceAtMost(size.width / 2).coerceAtLeast(1f)
        // Bars are anchored to the right edge instead of a slot count derived from the
        // canvas width, so a width change (e.g. the timer text growing) cannot shift them.
        for (index in current.levels.indices) {
            val distance = scroll - (current.firstIndex + index)
            // distance 0 puts the bar at the right edge; upcoming samples (distance < 0)
            // are still right of it and fade in as they enter the canvas.
            val x = size.width - barWidth - distance * pitch
            val centerX = x + barWidth / 2
            val edgeAlpha = min(
                (centerX / fadeWidth).coerceIn(0f, 1f),
                ((size.width - centerX) / fadeWidth).coerceIn(0f, 1f),
            )
            if (edgeAlpha <= 0f) continue
            val displayLevel = current.levels[index].coerceIn(0f, 1f)
            val barHeight = size.height * (MIN_BAR + (1 - MIN_BAR) * displayLevel)
            drawRoundRect(
                color = color.copy(alpha = color.alpha * edgeAlpha),
                topLeft = Offset(x, (size.height - barHeight) / 2),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

private data class WaveformBars(val levels: List<Float>, val firstIndex: Long)

private fun elapsedLabel(ms: Long): String {
    val seconds = ms / MS_PER_SECOND
    return String.format(Locale.ROOT, "%d:%02d", seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
}

private val WaveformHeight = 42.dp
private val BAR_WIDTH = 3.dp
private val BAR_GAP = 3.dp
private const val MIN_BAR = 0.06f
private const val WAVEFORM_SHIFT_MS = 80
private const val MAX_WAVEFORM_BARS = DictationViewModel.WAVEFORM_BARS
private val EDGE_FADE_WIDTH = 8.dp
private const val DOT_DIM_ALPHA = 0.25f
private const val DOT_PULSE_MS = 700
private const val MS_PER_SECOND = 1_000
private const val SECONDS_PER_MINUTE = 60

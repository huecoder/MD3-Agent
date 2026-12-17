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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.text.asString
import dev.huecoder.md3agent.voice.DictationState
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

@Composable
fun DictationStrip(state: DictationState, onDismissError: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.heightIn(min = FIELD_MIN_HEIGHT).padding(horizontal = 12.dp),
    ) {
        when (state) {
            is DictationState.Recording -> {
                RecordingDot()
                Text(elapsedLabel(state.elapsedMs), style = MaterialTheme.typography.labelLarge)
                Waveform(state.levels, Modifier.weight(1f).height(WaveformHeight))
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
private fun Waveform(levels: List<Float>, modifier: Modifier = Modifier) {
    val latestLevel by rememberUpdatedState(levels.lastOrNull() ?: 0f)
    val frame = remember { mutableStateOf(WaveformFrame(levels.takeLast(MAX_WAVEFORM_BARS), 0f)) }
    val animation = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            animation.animateTo(
                targetValue = 1f,
                animationSpec = tween(WAVEFORM_SHIFT_MS, easing = LinearEasing),
            ) {
                frame.value = frame.value.copy(translation = value)
            }
            frame.value = WaveformFrame(
                levels = (frame.value.levels + latestLevel).takeLast(MAX_WAVEFORM_BARS),
                translation = 0f,
            )
            animation.snapTo(0f)
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().clipToBounds()) {
        val currentFrame = frame.value
        val barWidth = BAR_WIDTH.toPx()
        val pitch = barWidth + BAR_GAP.toPx()
        val bufferWidth = EDGE_BUFFER_WIDTH.toPx()
        val virtualWidth = size.width + bufferWidth * 2
        val barCount = ceil(virtualWidth / pitch).toInt().coerceIn(1, MAX_WAVEFORM_BARS)
        val firstLevelIndex = (currentFrame.levels.size - barCount).coerceAtLeast(0)
        val offset = barCount - (currentFrame.levels.size - firstLevelIndex)
        val shift = pitch * currentFrame.translation
        val fadeWidth = EDGE_FADE_WIDTH.toPx().coerceAtMost(size.width / 2).coerceAtLeast(1f)
        translate(left = -bufferWidth - shift, top = 0f) {
            for (index in firstLevelIndex until currentFrame.levels.size) {
                val level = currentFrame.levels[index]
                val x = (offset + index - firstLevelIndex) * pitch
                val centerX = x + barWidth / 2 - bufferWidth - shift
                val edgeAlpha = min(
                    (centerX / fadeWidth).coerceIn(0f, 1f),
                    ((size.width - centerX) / fadeWidth).coerceIn(0f, 1f),
                )
                val displayLevel = sqrt((level.coerceIn(0f, 1f) * WAVEFORM_GAIN).coerceIn(0f, 1f))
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
}

private data class WaveformFrame(val levels: List<Float>, val translation: Float)

private fun elapsedLabel(ms: Long): String {
    val seconds = ms / MS_PER_SECOND
    return String.format(Locale.ROOT, "%d:%02d", seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
}

private val WaveformHeight = 42.dp
private val BAR_WIDTH = 3.dp
private val BAR_GAP = 3.dp
private const val MIN_BAR = 0.12f
private const val WAVEFORM_GAIN = 10f
private const val WAVEFORM_SHIFT_MS = 80
private const val MAX_WAVEFORM_BARS = 512
private val EDGE_BUFFER_WIDTH = 12.dp
private val EDGE_FADE_WIDTH = 8.dp
private const val DOT_DIM_ALPHA = 0.25f
private const val DOT_PULSE_MS = 700
private const val MS_PER_SECOND = 1_000
private const val SECONDS_PER_MINUTE = 60

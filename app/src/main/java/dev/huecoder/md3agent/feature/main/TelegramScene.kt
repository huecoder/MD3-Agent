package dev.huecoder.md3agent.feature.main

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import kotlin.math.exp

@Composable
fun TelegramScene(modifier: Modifier = Modifier) {
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    var time by remember { mutableFloatStateOf(if (animated) -START_DELAY else TelegramMotion.CALM_AT + 1f) }
    var drag by remember { mutableFloatStateOf(0f) }
    var target by remember { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val coin = remember(colors.primaryContainer, colors.primary, density) {
        TelegramCoin(with(density) { TelegramMotion.COIN_BIG.dp.toPx() }, back = colors.primaryContainer, agent = colors.primary)
    }

    if (animated) {
        LaunchedEffect(Unit) {
            var previous = withFrameNanos { it }
            while (true) {
                withFrameNanos { frame ->
                    val step = ((frame - previous) / NANOS).coerceAtMost(LONGEST_FRAME)
                    previous = frame
                    time += step
                    drag += (target - drag) * (1f - exp(-step * DRAG_SPEED))
                }
            }
        }
    }

    Box(
        modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(136.dp)
            .clearAndSetSemantics { }
            .pointerInput(animated) { if (animated) detectTapGestures { time = -REPLAY_DELAY } }
            .pointerInput(animated) {
                if (!animated) return@pointerInput
                detectHorizontalDragGestures(onDragEnd = { target = 0f }, onDragCancel = { target = 0f }) { change, amount ->
                    change.consume()
                    target = (target + amount / DRAG_REACH.toPx()).coerceIn(-MAX_DRAG, MAX_DRAG)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        ChannelHeader(time = { time })
        Canvas(Modifier.fillMaxSize()) {
            if (time <= 0f) return@Canvas
            val pose = TelegramMotion.coin(time)
            val from = size.width / 2f
            val x = from + (COIN_SLOT.toPx() - from) * pose.travel
            coin.draw(this, Offset(x, size.height / 2f), pose, TelegramMotion.face(time), pose.turn + drag, 1.dp.toPx())
        }
    }
}

@Composable
private fun ChannelHeader(time: () -> Float) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .graphicsLayer {
                val shown = TelegramMotion.headerIn(time())
                alpha = TelegramMotion.headerAlpha(time())
                translationY = ((1f - shown) * 26f + TelegramMotion.headerDip(time())).dp.toPx()
                scaleX = 0.82f + 0.18f * shown
                scaleY = scaleX
            }
            .clip(CircleShape)
            .background(colors.surfaceContainerHighest),
    ) {
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 68.dp, end = 56.dp)
                .graphicsLayer {
                    alpha = TelegramMotion.titleAlpha(time())
                    translationX = (TelegramMotion.titleIn(time()) - 1f) * 18.dp.toPx()
                },
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.graphicsLayer { alpha = TelegramMotion.subtitleAlpha(time()) },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CountPlaceholder(time)
                Text(stringResource(R.string.telegram_prompt_subscribers), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(48.dp)) {
            repeat(3) { index ->
                drawCircle(colors.onSurfaceVariant, 2.dp.toPx() * TelegramMotion.dotIn(time(), index), center + Offset(0f, (index - 1) * 6.dp.toPx()))
            }
        }
    }
}

@Composable
private fun CountPlaceholder(time: () -> Float) {
    val base = MaterialTheme.colorScheme.outlineVariant
    val glow = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(36.dp, 12.dp)
            .graphicsLayer {
                scaleX = TelegramMotion.subtitleIn(time())
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .clip(CircleShape)
            .drawBehind {
                val middle = size.width * (((time() * SHIMMER_SPEED) % 1f + 1f) % 1f * 3f - 1f)
                drawRect(Brush.horizontalGradient(listOf(base, glow, base), startX = middle - size.width * 0.6f, endX = middle + size.width * 0.6f))
            },
    )
}

private val COIN_SLOT = 32.dp
private val DRAG_REACH = 90.dp
private const val MAX_DRAG = 1.1f
private const val DRAG_SPEED = 14f
private const val SHIMMER_SPEED = 0.75f
private const val START_DELAY = 0.35f
private const val REPLAY_DELAY = 0.12f
private const val LONGEST_FRAME = 0.034f
private const val NANOS = 1_000_000_000f

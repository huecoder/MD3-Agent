package dev.huecoder.md3agent.feature.recap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Stable
class RecapClock(private val stages: List<Int>? = null) {
    var now by mutableFloatStateOf(0f)
        private set
    var isPaused by mutableStateOf(false)
    private val beats = sortedSetOf<Int>()

    fun beat(at: Int) {
        beats += at
    }

    fun skip(): Boolean {
        val next = (stages ?: groups()).firstOrNull { it > now + NEAR_MS } ?: return false
        now = next.toFloat()
        return true
    }

    suspend fun run() {
        var previous = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            if (!isPaused) now += ((frame - previous) / NANOS_PER_MS).coerceAtMost(LONGEST_FRAME_MS)
            previous = frame
        }
    }

    private fun groups(): List<Int> {
        val all = beats.toList()
        return all.filterIndexed { index, beat -> index == 0 || beat - all[index - 1] > GROUP_GAP_MS }
    }

    private companion object {
        const val NEAR_MS = 60f
        const val GROUP_GAP_MS = 380
        const val NANOS_PER_MS = 1_000_000f
        const val LONGEST_FRAME_MS = 34f
    }
}

val LocalRecapClock = compositionLocalOf { RecapClock() }

object RecapSpring {
    private const val DAMPING = 0.8f
    private const val STIFFNESS = 200f
    private const val MILLIS = 1000f
    private const val SETTLED_SECONDS = 2f

    fun settle(elapsedMs: Float, stiffness: Float = STIFFNESS, damping: Float = DAMPING): Float {
        val seconds = elapsedMs / MILLIS
        if (seconds <= 0f) return 0f
        if (seconds > SETTLED_SECONDS) return 1f
        val frequency = sqrt(stiffness)
        val damped = frequency * sqrt(1f - damping * damping)
        return 1f - exp(-damping * frequency * seconds) * (cos(damped * seconds) + damping * frequency / damped * sin(damped * seconds))
    }

    fun hop(elapsedMs: Float, height: Float): Float {
        val seconds = elapsedMs / MILLIS
        if (seconds <= 0f || seconds > SETTLED_SECONDS) return 0f
        return -height * exp(-HOP_DECAY * seconds) * sin(HOP_SPEED * seconds)
    }

    fun fade(elapsedMs: Float): Float = (elapsedMs / FADE_MS).coerceIn(0f, 1f)

    private const val HOP_DECAY = 5.5f
    private const val HOP_SPEED = 11f
    private const val FADE_MS = 150f
}

@Composable
fun RecapClock.passed(at: Int): State<Boolean> = remember(this, at) { derivedStateOf { now >= at } }

@Composable
fun Modifier.rise(at: Int, distance: Dp = 46.dp, fromScale: Float = 1f): Modifier {
    val clock = LocalRecapClock.current
    remember(clock, at) { clock.beat(at) }
    return graphicsLayer {
        val elapsed = clock.now - at
        val settled = RecapSpring.settle(elapsed)
        alpha = RecapSpring.fade(elapsed)
        translationY = (1f - settled) * distance.toPx()
        val grown = fromScale + (1f - fromScale) * settled
        scaleX = grown
        scaleY = grown
    }
}

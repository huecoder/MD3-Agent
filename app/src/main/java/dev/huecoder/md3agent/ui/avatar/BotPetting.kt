package dev.huecoder.md3agent.ui.avatar

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

enum class TouchKind { TAP, STROKE, CANCELLED }

internal class JellySpring(private val damping: Float, private val stiffness: Float) {
    var value = 0f
        private set
    var target = 0f
    private var velocity = 0f

    fun kick(speed: Float) {
        velocity += speed
    }

    fun step(seconds: Float) {
        velocity += (stiffness * (target - value) - 2f * damping * sqrt(stiffness) * velocity) * seconds
        value += velocity * seconds
    }

    fun rest(): Boolean {
        if (target != 0f || abs(value) > STILL || abs(velocity) > STILL_SPEED) return false
        value = 0f
        velocity = 0f
        return true
    }

    private companion object {
        const val STILL = 0.0015f
        const val STILL_SPEED = 0.02f
    }
}

@Stable
class BotPetting {
    private val pullX = JellySpring(damping = 0.36f, stiffness = 240f)
    private val pullY = JellySpring(damping = 0.36f, stiffness = 240f)
    private val stretch = JellySpring(damping = 0.34f, stiffness = 320f)
    private val sway = JellySpring(damping = 0.38f, stiffness = 260f)
    private val lidSpring = JellySpring(damping = 0.9f, stiffness = 300f)
    private val springs = listOf(pullX, pullY, stretch, sway, lidSpring)
    private var finger = Offset.Zero
    private var axis = Offset(1f, 0f)
    private var frame by mutableLongStateOf(0L)
    private var loop: Job? = null

    val lids: Float get() = if (frame >= 0) lidSpring.value.coerceIn(0f, 1f) else 0f

    val isMoving: Boolean get() = frame != 0L

    suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, half: Float, scope: CoroutineScope, sharesTouch: Boolean = false, onStroke: () -> Unit): TouchKind {
        var stroking = false
        var last = down.position
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return finish(stroking, TouchKind.CANCELLED)
            if (change.isConsumed && !stroking) return TouchKind.CANCELLED
            if (change.changedToUpIgnoreConsumed()) {
                if (stroking || !sharesTouch) change.consume()
                return finish(stroking, TouchKind.TAP)
            }
            val moved = change.position - down.position
            if (!stroking && moved.getDistance() > viewConfiguration.touchSlop) {
                if (sharesTouch && abs(moved.y) > abs(moved.x)) return TouchKind.CANCELLED
                stroking = true
                onStroke()
                lidSpring.target = 1f
            }
            if (stroking) {
                change.consume()
                stroke((change.position - Offset(half, half)) / half, (change.position - last) / half)
                last = change.position
                animate(scope)
            }
        }
    }

    internal fun stroke(reach: Offset, rubbed: Offset) {
        val distance = reach.getDistance()
        val direction = if (distance > AXIS_EPSILON) reach / distance else axis
        val strength = distance.coerceAtMost(1f)
        axis = direction
        finger = direction * (strength * HALF)
        pullX.target = direction.x * strength * MAX_PULL
        pullY.target = direction.y * strength * MAX_PULL
        pullX.kick(rubbed.x * RUB_PULL)
        pullY.kick(rubbed.y * RUB_PULL)
        stretch.target = strength * MAX_STRETCH
        stretch.kick(rubbed.getDistance() * RUB_STRETCH)
        sway.kick((reach.x * rubbed.y - reach.y * rubbed.x) * RUB_SWAY)
    }

    internal fun release() = springs.forEach { it.target = 0f }

    internal fun step(seconds: Float) = repeat(SUBSTEPS) { springs.forEach { it.step(seconds / SUBSTEPS) } }

    fun warp(point: Offset): Offset {
        if (frame == 0L) return point
        val turn = sway.value.coerceIn(-MAX_SWAY, MAX_SWAY)
        val turned = Offset(point.x * cos(turn) - point.y * sin(turn), point.x * sin(turn) + point.y * cos(turn))
        val amount = stretch.value.coerceIn(-LIMIT, LIMIT)
        val along = turned.x * axis.x + turned.y * axis.y
        val across = turned.y * axis.x - turned.x * axis.y
        val longer = along * (1f + amount)
        val thinner = across * (1f - amount * THINNING)
        val shaped = Offset(axis.x * longer - axis.y * thinner, axis.y * longer + axis.x * thinner)
        val away = turned - finger
        val nearness = FAR_SHARE + (1f - FAR_SHARE) * exp(-(away.x * away.x + away.y * away.y) / NEAR_SPREAD)
        return shaped + Offset(pullX.value.coerceIn(-LIMIT, LIMIT), pullY.value.coerceIn(-LIMIT, LIMIT)) * nearness
    }

    private fun finish(stroking: Boolean, otherwise: TouchKind): TouchKind {
        if (!stroking) return otherwise
        release()
        return TouchKind.STROKE
    }

    private fun animate(scope: CoroutineScope) {
        if (loop?.isActive == true) return
        loop = scope.launch {
            var previous = withFrameNanos { it }
            frame = previous
            try {
                while (true) {
                    val now = withFrameNanos { it }
                    step(((now - previous) / NANOS).coerceAtMost(LONGEST_FRAME))
                    previous = now
                    frame = now
                    if (springs.count { it.rest() } == springs.size) break
                }
            } finally {
                frame = 0L
            }
        }
    }

    private companion object {
        const val HALF = 0.5f
        const val MAX_PULL = 0.07f
        const val MAX_STRETCH = 0.055f
        const val RUB_PULL = 0.5f
        const val RUB_STRETCH = 0.7f
        const val RUB_SWAY = 1.1f
        const val MAX_SWAY = 0.16f
        const val LIMIT = 0.12f
        const val THINNING = 0.6f
        const val FAR_SHARE = 0.3f
        const val NEAR_SPREAD = 0.16f
        const val AXIS_EPSILON = 0.05f
        const val SUBSTEPS = 4
        const val NANOS = 1_000_000_000f
        const val LONGEST_FRAME = 0.034f
    }
}

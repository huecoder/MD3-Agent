package dev.huecoder.md3agent.ui.avatar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.random.Random

@Stable
class EyeMotion {
    val gaze = Animatable(Offset.Zero, Offset.VectorConverter)
    val blink = Animatable(0f)

    val wobble: Float
        get() = (gaze.velocity.getDistance() / WOBBLE_SPEED).coerceIn(0f, 1f)

    suspend fun lookTo(target: Offset, spec: AnimationSpec<Offset>) {
        try {
            gaze.animateTo(target, spec)
        } catch (interrupted: CancellationException) {
            currentCoroutineContext().ensureActive()
        }
    }

    suspend fun lookAround() {
        while (true) {
            val quick = Random.nextFloat() < SACCADE_CHANCE
            val target = Offset(Random.nextFloat() * 2f - 1f, (Random.nextFloat() * 2f - 1f) * VERTICAL_RANGE)
            lookTo(target, if (quick) GazeSprings.Saccade else GazeSprings.Glance)
            delay(Random.nextLong(GAZE_HOLD_MIN_MS, GAZE_HOLD_MAX_MS))
        }
    }

    suspend fun wander(isBusy: () -> Boolean) {
        while (true) {
            delay(Random.nextLong(WANDER_MIN_MS, WANDER_MAX_MS))
            if (isBusy()) continue
            val quick = Random.nextFloat() < SACCADE_CHANCE
            val target = if (Random.nextFloat() < HOME_CHANCE) Offset.Zero else Offset(Random.nextFloat() * 2f - 1f, (Random.nextFloat() * 2f - 1f) * VERTICAL_RANGE)
            lookTo(target, if (quick) GazeSprings.Saccade else GazeSprings.Glance)
        }
    }

    suspend fun blinkForever() {
        while (true) {
            delay(Random.nextLong(BLINK_MIN_GAP_MS, BLINK_MAX_GAP_MS))
            blinkOnce()
            if (Random.nextFloat() < DOUBLE_BLINK_CHANCE) {
                delay(DOUBLE_BLINK_GAP_MS)
                blinkOnce()
            }
        }
    }

    private suspend fun blinkOnce() {
        blink.animateTo(1f, tween(BLINK_CLOSE_MS))
        blink.animateTo(0f, tween(BLINK_OPEN_MS))
    }

    private companion object {
        const val WOBBLE_SPEED = 6f
        const val VERTICAL_RANGE = 0.8f
        const val SACCADE_CHANCE = 0.3f
        const val WANDER_MIN_MS = 900L
        const val WANDER_MAX_MS = 2_600L
        const val HOME_CHANCE = 0.35f
        const val GAZE_HOLD_MIN_MS = 300L
        const val GAZE_HOLD_MAX_MS = 1_400L
        const val BLINK_MIN_GAP_MS = 2_200L
        const val BLINK_MAX_GAP_MS = 5_200L
        const val BLINK_CLOSE_MS = 70
        const val BLINK_OPEN_MS = 120
        const val DOUBLE_BLINK_CHANCE = 0.2f
        const val DOUBLE_BLINK_GAP_MS = 140L
    }
}

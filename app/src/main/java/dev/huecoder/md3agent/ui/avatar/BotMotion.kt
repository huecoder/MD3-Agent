package dev.huecoder.md3agent.ui.avatar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Stable
class BotMotion(private val shapes: BotShapes, startWorking: Boolean) {
    private enum class Phase { RESTING, WAKING, STEPPING, SETTLING }

    private var phase = if (startWorking) Phase.STEPPING else Phase.RESTING
    private var shapeIndex = 0
    private var endIndex = if (startWorking) 1 else 0

    var morph: Morph by mutableStateOf(if (startWorking) shapes.step(0) else shapes.still())
        private set
    val progress = Animatable(0f)
    val rotation = Animatable(0f)
    private val eyes = EyeMotion()
    val gaze get() = eyes.gaze
    val blink get() = eyes.blink
    val wobble: Float get() = eyes.wobble

    suspend fun work() = coroutineScope {
        launch { eyes.lookAround() }
        finishCurrent()
        if (phase == Phase.RESTING || phase == Phase.SETTLING) {
            phase = Phase.WAKING
            morph = shapes.wake()
            endIndex = 0
            progress.snapTo(0f)
            launch { rotation.animateTo(rotation.value + STEP_TURN, TURN_SPEC) }
            progress.animateTo(1f, MORPH_SPEC)
            shapeIndex = endIndex
        }
        phase = Phase.STEPPING
        while (true) {
            morph = shapes.step(shapeIndex)
            endIndex = (shapeIndex + 1) % shapes.working.size
            progress.snapTo(0f)
            launch { rotation.animateTo(rotation.value + STEP_TURN, TURN_SPEC) }
            progress.animateTo(1f, MORPH_SPEC)
            shapeIndex = endIndex
            delay(STEP_HOLD_MS)
        }
    }

    suspend fun rest() = coroutineScope {
        launch { lookTo(Offset.Zero, GazeSprings.Home) }
        if (phase == Phase.RESTING) return@coroutineScope
        finishCurrent()
        if (phase == Phase.STEPPING || phase == Phase.WAKING) {
            phase = Phase.SETTLING
            morph = shapes.settle(shapeIndex)
            progress.snapTo(0f)
            launch { rotation.animateTo(settledRotation(), SETTLE_SPEC) }
            progress.animateTo(1f, SETTLE_SPEC)
        }
        phase = Phase.RESTING
        morph = shapes.still()
        progress.snapTo(0f)
    }

    suspend fun brace() {
        gaze.stop()
    }

    suspend fun lookTo(target: Offset, spec: AnimationSpec<Offset>) = eyes.lookTo(target, spec)

    suspend fun wander(isBusy: () -> Boolean) = eyes.wander { phase != Phase.RESTING || isBusy() }

    suspend fun blinkForever() = eyes.blinkForever()

    private suspend fun finishCurrent() {
        if (phase != Phase.RESTING && progress.value < 1f) progress.animateTo(1f, FINISH_SPEC)
        if (phase == Phase.STEPPING || phase == Phase.WAKING) shapeIndex = endIndex
    }

    private fun settledRotation(): Float {
        val symmetry = shapes.restSymmetryDegrees
        if (symmetry == 0f) return rotation.value
        return (rotation.value / symmetry).roundToInt() * symmetry
    }

    private companion object {
        const val STEP_TURN = 90f
        const val STEP_HOLD_MS = 120L
        val MORPH_SPEC = spring<Float>(dampingRatio = 0.6f, stiffness = 260f)
        val TURN_SPEC = spring<Float>(dampingRatio = 0.7f, stiffness = 120f)
        val FINISH_SPEC = spring<Float>(stiffness = Spring.StiffnessMedium)
        val SETTLE_SPEC = spring<Float>(dampingRatio = 0.75f, stiffness = 180f)
    }
}

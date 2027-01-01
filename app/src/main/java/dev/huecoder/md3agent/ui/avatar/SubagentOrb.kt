package dev.huecoder.md3agent.ui.avatar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import dev.huecoder.md3agent.ui.haptics.rememberHaptics
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.random.Random

enum class OrbMood { WORKING, RESTING, SLEEPING }

@Stable
class OrbMotion {
    val eyes = EyeMotion()
    val lift = Animatable(0f)
    val squash = Animatable(0f)
    val turn = Animatable(0f)
    val sleep = Animatable(0f)

    suspend fun settleInto(mood: OrbMood) = coroutineScope {
        launch { sleep.animateTo(if (mood == OrbMood.SLEEPING) 1f else 0f, SLEEP_SPEC) }
        if (mood == OrbMood.WORKING) {
            launch { eyes.lookAround() }
            launch { rollForever() }
            launch { hopForever() }
        } else {
            launch { eyes.lookTo(Offset.Zero, GazeSprings.Home) }
            launch { turn.animateTo(0f, TURN_SPEC) }
            launch { lift.animateTo(0f, LAND_SPEC) }
            launch { squash.animateTo(0f, LAND_SPEC) }
        }
    }

    private suspend fun hopForever() {
        delay(Random.nextLong(HOP_MS.toLong()))
        while (true) {
            launchHop()
            squash.animateTo(LANDING_SQUASH, tween(SQUASH_MS))
            squash.animateTo(0f, tween(SQUASH_MS))
        }
    }

    private suspend fun launchHop() {
        lift.animateTo(1f, tween(HOP_MS / 2, easing = LinearOutSlowInEasing))
        lift.animateTo(0f, tween(HOP_MS / 2, easing = FastOutLinearInEasing))
    }

    private suspend fun rollForever() {
        while (true) {
            delay(Random.nextLong(ROLL_MIN_GAP_MS, ROLL_MAX_GAP_MS))
            turn.snapTo(0f)
            turn.animateTo(if (Random.nextBoolean()) FULL_TURN else -FULL_TURN, TURN_SPEC)
        }
    }

    private companion object {
        const val HOP_MS = 900
        const val SQUASH_MS = 90
        const val LANDING_SQUASH = 0.08f
        const val ROLL_MIN_GAP_MS = 3_500L
        const val ROLL_MAX_GAP_MS = 7_000L
        const val FULL_TURN = 2f * PI.toFloat()
        val TURN_SPEC = spring<Float>(dampingRatio = 0.82f, stiffness = 46f, visibilityThreshold = 0.002f)
        val LAND_SPEC = spring<Float>(dampingRatio = 0.6f, stiffness = 300f)
        val SLEEP_SPEC = spring<Float>(dampingRatio = 1f, stiffness = 120f)
    }
}

@Composable
fun SubagentOrb(
    mood: OrbMood,
    size: Dp,
    modifier: Modifier = Modifier,
    bodyColor: Color,
    eyeColor: Color,
    ring: Color = Color.Unspecified,
) {
    val motion = remember { OrbMotion() }
    val petting = remember { BotPetting() }
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    LaunchedEffect(motion, mood) { motion.settleInto(mood) }
    LaunchedEffect(motion) { motion.eyes.blinkForever() }
    val touch = Modifier.pointerInput(petting) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            with(petting) { follow(down, this@pointerInput.size.width / 2f, scope, sharesTouch = true, onStroke = haptics::tick) }
        }
    }
    Canvas(modifier.size(size).then(touch)) {
        val side = this.size.minDimension
        val body = side * BODY_SHARE
        val radius = body / 2f
        val sleeping = motion.sleep.value.coerceIn(0f, 1f)
        translate(top = -motion.lift.value * side * HOP_SHARE) {
            if (ring.isSpecified) drawCircle(ring, radius + side * RING_SHARE)
            val squash = motion.squash.value
            scale(1f + squash * BULGE, 1f - squash, pivot = Offset(center.x, center.y + radius)) {
                if (petting.isMoving) drawPath(jellyCircle(petting, radius, center), bodyColor) else drawCircle(bodyColor, radius)
                val gaze = motion.eyes.gaze.value * (1f - sleeping)
                val (left, right) = BotGeometry.eyes(
                    orientation = Orientation.around(Vec3.Down, motion.turn.value),
                    blink = maxOf(motion.eyes.blink.value, sleeping, petting.lids * PETTED_LIDS),
                    safeRadius = EYE_SPHERE,
                    gaze = BotGeometry.gazeTowards(gaze.x, gaze.y),
                    wobble = motion.eyes.wobble,
                    shape = OrbEyes,
                )
                listOfNotNull(left, right).forEach { drawPath(it.toJellyPath(petting, body, center), eyeColor) }
            }
        }
    }
}

internal const val ORB_EYE_SCALE = 1.4f
internal val OrbEyes = EyeShape.Agent.enlarged(ORB_EYE_SCALE)
internal const val EYE_SPHERE = 0.49f
private const val PETTED_LIDS = 0.94f
private const val BODY_SHARE = 0.92f
private const val HOP_SHARE = 0.07f
private const val RING_SHARE = 0.075f
private const val BULGE = 0.45f

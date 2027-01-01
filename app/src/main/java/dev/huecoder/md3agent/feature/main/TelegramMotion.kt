package dev.huecoder.md3agent.feature.main

import dev.huecoder.md3agent.feature.recap.RecapSpring
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

internal data class CoinPose(
    val travel: Float,
    val lift: Float,
    val radius: Float,
    val squash: Float,
    val turn: Float,
    val roll: Float,
)

internal data class FacePose(
    val rise: Float,
    val nod: Float,
    val glance: Float,
    val blink: Float,
    val isHappy: Boolean,
    val eyeScale: Float,
)

internal object TelegramMotion {
    const val COIN_BIG = 64f
    const val COIN_SMALL = 24f
    const val CALM_AT = 4.33f
    private const val BLINK_AT = 0.5f
    private const val JUMP_AT = 1.05f
    private const val AIR_TIME = 0.68f
    private const val LAND_AT = JUMP_AT + AIR_TIME
    private const val HAPPY_AT = LAND_AT + 0.5f
    private const val HEADER_AT = JUMP_AT + 0.12f
    private const val TITLE_AT = LAND_AT - 0.06f
    private const val SUBTITLE_AT = LAND_AT + 0.04f
    private const val DOT_STEP = 0.05f
    private const val JUMP_HEIGHT = 34f
    private const val EYE_SWAP = 0.05f
    private const val FULL_TURN = 2f * PI.toFloat()

    fun headerIn(time: Float) = medium(time - HEADER_AT)
    fun headerAlpha(time: Float) = ((time - HEADER_AT) / 0.18f).coerceIn(0f, 1f)
    fun headerDip(time: Float) = 5f * ring(time - LAND_AT, 0.28f, 17f)
    fun titleIn(time: Float) = medium(time - TITLE_AT)
    fun titleAlpha(time: Float) = ((time - TITLE_AT) / 0.16f).coerceIn(0f, 1f)
    fun subtitleIn(time: Float) = medium(time - SUBTITLE_AT).coerceAtLeast(0f)
    fun subtitleAlpha(time: Float) = ((time - SUBTITLE_AT) / 0.16f).coerceIn(0f, 1f)
    fun dotIn(time: Float, index: Int) = fast(time - SUBTITLE_AT - index * DOT_STEP).coerceAtLeast(0f)

    fun coin(time: Float): CoinPose {
        val air = ((time - JUMP_AT) / AIR_TIME).coerceIn(0f, 1f)
        val landed = time - LAND_AT
        val happy = time - HAPPY_AT
        val eased = smooth(air)
        val zoom = mix(0.35f, 1f, spring(time, 200f, 0.6f))
        val crouch = smooth((time - JUMP_AT + 0.2f) / 0.17f) * (1f - ((time - JUMP_AT) / 0.07f).coerceIn(0f, 1f))
        val arc = 4f * JUMP_HEIGHT * air * (1f - air) * (1f - 0.25f * air)
        val hops = bounce(landed, 0.24f, 11f) + bounce(landed - 0.24f, 0.14f, 3f) + bounce(happy, 0.26f, 6f)
        val squash = crouch * 0.09f + impact(landed, 0.2f, 14f) + impact(landed - 0.24f, 0.1f, 16f) +
            impact(happy - 0.26f, 0.1f, 15f) - 0.07f * sin(PI.toFloat() * air)
        val sway = if (time < JUMP_AT) 0.16f * sin(time * 2.6f) else 0f
        val turn = mix(-0.75f, 0f, settle(time, 0.5f, 9f)) + sway * (1f - air) + FULL_TURN * mix(air, eased, 0.5f) +
            0.32f * ring(landed, 0.2f, 13f) + 0.3f * ring(happy, 0.2f, 12f)
        return CoinPose(
            travel = mix(air, eased, 0.55f),
            lift = arc + hops - crouch * 7f - headerDip(time),
            radius = mix(COIN_BIG * zoom, COIN_SMALL, smooth(air * 1.02f)),
            squash = squash,
            turn = turn,
            roll = -0.22f * sin(PI.toFloat() * air),
        )
    }

    fun face(time: Float): FacePose {
        val happy = time - HAPPY_AT
        val calm = time - CALM_AT
        val idle = calm.coerceAtLeast(0f)
        val isHappy = happy > EYE_SWAP && calm < EYE_SWAP
        return FacePose(
            rise = spring(time - 0.06f, 200f, 0.8f),
            nod = ring(happy, 0.2f, 12f),
            glance = smooth(idle / 0.35f) * (1f - smooth((idle % 7f - 2.2f) / 0.4f)),
            blink = maxOf(lid(time - BLINK_AT), lid(time - LAND_AT - 0.02f), lid(if (calm > 0f) calm % 3.4f - 2.6f else -1f)),
            isHappy = isHappy,
            eyeScale = when {
                happy < 0f -> 1f
                happy < EYE_SWAP -> 1f - happy / EYE_SWAP
                isHappy -> fast(happy - EYE_SWAP) * (1f - idle / EYE_SWAP)
                else -> fast(calm - EYE_SWAP)
            }.coerceAtLeast(0f),
        )
    }

    private fun fast(elapsed: Float) = spring(elapsed, 800f, 0.6f)
    private fun medium(elapsed: Float) = spring(elapsed, 380f, 0.8f)
    private fun settle(elapsed: Float, damping: Float, speed: Float) = spring(elapsed, speed * speed, damping)
    private fun spring(elapsed: Float, stiffness: Float, damping: Float) = RecapSpring.settle(elapsed * 1000f, stiffness, damping)
    private fun ring(elapsed: Float, damping: Float, speed: Float) = if (elapsed <= 0f) 0f else exp(-damping * speed * elapsed) * sin(speed * elapsed)
    private fun impact(elapsed: Float, amount: Float, decay: Float) = if (elapsed <= 0f) 0f else amount * exp(-decay * elapsed)
    private fun bounce(elapsed: Float, length: Float, height: Float): Float {
        val part = elapsed / length
        return if (part in 0f..1f) 4f * height * part * (1f - part) else 0f
    }

    private fun lid(elapsed: Float) = when {
        elapsed < 0f || elapsed > 0.24f -> 0f
        elapsed < 0.08f -> elapsed / 0.08f
        else -> 1f - (elapsed - 0.08f) / 0.16f
    }

    private fun smooth(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    private fun mix(from: Float, to: Float, part: Float) = from + (to - from) * part
}

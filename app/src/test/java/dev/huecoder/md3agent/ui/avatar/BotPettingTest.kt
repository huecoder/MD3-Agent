package dev.huecoder.md3agent.ui.avatar

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BotPettingTest {
    @Test
    fun springMovesEvenWhenTargetChangesEveryFrame() {
        val spring = JellySpring(damping = 0.2f, stiffness = 210f)
        repeat(12) { frame ->
            spring.target = 0.1f + frame * 0.001f
            repeat(4) { spring.step(1f / 480f) }
        }
        assertTrue("moved only ${spring.value}", spring.value > 0.05f)
    }

    @Test
    fun wobblesPastRestAndThenSettles() {
        val spring = JellySpring(damping = 0.2f, stiffness = 210f).apply { target = 0.13f }
        repeat(240) { spring.step(1f / 480f) }
        spring.target = 0f
        var lowest = 0f
        var steps = 0
        while (!spring.rest()) {
            spring.step(1f / 480f)
            lowest = minOf(lowest, spring.value)
            check(++steps < 480 * 4) { "never settles" }
        }
        assertTrue("no wobble: $lowest", lowest < -0.03f)
        assertEquals(0f, spring.value, 0f)
        assertEquals(Offset(0.3f, 0.1f), BotPetting().warp(Offset(0.3f, 0.1f)))
    }
}

package dev.huecoder.md3agent.feature.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropMathTest {
    @Test
    fun touchesExactlyAndNeverOverlaps() {
        repeat(12) { index -> assertEquals(0f, BackdropMath.gap(BackdropMath.pose(index * BackdropMath.BOUNCE_SECONDS)), 0.5f) }
        var seconds = 0f
        while (seconds < 36f) {
            assertTrue("overlap at $seconds", BackdropMath.gap(BackdropMath.pose(seconds)) > -1f)
            seconds += 0.05f
        }
    }

    @Test
    fun signatureIsTheLastLine() {
        assertEquals("Hi there\n\nBye" to "- Chef", splitSignature("Hi there\n\nBye\n\n- Chef"))
        assertEquals("One line" to "", splitSignature("One line"))
    }
}

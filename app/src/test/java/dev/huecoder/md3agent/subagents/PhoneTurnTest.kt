package dev.huecoder.md3agent.subagents

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneTurnTest {
    private val busy = mutableSetOf("main", "a", "b", "bg", "other")
    private val family = mapOf(
        "a" to PhoneTurn.Member("main", background = false),
        "b" to PhoneTurn.Member("main", background = false),
        "bg" to PhoneTurn.Member("main", background = true),
    )
    private val turn = PhoneTurn(busy::contains, family::get)

    @Test
    fun `a helper takes over from the chat that waits for it`() {
        assertTrue(turn.claim("main"))
        assertTrue(turn.claim("a"))
        assertTrue(turn.claim("a"))
    }

    @Test
    fun `two helpers cannot drive the screen together`() {
        assertTrue(turn.claim("a"))
        assertFalse(turn.claim("b"))
        busy -= "a"
        assertTrue(turn.claim("b"))
    }

    @Test
    fun `a background helper does not take the screen from a working chat`() {
        assertTrue(turn.claim("main"))
        assertFalse(turn.claim("bg"))
    }

    @Test
    fun `unrelated chats keep working as before`() {
        assertTrue(turn.claim("a"))
        assertTrue(turn.claim("other"))
    }
}

package dev.huecoder.md3agent.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseTest {
    @Test
    fun `matches the wake word in a sentence and ignores punctuation and case`() {
        assertTrue(WakePhrase.matches("Jarvis, what time is it?"))
        assertTrue(WakePhrase.matches("hey jarvis"))
        assertTrue(WakePhrase.matches("JÁRVIS"))
    }

    @Test
    fun `does not match unrelated speech or a word that merely contains the name`() {
        assertFalse(WakePhrase.matches("javiers is a name"))
        assertFalse(WakePhrase.matches("what time is it"))
    }

    @Test
    fun `extracts the command after the wake word`() {
        assertEquals("open Spotify", WakePhrase.command("Jarvis, open Spotify"))
        assertEquals("what time is it", WakePhrase.command("hey jarvis what time is it"))
    }

    @Test
    fun `returns no command when only the wake word is said`() {
        assertNull(WakePhrase.command("Jarvis"))
        assertNull(WakePhrase.command("Jarvis!"))
    }
}

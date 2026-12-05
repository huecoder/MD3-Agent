package dev.huecoder.md3agent.system.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectTargetsTest {
    @Test
    fun `keeps an explicit http or https url`() {
        assertEquals("https://example.com/path?q=1", DirectTargets.urlOf("https://example.com/path?q=1"))
        assertEquals("http://example.com", DirectTargets.urlOf("http://example.com"))
    }

    @Test
    fun `adds https to a bare domain`() {
        assertEquals("https://youtube.com", DirectTargets.urlOf("youtube.com"))
        assertEquals("https://openai.com/docs", DirectTargets.urlOf("openai.com/docs"))
    }

    @Test
    fun `treats an app name or a sentence as an app, not a url`() {
        assertNull(DirectTargets.urlOf("WhatsApp"))
        assertNull(DirectTargets.urlOf("abre la app"))
        assertNull(DirectTargets.urlOf(""))
    }
}

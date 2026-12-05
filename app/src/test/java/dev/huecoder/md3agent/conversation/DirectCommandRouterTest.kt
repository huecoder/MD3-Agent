package dev.huecoder.md3agent.conversation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectCommandRouterTest {
    @Test
    fun `recognizes simple open requests in spanish and english`() {
        assertEquals("WhatsApp", DirectCommandRouter.target("abrí WhatsApp"))
        assertEquals("YouTube", DirectCommandRouter.target("Abre YouTube!"))
        assertEquals("Spotify", DirectCommandRouter.target("abrime Spotify por favor"))
        assertEquals("Google Maps", DirectCommandRouter.target("abrí la app de Google Maps"))
        assertEquals("youtube.com", DirectCommandRouter.target("abrí youtube.com"))
        assertEquals("TikTok", DirectCommandRouter.target("open TikTok"))
    }

    @Test
    fun `leaves requests that do more than open to the assistant`() {
        assertNull(DirectCommandRouter.target("abrí WhatsApp y mandale un mensaje a Juan"))
        assertNull(DirectCommandRouter.target("abrí TikTok y buscá gatitos"))
        assertNull(DirectCommandRouter.target("buscá en TikTok gatitos"))
        assertNull(DirectCommandRouter.target("hola, cómo estás"))
        assertNull(DirectCommandRouter.target("abrí"))
    }
}

package dev.huecoder.md3agent.system.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkTargetsTest {
    private fun address(text: String) = LinkTargets.parse(text) as LinkTarget.Address

    @Test
    fun `a bare domain becomes an https link`() {
        assertEquals(LinkTarget.Address("https://example.com", LinkTarget.Mode.VIEW), LinkTargets.parse("example.com"))
        assertEquals("https://www.youtube.com/results?search_query=cats", address("www.youtube.com/results?search_query=cats").uri)
        assertEquals("https://localhost:8080", address("localhost:8080").uri)
    }

    @Test
    fun `full addresses and deep links are passed on as they are`() {
        assertEquals("https://t.me/durov", address("https://t.me/durov").uri)
        assertEquals("tg:resolve?domain=durov", address("tg:resolve?domain=durov").uri)
        assertEquals("spotify:track:123", address("spotify:track:123").uri)
        assertEquals("geo:0,0?q=cafe", address("geo:0,0?q=cafe").uri)
    }

    @Test
    fun `phone numbers dial and mail or text opens a draft`() {
        assertEquals(LinkTarget.Mode.DIAL, address("tel:+79991234567").mode)
        assertEquals(LinkTarget.Mode.DIAL, address("tel:5551234").mode)
        assertEquals(LinkTarget.Mode.SEND, address("mailto:a@b.c").mode)
        assertEquals(LinkTarget.Mode.SEND, address("smsto:+123").mode)
    }

    @Test
    fun `settings pages and app info resolve`() {
        assertEquals(LinkTarget.SettingsPage("wifi", "android.settings.WIFI_SETTINGS"), LinkTargets.parse("settings:wifi"))
        assertEquals(LinkTarget.SettingsPage("bluetooth", "android.settings.BLUETOOTH_SETTINGS"), LinkTargets.parse("Settings: Bluetooth"))
        assertEquals(LinkTarget.SettingsPage("main", "android.settings.SETTINGS"), LinkTargets.parse("settings:"))
        assertEquals(LinkTarget.AppInfo("Google Maps"), LinkTargets.parse("settings:app:Google Maps"))
        assertNull(LinkTargets.parse("settings:unknown"))
        assertNull(LinkTargets.parse("settings:app:"))
    }

    @Test
    fun `dangerous schemes and plain words are refused`() {
        listOf("file:///sdcard/a.txt", "content://media/1", "javascript:alert(1)", "intent://x#Intent;end", "data:text/html,hi", "hello world", "youtube", "").forEach {
            assertNull(it, LinkTargets.parse(it))
        }
    }

    @Test
    fun `the help lists every settings page`() {
        LinkTargets.SETTINGS_PAGES.keys.forEach { assertTrue(LinkTargets.HELP.contains(it)) }
    }
}

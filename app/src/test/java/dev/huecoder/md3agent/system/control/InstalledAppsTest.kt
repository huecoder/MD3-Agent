package dev.huecoder.md3agent.system.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstalledAppsTest {
    private val apps = listOf(
        LaunchableApp("Telegram", "org.telegram.messenger", "Main"),
        LaunchableApp("Telegram X", "org.thunderdog.challegram", "Main"),
        LaunchableApp("Google Maps", "com.google.android.apps.maps", "Main"),
        LaunchableApp("Камера", "com.android.camera", "Main"),
    )

    @Test
    fun `exact label wins over longer prefix matches`() {
        assertEquals("org.telegram.messenger", InstalledApps.best(apps, "telegram")?.packageName)
    }

    @Test
    fun `partial label and package names match`() {
        assertEquals("Google Maps", InstalledApps.best(apps, "maps")?.label)
        assertEquals("Telegram X", InstalledApps.best(apps, "challegram")?.label)
        assertEquals("Камера", InstalledApps.best(apps, "камера")?.label)
    }

    @Test
    fun `the name list is sorted, distinct and capped`() {
        val many = apps + LaunchableApp("Telegram", "org.telegram.plus", "Main")

        assertEquals("Google Maps, Telegram, Telegram X, Камера", InstalledApps.names(many))
        assertEquals("Google Maps, Telegram, +2 more", InstalledApps.names(many, limit = 2))
    }

    @Test
    fun `alternatives skip the chosen app and tell exact from fuzzy matches`() {
        val chosen = InstalledApps.best(apps, "tele")!!

        assertEquals(listOf("Telegram X"), InstalledApps.alternatives(apps, "tele", chosen).map { it.label })
        assertEquals(false, InstalledApps.isExact(chosen, "tele"))
        assertEquals(true, InstalledApps.isExact(chosen, " TELEGRAM "))
    }

    @Test
    fun `blank and unknown queries find nothing`() {
        assertNull(InstalledApps.best(apps, "  "))
        assertNull(InstalledApps.best(apps, "spotify"))
    }
}

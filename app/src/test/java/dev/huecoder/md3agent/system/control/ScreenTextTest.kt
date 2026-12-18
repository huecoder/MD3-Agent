package dev.huecoder.md3agent.system.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextTest {
    private val elements = listOf(
        testElement(1, "Settings", role = "Text", clickable = false, box = ScreenBox(100, 100, 300, 180)),
        testElement(2, "Wi-Fi", role = "Item", box = ScreenBox(0, 300, 1080, 400)),
        testElement(3, "", role = "List", clickable = false, scrollable = true, scrollMoves = "down/up", box = ScreenBox(0, 200, 1080, 2300)),
        testElement(4, "Bluetooth", partial = true, box = ScreenBox(0, 2250, 1080, 2400)),
    )

    private fun describe(find: ElementSelector? = null, hidden: Int = 0, cutouts: List<ScreenBox> = emptyList(), detailed: Boolean = false) =
        ScreenText.describe("com.android.settings", 1080, 2400, cutouts, elements, hidden, detailed, find)

    @Test
    fun `the header names the app and the screen`() {
        assertTrue(describe().startsWith("App: com.android.settings, screen 1080x2400"))
    }

    @Test
    fun `the header puts the app name before its package`() {
        val text = ScreenText.describe("com.android.settings", 1080, 2400, emptyList(), elements, 0, appLabel = "Settings")

        assertTrue(text.startsWith("App: Settings (com.android.settings), screen 1080x2400"))
        assertEquals("unknown", ScreenText.appName(null, "Settings"))
        assertEquals("com.x", ScreenText.appName("com.x", "com.x"))
    }

    @Test
    fun `an element under the open keyboard is marked`() {
        assertTrue(ScreenText.line(elements[3], detailed = false, keyboardTop = 2300).contains("behind the keyboard"))
        assertFalse(ScreenText.line(elements[1], detailed = false, keyboardTop = 2300).contains("keyboard"))
        assertFalse(ScreenText.line(elements[3], detailed = false).contains("keyboard"))
    }

    @Test
    fun `an element without a label shows its view id`() {
        val icon = testElement(5, "", role = "Image", viewId = "action_search", box = ScreenBox(900, 100, 1000, 200))

        assertEquals("[5] Image (tap) @950,150 id=action_search", ScreenText.line(icon, detailed = false))
        assertEquals("[2] Item \"Wi-Fi\" (tap) @540,350", ScreenText.line(elements[1], detailed = false))
    }

    @Test
    fun `cutouts are listed in the header`() {
        val text = describe(cutouts = listOf(ScreenBox(400, 0, 680, 90)))

        assertTrue(text.lines().first().contains("cutouts 400,0-680,90"))
    }

    @Test
    fun `each element shows role, label, traits and its center`() {
        val lines = describe().lines()

        assertEquals("[2] Item \"Wi-Fi\" (tap) @540,350", lines[2])
        assertEquals("[1] Text \"Settings\" @200,140", lines[1])
    }

    @Test
    fun `lists show which way they can scroll`() {
        assertTrue(describe().contains("[3] List (scroll down/up) @540,1250"))
    }

    @Test
    fun `a partly visible element says so`() {
        assertTrue(describe().contains("[4] Item \"Bluetooth\" (tap, partly visible)"))
    }

    @Test
    fun `hidden elements are announced`() {
        assertTrue(describe(hidden = 12).contains("+12 more elements are not shown"))
        assertFalse(describe(hidden = 0).contains("more elements"))
    }

    @Test
    fun `find lists only the matches with their exact bounds`() {
        val text = describe(find = ElementSelector(text = "wi-fi"), hidden = 3)

        assertTrue(text.contains("Found 1 of 7 elements for text \"wi-fi\""))
        assertTrue(text.contains("[2] Item \"Wi-Fi\" (tap) @540,350 bounds=[0,300][1080,400]"))
        assertFalse(text.contains("Bluetooth"))
        assertFalse(text.contains("more elements"))
    }

    @Test
    fun `find that matches nothing says where to look next`() {
        val text = describe(find = ElementSelector(text = "nothing here"))

        assertTrue(text.contains("Found 0 of 4"))
        assertTrue(text.contains("Nothing matches"))
    }

    @Test
    fun `a hollow web view or a nearly empty tree asks for another read`() {
        fun snapshot(count: Int, webEmpty: Boolean) = ScreenSnapshot(
            "org.cromite", (1..count).map { testElement(it, "Item $it") }, 0, 1080, 2400, emptyList(),
            ScreenProbe("org.cromite", 1L, emptyList()), emptyMap(), webEmpty = webEmpty,
        )

        assertTrue(snapshot(8, webEmpty = true).needsRetry)
        assertTrue(snapshot(2, webEmpty = false).needsRetry)
        assertFalse(snapshot(8, webEmpty = false).needsRetry)
    }

    @Test
    fun `an empty screen asks for coordinates`() {
        val text = ScreenText.describe("com.game", 1080, 2400, emptyList(), emptyList(), 0)

        assertTrue(text.contains("No readable elements"))
    }
}

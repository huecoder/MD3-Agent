package dev.huecoder.md3agent.system.server

import org.junit.Assert.assertEquals
import org.junit.Test

class WireScreenTest {
    private fun node(id: Int, parent: Int, text: String?) = WireNode(
        id, parent, WireNode.VISIBLE or WireNode.CLICKABLE, 0, 10, 720, 90, 3, WireNode.NONE, WireNode.NONE, WireNode.NONE, WireNode.NONE,
        "android.widget.TextView", "com.example", text, null, "", "com.example:id/title",
    )

    @Test
    fun `a screen survives the trip`() {
        val windows = listOf(
            WireWindow(1, active = true, focused = false, 0, 0, 720, 1600, listOf(node(1, WireNode.NONE, null), node(2, 1, "Привет 👋"))),
            WireWindow(2, active = false, focused = true, 0, 1000, 720, 1600, emptyList()),
        )
        assertEquals(windows, WireScreen.decode(WireScreen.encode(windows)))
    }

    @Test
    fun `text longer than the short string limit survives`() {
        val long = node(7, WireNode.NONE, "я".repeat(70_000))
        assertEquals(long, WireScreen.decodeNode(WireScreen.encodeNode(long)))
    }
}

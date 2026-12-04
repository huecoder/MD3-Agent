package dev.huecoder.md3agent.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReferenceLinksTest {
    @Test
    fun filesFoldersAndChatsAreRecognized() {
        assertEquals(Reference.Path("/sdcard/Download/a b.txt", isFolder = false), ReferenceLinks.parse("file:///sdcard/Download/a%20b.txt"))
        assertEquals(Reference.Path("/sdcard/Download", isFolder = true), ReferenceLinks.parse("<file:///sdcard/Download/>"))
        assertEquals(Reference.Path("/data/x+y.md", isFolder = false), ReferenceLinks.parse("/data/x+y.md"))
        assertEquals(Reference.Chat("c-12_ab"), ReferenceLinks.parse("chat://c-12_ab"))
    }

    @Test
    fun ordinaryLinksStayOrdinary() {
        assertNull(ReferenceLinks.parse("https://example.com/a"))
        assertNull(ReferenceLinks.parse("//cdn.example.com/a.js"))
        assertNull(ReferenceLinks.parse("chat://bad id"))
        assertNull(ReferenceLinks.parse("file://relative/path"))
    }

    @Test
    fun findAllSkipsImagesAndRepeats() {
        val markdown = "See [notes](file:///w/notes.md), ![pic](/w/p.png) and [notes again](file:///w/notes.md) in [old chat](chat://abc)."
        val links = ReferenceLinks.findAll(markdown)
        assertEquals(listOf("file:///w/notes.md", "chat://abc"), links.map { it.destination })
        assertEquals("notes", links.first().label)
    }
}

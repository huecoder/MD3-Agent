package dev.huecoder.md3agent.ui.media

import dev.huecoder.md3agent.ui.markdown.MarkdownBlock
import dev.huecoder.md3agent.ui.markdown.MarkdownBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSyntaxTest {
    @Test
    fun `extension decides the kind and ignores query and fragment`() {
        assertEquals(MediaKind.AUDIO, MediaKind.ofLocation("https://a.b/song.MP3?token=1#t=5"))
        assertEquals(MediaKind.VIDEO, MediaKind.ofLocation("/sdcard/clip.mp4"))
        assertNull(MediaKind.ofLocation("https://a.b/photo.png"))
        assertNull(MediaKind.ofLocation("https://a.b/audio"))
    }

    @Test
    fun `plain subtitle without options`() {
        val item = MediaSyntax.line("![Song](https://a.b/s.mp3 \"Some artist\")")!!
        assertEquals("Song", item.title)
        assertEquals("Some artist", item.subtitle)
        assertEquals(false, item.compact)
        assertNull(item.cover)
    }

    @Test
    fun `options before a bar keep the cover url case`() {
        val item = MediaSyntax.line("![Song](https://a.b/s.mp3 \"compact cover=https://a.b/Cover.JPG | Live\")")!!
        assertEquals(true, item.compact)
        assertEquals("https://a.b/Cover.JPG", item.cover)
        assertEquals("Live", item.subtitle)
    }

    @Test
    fun `two pictures on one line are not media`() {
        assertNull(MediaSyntax.line("![a](https://a.b/s.mp3) ![b](https://a.b/t.mp3)"))
        assertNull(MediaSyntax.line("![a](https://a.b/photo.png)"))
    }

    @Test
    fun `media line splits text and pictures around it`() {
        val blocks = MarkdownBlocks.split("before\n\n![p](https://a.b/p.png)\n![v](https://a.b/v.mp4)\n![q](https://a.b/q.png)\n\nafter")
        assertEquals(
            listOf("Text", "Pictures", "Media", "Pictures", "Text"),
            blocks.map { it::class.simpleName },
        )
        assertTrue((blocks[2] as MarkdownBlock.Media).item.kind == MediaKind.VIDEO)
    }

    @Test
    fun `time formats minutes and hours`() {
        assertEquals("0:00", MediaTime.format(-5))
        assertEquals("1:05", MediaTime.format(65_000))
        assertEquals("1:01:01", MediaTime.format(3_661_000))
    }
}

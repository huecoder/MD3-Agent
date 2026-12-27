package dev.huecoder.md3agent.prompt

import dev.huecoder.md3agent.data.db.MemoryEntity
import dev.huecoder.md3agent.data.db.MemoryTier
import org.junit.Assert.assertEquals
import org.junit.Test

class PromptPinsTest {
    private var now = 0L
    private var renders = 0
    private val pins = PromptPins { now }
    private val basis = PromptBasis("Mira", "Hi", listOf("note"), emptyList(), "layer", isPrivate = true)
    private val name = memory("a", "Name is Max")
    private val city = memory("b", "Lives in Riga")

    private fun memory(id: String, content: String) = MemoryEntity(id, MemoryTier.INSTANT, id, content, 0, 0)

    private fun text(memories: List<MemoryEntity>, basis: PromptBasis = this.basis, chat: String = "c") =
        pins.text(chat, basis, memories) { "prompt ${++renders}" }

    @Test
    fun `a memory saved during the chat does not rewrite the prompt`() {
        assertEquals("prompt 1", text(listOf(name)))
        assertEquals("prompt 1", text(listOf(name, city)))
        assertEquals("prompt 2", text(listOf(name, city), chat = "other"))
    }

    @Test
    fun `an edited or deleted memory reaches the prompt at once`() {
        text(listOf(name, city))
        assertEquals("prompt 2", text(listOf(name)))
        assertEquals("prompt 3", text(listOf(memory("a", "Name is Leo"))))
    }

    @Test
    fun `changed settings, a long pause and a compaction build the prompt again`() {
        text(listOf(name))
        assertEquals("prompt 2", text(listOf(name), basis.copy(accessNotes = emptyList())))
        now += 59 * 60 * 1000L
        assertEquals("prompt 2", text(listOf(name), basis.copy(accessNotes = emptyList())))
        now += 61 * 60 * 1000L
        assertEquals("prompt 3", text(listOf(name), basis.copy(accessNotes = emptyList())))
        pins.release("c")
        assertEquals("prompt 4", text(listOf(name), basis.copy(accessNotes = emptyList())))
    }

    @Test
    fun `the prompt without memories is kept apart from the private one`() {
        val private = text(listOf(name))
        text(emptyList(), basis.copy(isPrivate = false))
        assertEquals(private, text(listOf(name)))
    }
}

package dev.huecoder.md3agent.prompt

import dev.huecoder.md3agent.data.db.MemoryEntity
import dev.huecoder.md3agent.skills.Skill

data class PromptBasis(
    val agentName: String,
    val template: String,
    val accessNotes: List<String>,
    val skills: List<Skill>,
    val layer: String,
    val isPrivate: Boolean,
)

class PromptPins(private val clock: () -> Long) {
    private data class Fact(val id: String, val title: String, val content: String)

    private data class Pin(val basis: PromptBasis, val facts: List<Fact>, val text: String, val usedAt: Long)

    private val pins = HashMap<Pair<String, Boolean>, Pin>()

    @Synchronized
    fun text(chatId: String, basis: PromptBasis, memories: List<MemoryEntity>, render: () -> String): String {
        val now = clock()
        pins.values.removeAll { now - it.usedAt > KEEP_MS }
        val key = chatId to basis.isPrivate
        val facts = memories.map { Fact(it.id, it.title, it.content) }
        val pin = pins[key]?.takeIf { it.basis == basis && facts.containsAll(it.facts) } ?: Pin(basis, facts, render(), now)
        pins[key] = pin.copy(usedAt = now)
        return pin.text
    }

    @Synchronized
    fun release(chatId: String) {
        pins.keys.removeAll { it.first == chatId }
    }

    private companion object {
        const val KEEP_MS = 60 * 60 * 1000L
    }
}

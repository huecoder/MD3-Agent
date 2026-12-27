package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole

object SharedConversation {
    private const val MAX_MESSAGES = 12
    private const val MAX_MESSAGE_CHARS = 2_000
    private const val MAX_CHARS = 12_000

    fun attach(task: String, history: List<MessageEntity>): String {
        val lines = ArrayDeque<String>()
        var used = 0
        for (message in history.asReversed()) {
            val speaker = when (message.role) {
                MessageRole.USER -> "User"
                MessageRole.ASSISTANT -> "Caller"
                else -> continue
            }
            val text = message.content.trim().ifEmpty { null } ?: continue
            val line = "$speaker: " + if (text.length > MAX_MESSAGE_CHARS) text.take(MAX_MESSAGE_CHARS) + "…" else text
            if (lines.size >= MAX_MESSAGES || used + line.length > MAX_CHARS) break
            lines.addFirst(line)
            used += line.length
        }
        if (lines.isEmpty()) return task
        return "$task\n\nThe conversation this task comes from, for background only. Your task is the one above.\n<conversation>\n${lines.joinToString("\n\n")}\n</conversation>"
    }
}

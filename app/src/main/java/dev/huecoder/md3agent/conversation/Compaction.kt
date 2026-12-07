package dev.huecoder.md3agent.conversation

import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.tools.chats.ReadChatTool

object Compaction {
    fun effective(history: List<MessageEntity>): List<MessageEntity> {
        val at = history.indexOfLast { it.role == MessageRole.COMPACTION }
        if (at < 0) return history
        val summary = history[at].let { it.copy(role = MessageRole.USER, content = wrap(it.content), attachmentsJson = null, contextNote = null) }
        return listOf(summary) + history.drop(at + 1)
    }

    private fun wrap(summary: String) =
        "The conversation so far was compacted to save context. This is your summary of everything before this point:\n\n" +
            summary.trim() + "\n\n" +
            "If you need the exact earlier wording, call ${ReadChatTool.NAME} without chat_id and page back with offset."

    const val INSTRUCTION = "Write a handoff summary of this conversation. Everything above will be dropped from your context and replaced by your summary, " +
        "so it must let you continue the work seamlessly. Cover: what the user wants and why; decisions made and the reasons; " +
        "what is done so far (files, paths, commands, results); the current state and what is in progress; open questions and next steps; " +
        "the user's preferences and constraints, and facts about their setup that matter. Keep exact names, paths, ids, numbers and any short " +
        "code or commands you will need again. Do not call tools. Reply with the summary only, in the language of the conversation, no preamble."
}

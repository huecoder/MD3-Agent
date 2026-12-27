package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.conversation.ConversationRunner
import dev.huecoder.md3agent.data.chat.ChatRepository
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.system.control.OwnScreens
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class ScreenKeeper(private val screens: OwnScreens, private val runner: ConversationRunner, private val chats: ChatRepository) {
    private data class Work(val open: Set<String>, val running: Set<String>, val awaited: Set<String>, val watched: Set<String>)

    suspend fun run() = combine(
        screens.open.map { it.keys }, runner.drafts.map { it.keys }, runner.subagents.awaited.map { it.keys }, screens.watched, ::Work,
    ).distinctUntilChanged().collect { work -> work.open.forEach { decide(it, work) } }

    private suspend fun decide(chatId: String, work: Work) {
        val chat = chats.chat(chatId) ?: return
        if (chatId in work.running || chatId in work.watched) return screens.keep(chatId)
        val parentId = chat.parentChatId
        val callerIsDone = parentId != null && parentId !in work.running && parentId !in work.awaited
        val isOver = callerIsDone && !screens.isHeld(chatId) && isDone(chatId)
        screens.closeAfter(chatId, if (isOver) FINISHED_CLOSE_MS else IDLE_CLOSE_MS)
    }

    private suspend fun isDone(chatId: String): Boolean =
        chats.history(chatId).lastOrNull { it.role == MessageRole.ASSISTANT }?.let { it.status == MessageStatus.COMPLETE && it.toolCallsJson == null } == true

    private companion object {
        const val FINISHED_CLOSE_MS = 4_000L
        const val IDLE_CLOSE_MS = 600_000L
    }
}

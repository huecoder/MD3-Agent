package dev.huecoder.md3agent.feature.chat

import dev.huecoder.md3agent.data.chat.ChatTint
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class SubagentListTest {
    private fun helper(id: String, state: SubagentState, finishedAt: Long? = null) =
        SubagentUi(id, callId = null, title = id, tint = ChatTint.Default, state = state, startedAt = 1, finishedAt = finishedAt)

    private fun row(createdAt: Long) = MessageEntity(
        id = "m$createdAt", chatId = "c", role = MessageRole.ASSISTANT, content = "", reasoning = null, status = MessageStatus.COMPLETE,
        errorText = null, createdAt = createdAt, modelId = null, toolCallsJson = null, toolCallId = null,
    )

    private fun reply(startedAt: Long) =
        ChatItem.Reply("r$startedAt", emptyList(), isActive = false, isWaiting = false, startedAt = startedAt, finishedAt = null, usage = null, end = null, anchor = row(startedAt))

    private val helpers = listOf(helper("old", SubagentState.DONE, 50), helper("fresh", SubagentState.DONE, 150), helper("busy", SubagentState.WORKING))

    @Test
    fun `finished ones stay until the next message of the user`() {
        val messages = listOf(reply(10), ChatItem.User("u", "go", emptyList(), null), reply(100))
        assertEquals(listOf("fresh", "busy"), SubagentList.current(messages, helpers).map { it.id })
    }

    @Test
    fun `right after a message only the working ones are left`() {
        val messages = listOf(reply(10), ChatItem.User("u", "go", emptyList(), null))
        assertEquals(listOf("busy"), SubagentList.current(messages, helpers).map { it.id })
    }

    @Test
    fun `whoever waits for the user comes first`() {
        val asked = helper("asked", SubagentState.NEEDS_INPUT)
        assertEquals(listOf("asked", "busy", "old", "fresh"), (helpers + asked).urgencyFirst().map { it.id })
    }
}

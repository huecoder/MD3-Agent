package dev.huecoder.md3agent.feature.chat

import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.conversation.StreamingDraft
import dev.huecoder.md3agent.data.chat.ChatTint
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.data.db.SubagentRow
import dev.huecoder.md3agent.subagents.LiveSubagent
import dev.huecoder.md3agent.ui.avatar.OrbMood
import dev.huecoder.md3agent.ui.text.UiText

enum class SubagentState { QUEUED, WORKING, NEEDS_INPUT, DONE, STOPPED, FAILED }

data class SubagentUi(
    val id: String,
    val callId: String?,
    val title: String,
    val tint: ChatTint,
    val state: SubagentState,
    val step: UiText? = null,
    val approval: ToolCallUi? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
) {
    val isLive: Boolean get() = state == SubagentState.QUEUED || state == SubagentState.WORKING || state == SubagentState.NEEDS_INPUT

    val mood: OrbMood
        get() = when (state) {
            SubagentState.WORKING -> OrbMood.WORKING
            SubagentState.DONE, SubagentState.STOPPED, SubagentState.FAILED -> OrbMood.SLEEPING
            SubagentState.QUEUED, SubagentState.NEEDS_INPUT -> OrbMood.RESTING
        }

    val durationMs: Long? get() = if (isLive || startedAt == null || finishedAt == null) null else (finishedAt - startedAt).takeIf { it >= 0 }
}

class SubagentLinks(
    val groups: Map<String, List<SubagentUi>>,
    val onOpenGroup: (String) -> Unit,
)

object SubagentList {
    fun build(rows: List<SubagentRow>, live: Map<String, LiveSubagent>, drafts: Map<String, StreamingDraft>, asked: Set<String>): List<SubagentUi> =
        rows.map { row ->
            val draft = drafts[row.id]
            val state = stateOf(row, live[row.id], draft, asked = row.id in asked)
            SubagentUi(
                id = row.id,
                callId = row.callId,
                title = row.title,
                tint = ChatTint.of(row.colorKey) ?: ChatTint.Default,
                state = state,
                step = if (state == SubagentState.WORKING) stepOf(draft) else null,
                approval = draft?.toolCalls?.firstOrNull { it.id == draft.awaitingCallId }?.toUi(ToolStatus.AWAITING_APPROVAL),
                startedAt = row.startedAt,
                finishedAt = row.finishedAt,
            )
        }

    fun groups(messages: List<ChatItem>, subagents: List<SubagentUi>): Map<String, List<SubagentUi>> {
        if (subagents.isEmpty()) return emptyMap()
        val byId = subagents.associateBy { it.id }
        val notices = messages.filterIsInstance<ChatItem.SubagentNotice>()
        val reported = notices.flatMapTo(HashSet()) { it.subagentIds }
        val byCall = subagents.filter { it.id !in reported && !it.isLive }.groupBy { it.callId }
        val replies = messages.filterIsInstance<ChatItem.Reply>().associate { reply -> reply.id to reply.callIds().flatMap { byCall[it].orEmpty() } }
        return (replies + notices.associate { notice -> notice.id to notice.subagentIds.mapNotNull(byId::get) }).filterValues { it.isNotEmpty() }
    }

    fun current(messages: List<ChatItem>, subagents: List<SubagentUi>): List<SubagentUi> {
        val replies = messages.drop(messages.indexOfLast { it is ChatItem.User } + 1).filterIsInstance<ChatItem.Reply>()
        val calls = replies.flatMapTo(HashSet()) { it.callIds() }
        val since = replies.firstOrNull()?.startedAt
        return subagents.filter { it.isLive || it.callId in calls || (since != null && it.finishedAt != null && it.finishedAt >= since) }
    }

    private fun stateOf(row: SubagentRow, live: LiveSubagent?, draft: StreamingDraft?, asked: Boolean): SubagentState = when {
        draft?.awaitingCallId != null || (asked && live != null) -> SubagentState.NEEDS_INPUT
        live?.queued == true -> SubagentState.QUEUED
        live != null || draft != null -> SubagentState.WORKING
        row.lastStatus == MessageStatus.ERROR -> SubagentState.FAILED
        row.lastStatus == MessageStatus.COMPLETE && !row.endedOnCalls -> SubagentState.DONE
        else -> SubagentState.STOPPED
    }

    private fun stepOf(draft: StreamingDraft?): UiText {
        val call = draft?.toolCalls?.lastOrNull { it.id in draft.runningCallIds } ?: draft?.toolCalls?.lastOrNull()
        return when {
            call != null -> call.toUi(ToolStatus.RUNNING).title()
            draft?.content?.isNotBlank() == true -> UiText.Resource(R.string.notification_live_writing)
            else -> UiText.Resource(R.string.chat_thinking)
        }
    }
}

fun List<SubagentUi>.urgencyFirst(): List<SubagentUi> = sortedBy { helper ->
    when {
        helper.state == SubagentState.NEEDS_INPUT -> 0
        helper.isLive -> 1
        else -> 2
    }
}

internal fun ChatItem.Reply.callIds(): Set<String> = parts.filterIsInstance<ReplyPart.Work>().flatMap { work -> work.calls.map { it.id } }.toSet()

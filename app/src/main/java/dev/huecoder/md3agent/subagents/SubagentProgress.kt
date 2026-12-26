package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.conversation.StreamingDraft
import dev.huecoder.md3agent.conversation.TurnAssembler
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.llm.ToolCall

object SubagentProgress {
    const val DEFAULT_STEPS = 8
    const val MAX_STEPS = 40
    private const val ARGUMENT_CHARS = 160
    private const val RESULT_CHARS = 300
    private const val TEXT_CHARS = 1_500
    private const val TASK_CHARS = 400
    private val WHITESPACE = Regex("""\s+""")

    fun line(id: String, title: String, live: LiveSubagent?, draft: StreamingDraft?, history: List<MessageEntity>, now: Long): String {
        val turn = turnOf(history)
        val calls = turn.count { it.role == MessageRole.TOOL }
        val started = history.lastOrNull { it.role == MessageRole.USER }?.createdAt
        val ended = if (live == null) turn.mapNotNull { it.finishedAt }.maxOrNull() else now
        val seconds = if (started == null || ended == null) null else "${((ended - started) / 1_000).coerceAtLeast(0)} s"
        return listOfNotNull("$id \"$title\": ${stateOf(live, draft, turn)}", seconds, "$calls tool calls", nowDoing(live, draft)?.let { "now: $it" }).joinToString(", ")
    }

    fun details(history: List<MessageEntity>, draft: StreamingDraft?, steps: Int): String {
        val turn = turnOf(history)
        val results = turn.filter { it.role == MessageRole.TOOL }.associateBy { it.toolCallId }
        val calls = turn.filter { it.role == MessageRole.ASSISTANT }.flatMap { TurnAssembler.decodeToolCalls(it.toolCallsJson) }
        val shown = calls.takeLast(steps)
        val said = draft?.content?.takeIf { it.isNotBlank() } ?: turn.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }?.content
        return buildString {
            append("Task: ").append(history.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty().brief(TASK_CHARS))
            if (calls.isNotEmpty()) append("\nSteps ").append(calls.size - shown.size + 1).append('-').append(calls.size).append(" of ").append(calls.size).append(':')
            shown.forEach { call -> append("\n- ").append(describe(call)).append(" -> ").append(results[call.id]?.content?.brief(RESULT_CHARS) ?: "still running") }
            said?.let { append("\nLast words: ").append(it.trim().take(TEXT_CHARS)) }
        }
    }

    private fun turnOf(history: List<MessageEntity>) = history.drop(history.indexOfLast { it.role == MessageRole.USER } + 1)

    private fun stateOf(live: LiveSubagent?, draft: StreamingDraft?, turn: List<MessageEntity>): String {
        val last = turn.lastOrNull { it.role == MessageRole.ASSISTANT }
        return when {
            draft?.awaitingCallId != null -> "waits for the user to approve an action"
            live?.queued == true -> "waits in the queue"
            live != null || draft != null -> "working"
            last?.status == MessageStatus.ERROR -> "failed"
            last?.status == MessageStatus.COMPLETE && last.toolCallsJson == null -> "done"
            else -> "stopped"
        }
    }

    private fun nowDoing(live: LiveSubagent?, draft: StreamingDraft?): String? {
        if (live == null || live.queued || draft == null) return null
        val call = draft.toolCalls.lastOrNull { it.id in draft.runningCallIds || it.id == draft.awaitingCallId }
        return when {
            call != null -> describe(call)
            draft.content.isNotBlank() -> "writing"
            else -> "thinking"
        }
    }

    private fun describe(call: ToolCall) = "${call.name} ${call.arguments.brief(ARGUMENT_CHARS)}"

    private fun String.brief(limit: Int): String = replace(WHITESPACE, " ").trim().let { if (it.length <= limit) it else it.take(limit) + "…" }
}

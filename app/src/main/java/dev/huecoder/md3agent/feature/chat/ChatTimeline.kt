package dev.huecoder.md3agent.feature.chat

import androidx.annotation.StringRes
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.conversation.ReplyErrors
import dev.huecoder.md3agent.conversation.StreamingDraft
import dev.huecoder.md3agent.conversation.TurnAssembler
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.chat.MessageVersions
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.llm.TokenUsage
import dev.huecoder.md3agent.llm.ToolCall
import dev.huecoder.md3agent.net.NetworkFailureKind
import dev.huecoder.md3agent.subagents.SubagentReport
import dev.huecoder.md3agent.tools.ChartSpec
import dev.huecoder.md3agent.tools.ReplyUi
import dev.huecoder.md3agent.tools.ShowChartTool
import dev.huecoder.md3agent.tools.ShowDiagramTool
import dev.huecoder.md3agent.tools.DiagramSpec
import dev.huecoder.md3agent.tools.ShowUiTool
import dev.huecoder.md3agent.ui.text.UiText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

enum class ToolStatus { AWAITING_APPROVAL, RUNNING, DONE, ERROR, DENIED, CANCELLED }

data class ToolCallUi(
    val id: String,
    val name: String,
    val arguments: JsonObject,
    val status: ToolStatus,
    val result: String?,
    val attachments: List<Attachment> = emptyList(),
)

sealed interface ChatItem {
    val id: String

    data class User(
        override val id: String,
        val content: String,
        val attachments: List<Attachment>,
        val versions: MessageVersions? = null,
    ) : ChatItem

    data class Compaction(override val id: String, val before: Int?, val after: Int?) : ChatItem

    data class SubagentNotice(override val id: String, val title: String, val subagentIds: List<String>, val attachments: List<Attachment> = emptyList()) : ChatItem

    data object LoadEarlier : ChatItem {
        override val id = "load-earlier"
    }

    data class Reply(
        override val id: String,
        val parts: List<ReplyPart>,
        val isActive: Boolean,
        val isWaiting: Boolean,
        val startedAt: Long,
        val finishedAt: Long?,
        val usage: TokenUsage?,
        val end: ReplyEnd?,
        val anchor: MessageEntity,
        val retry: RetryNotice? = null,
    ) : ChatItem
}

data class RetryNotice(val attempt: Int, val limit: Int, val resumesAt: Long, val reason: UiText)

sealed interface ReplyPart {
    data class Work(val steps: List<WorkStep>) : ReplyPart {
        val calls: List<ToolCallUi> get() = steps.filterIsInstance<WorkStep.Call>().map { it.call }
    }

    data class Text(val content: String, val isStreaming: Boolean, val isStopped: Boolean = false) : ReplyPart

    data class Media(val attachments: List<Attachment>) : ReplyPart

    data class Chart(val spec: ChartSpec) : ReplyPart

    data class Diagram(val spec: DiagramSpec) : ReplyPart

    data class Error(val text: UiText) : ReplyPart
}

sealed interface WorkStep {
    data class Thought(val text: String, val isStreaming: Boolean) : WorkStep

    data class Call(val call: ToolCallUi) : WorkStep
}

data class ReplyEnd(
    val ui: ReplyUi,
    val fullText: String,
    val isLatest: Boolean,
)

object ChatTimeline {
    private const val PAGE_TURNS = 20
    private val json = Json { ignoreUnknownKeys = true }

    fun itemFor(messageId: String, messages: List<MessageEntity>, items: List<ChatItem>): String? {
        val createdAt = messages.associate { it.id to it.createdAt }
        val target = createdAt[messageId] ?: return null
        return items.lastOrNull { item -> createdAt[item.id]?.let { it <= target } == true }?.id
    }

    fun build(messages: List<MessageEntity>, draft: StreamingDraft?, versions: Map<String, MessageVersions> = emptyMap(), cache: RoundCache = RoundCache()): List<ChatItem> {
        cache.startPass()
        val results = messages.filter { it.role == MessageRole.TOOL }.associateBy { it.toolCallId }
        val visible = messages.filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT || it.role == MessageRole.COMPACTION }
        val items = mutableListOf<ChatItem>()
        val pendingRounds = mutableListOf<MessageEntity>()

        fun flushReply(isLatest: Boolean) {
            if (pendingRounds.isEmpty()) return
            items += reply(pendingRounds.toList(), results, draft, isLatest, cache)
            pendingRounds.clear()
        }

        for (row in visible) {
            if (row.role == MessageRole.ASSISTANT) {
                pendingRounds += row
            } else if (row.role == MessageRole.COMPACTION) {
                flushReply(isLatest = false)
                items += ChatItem.Compaction(row.id, row.promptTokens, row.completionTokens)
            } else {
                flushReply(isLatest = false)
                val reporters = SubagentReport.idsIn(row.contextNote)
                val attachments = Attachment.decode(row.attachmentsJson)
                val earlier = items.lastOrNull() as? ChatItem.SubagentNotice
                when {
                    reporters.isEmpty() -> items += ChatItem.User(row.id, row.content, attachments, versions[row.id])
                    earlier == null -> items += ChatItem.SubagentNotice(row.id, row.content, reporters, attachments)
                    else -> items[items.lastIndex] = earlier.copy(subagentIds = (earlier.subagentIds + reporters).distinct(), attachments = earlier.attachments + attachments)
                }
            }
        }
        flushReply(isLatest = true)
        return items
    }

    fun paginate(items: List<ChatItem>, revealedPages: Int, focusId: String? = null): List<ChatItem> {
        val marker = items.indexOfLast { it is ChatItem.Compaction }
        if (marker <= 0) return items
        var start = marker
        repeat(revealedPages * PAGE_TURNS) {
            if (start > 0) start = items.subList(0, start).indexOfLast { it is ChatItem.User }.coerceAtLeast(0)
        }
        if (focusId != null && items.indexOfFirst { it.id == focusId } in 0 until start) start = 0
        return if (start == 0) items else listOf(ChatItem.LoadEarlier) + items.drop(start)
    }

    private fun reply(rounds: List<MessageEntity>, results: Map<String?, MessageEntity>, draft: StreamingDraft?, isLatest: Boolean, cache: RoundCache): ChatItem.Reply {
        val live = draft?.takeIf { d -> rounds.any { it.id == d.messageId } }
        val views = rounds.map { row ->
            if (live?.messageId == row.id) RoundView.of(row, live).settle(results, live) else cache.of(row, results) { RoundView.of(row, null).settle(results, null) }
        }
        val isActive = draft != null && isLatest
        val usages = rounds.mapNotNull { row ->
            if (row.promptTokens != null && row.completionTokens != null) TokenUsage(row.promptTokens, row.completionTokens, row.cachedTokens ?: 0) else null
        } + listOfNotNull(live?.usage)
        val parts = views.flatMap { it.parts }.mergeAdjacentWork()
        return ChatItem.Reply(
            id = rounds.first().id,
            parts = parts,
            isActive = isActive,
            isWaiting = isActive && parts.isEmpty(),
            startedAt = rounds.first().createdAt,
            finishedAt = if (isActive) null else rounds.last().finishedAt,
            usage = usages.reduceOrNull(TokenUsage::plus),
            end = if (isActive) null else replyEnd(rounds, views.flatMap { it.storedCalls }, isLatest),
            anchor = rounds.first(),
            retry = live?.retry?.let { RetryNotice(it.attempt, it.limit, it.resumesAt, errorText(it.error)) },
        )
    }

    class Round internal constructor(internal val parts: List<ReplyPart>, internal val storedCalls: List<ToolCall>)

    private class RoundView(val row: MessageEntity, val content: String, val reasoning: String, val calls: List<ToolCall>) {
        fun settle(results: Map<String?, MessageEntity>, live: StreamingDraft?): Round =
            Round(parts(results, live), if (live == null) calls else TurnAssembler.decodeToolCalls(row.toolCallsJson))

        private fun parts(results: Map<String?, MessageEntity>, live: StreamingDraft?): List<ReplyPart> = buildList {
            val isLive = live != null
            if (reasoning.isNotEmpty()) {
                add(ReplyPart.Work(listOf(WorkStep.Thought(reasoning, isStreaming = isLive && content.isBlank() && calls.isEmpty()))))
            }
            if (content.isNotBlank()) add(ReplyPart.Text(content, isStreaming = isLive, isStopped = row.status == MessageStatus.CANCELLED))
            val generated = Attachment.decode(row.attachmentsJson)
            if (generated.isNotEmpty()) add(ReplyPart.Media(generated))
            val shown = calls.filter { it.name != ShowUiTool.NAME }
            if (shown.isNotEmpty()) {
                val toolCalls = shown.map { it.toUi(results[it.id], live) }
                add(ReplyPart.Work(toolCalls.map(WorkStep::Call)))
                val sharedWithUser = toolCalls.flatMap { call -> call.attachments.filterNot { it.forModel } }
                if (sharedWithUser.isNotEmpty()) add(ReplyPart.Media(sharedWithUser))
                toolCalls.filter { it.name == ShowChartTool.NAME && it.status == ToolStatus.DONE }
                    .mapNotNull { ChartSpec.parse(it.arguments).getOrNull() }
                    .forEach { add(ReplyPart.Chart(it)) }
                toolCalls.filter { it.name == ShowDiagramTool.NAME && it.status == ToolStatus.DONE }
                    .mapNotNull { DiagramSpec.parse(it.arguments).getOrNull() }
                    .forEach { add(ReplyPart.Diagram(it)) }
            }
            when {
                isLive -> Unit
                row.status == MessageStatus.ERROR -> add(ReplyPart.Error(errorText(row.errorText)))
                row.status == MessageStatus.COMPLETE && content.isBlank() && calls.isEmpty() && generated.isEmpty() -> add(ReplyPart.Error(UiText.Resource(R.string.chat_error_empty_response)))
            }
        }

        companion object {
            fun of(row: MessageEntity, live: StreamingDraft?): RoundView {
                val draft = live?.takeIf { it.messageId == row.id }
                return RoundView(
                    row = row,
                    content = draft?.content ?: row.content,
                    reasoning = draft?.reasoning ?: row.reasoning.orEmpty(),
                    calls = draft?.toolCalls ?: TurnAssembler.decodeToolCalls(row.toolCallsJson),
                )
            }
        }
    }

    private fun errorText(stored: String?): UiText {
        val network = stored?.let(ReplyErrors::decodeNetwork)
        return when {
            network != null -> UiText.Resource(network.kind.message, listOf(network.detail))
            stored != null -> UiText.Raw(stored)
            else -> UiText.Resource(R.string.chat_error_unknown)
        }
    }

    @get:StringRes
    private val NetworkFailureKind.message: Int
        get() = when (this) {
            NetworkFailureKind.DROPPED -> R.string.chat_error_network_dropped
            NetworkFailureKind.UNREACHABLE -> R.string.chat_error_network_unreachable
            NetworkFailureKind.STALLED -> R.string.chat_error_network_stalled
            NetworkFailureKind.INSECURE -> R.string.chat_error_network_insecure
        }

    private fun List<ReplyPart>.mergeAdjacentWork(): List<ReplyPart> = fold(mutableListOf()) { merged, part ->
        val previous = merged.lastOrNull()
        if (part is ReplyPart.Work && previous is ReplyPart.Work) {
            merged[merged.lastIndex] = ReplyPart.Work(previous.steps + part.steps)
        } else {
            merged += part
        }
        merged
    }

    private fun ToolCall.toUi(result: MessageEntity?, live: StreamingDraft?): ToolCallUi {
        val status = when {
            result != null -> when (result.status) {
                MessageStatus.ERROR -> ToolStatus.ERROR
                MessageStatus.CANCELLED -> ToolStatus.DENIED
                else -> ToolStatus.DONE
            }
            live?.awaitingCallId == id -> ToolStatus.AWAITING_APPROVAL
            live != null -> ToolStatus.RUNNING
            else -> ToolStatus.CANCELLED
        }
        return ToolCallUi(id, name, parseArguments(arguments), status, result?.content, Attachment.decode(result?.attachmentsJson))
    }

    private fun replyEnd(rows: List<MessageEntity>, calls: List<ToolCall>, isLatest: Boolean): ReplyEnd {
        val ui = calls.lastOrNull { it.name == ShowUiTool.NAME }?.let { ReplyUi.parse(it.arguments) } ?: ReplyUi(emptyList(), emptyList())
        return ReplyEnd(
            ui = ui,
            fullText = rows.joinToString("\n\n") { it.content }.trim(),
            isLatest = isLatest,
        )
    }

    internal fun parseArguments(raw: String): JsonObject =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrDefault(JsonObject(emptyMap()))
}

fun ToolCall.toUi(status: ToolStatus): ToolCallUi =
    ToolCallUi(id, name, ChatTimeline.parseArguments(arguments), status, result = null)

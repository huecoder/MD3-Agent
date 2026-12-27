package dev.huecoder.md3agent.conversation

import dev.huecoder.md3agent.ui.text.QuoteMarks
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.attachments.AttachmentContent
import dev.huecoder.md3agent.data.attachments.ByteSize
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.llm.ChatTurn
import dev.huecoder.md3agent.llm.ReasoningTrace
import dev.huecoder.md3agent.llm.ToolCall
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

object TurnAssembler {
    private val json = Json { ignoreUnknownKeys = true }
    private val toolCallList = ListSerializer(ToolCall.serializer())

    fun decodeToolCalls(raw: String?): List<ToolCall> =
        raw?.let { runCatching { json.decodeFromString(toolCallList, it) }.getOrNull() }.orEmpty()

    fun encodeToolCalls(calls: List<ToolCall>): String? = calls.takeIf { it.isNotEmpty() }?.let { json.encodeToString(toolCallList, it) }

    fun encodeTrace(trace: ReasoningTrace): String = json.encodeToString(ReasoningTrace.serializer(), trace)

    fun decodeTrace(raw: String?): ReasoningTrace? =
        raw?.let { runCatching { json.decodeFromString(ReasoningTrace.serializer(), it) }.getOrNull() }

    fun assemble(
        systemPrompt: String,
        stored: List<MessageEntity>,
        attachments: Map<String, AttachmentContent>,
        continuing: String = "",
    ): List<ChatTurn> {
        val history = inCallOrder(stored)
        val answeredCallIds = history.filter { it.role == MessageRole.TOOL }.mapNotNullTo(HashSet()) { it.toolCallId }
        val keptCallIds = HashSet<String>()
        val turns = mutableListOf(ChatTurn(ChatTurn.Role.SYSTEM, systemPrompt))
        val toolImages = mutableListOf<String>()

        fun flushToolImages() {
            if (toolImages.isEmpty()) return
            turns += ChatTurn(ChatTurn.Role.USER, TOOL_IMAGES_NOTE, imageUrls = toolImages.toList())
            toolImages.clear()
        }

        for (message in history) {
            if (message.role != MessageRole.TOOL) flushToolImages()
            when (message.role) {
                MessageRole.USER -> if (message.status != MessageStatus.ERROR) {
                    turns += userTurn(message, Attachment.decode(message.attachmentsJson).mapNotNull { attachments[it.id] })
                }
                MessageRole.ASSISTANT -> {
                    val calls = decodeToolCalls(message.toolCallsJson).filter { it.id in answeredCallIds }
                    keptCallIds += calls.map { it.id }
                    val text = if (message.status == MessageStatus.ERROR) "" else message.content
                    val trace = decodeTrace(message.reasoningTraceJson).takeIf { calls.isNotEmpty() }
                    if (text.isNotBlank() || calls.isNotEmpty()) turns += ChatTurn(ChatTurn.Role.ASSISTANT, text, toolCalls = calls, reasoning = trace)
                }
                MessageRole.TOOL -> if (message.toolCallId in keptCallIds) {
                    turns += ChatTurn(ChatTurn.Role.TOOL, message.content, toolCallId = message.toolCallId)
                    toolImages += Attachment.decode(message.attachmentsJson)
                        .mapNotNull { attachments[it.id] as? AttachmentContent.Image }
                        .map { it.dataUrl }
                }
                MessageRole.SYSTEM, MessageRole.COMPACTION -> Unit
            }
        }
        flushToolImages()
        if (continuing.isNotBlank()) {
            turns += ChatTurn(ChatTurn.Role.ASSISTANT, continuing)
            turns += ChatTurn(ChatTurn.Role.USER, CONTINUE_PROMPT)
        }
        return markCacheBreakpoints(turns)
    }

    private fun inCallOrder(history: List<MessageEntity>): List<MessageEntity> {
        val ordered = ArrayList<MessageEntity>(history.size)
        var index = 0
        while (index < history.size) {
            val message = history[index++]
            ordered += message
            if (message.role != MessageRole.ASSISTANT || message.toolCallsJson == null) continue
            val results = history.subList(index, history.size).takeWhile { it.role == MessageRole.TOOL }
            val order = decodeToolCalls(message.toolCallsJson).map { it.id }
            ordered += results.sortedBy { order.indexOf(it.toolCallId) }
            index += results.size
        }
        return ordered
    }

    private fun markCacheBreakpoints(turns: List<ChatTurn>): List<ChatTurn> {
        val endOfLastRequest = turns.indexOfLast { it.role == ChatTurn.Role.ASSISTANT } - 1
        val marked = setOf(0, endOfLastRequest, turns.lastIndex)
        return turns.mapIndexed { index, turn -> if (index in marked) turn.copy(cacheBreakpoint = true) else turn }
    }

    private fun userTurn(message: MessageEntity, contents: List<AttachmentContent>): ChatTurn {
        val text = buildString {
            append(QuoteMarks.expand(message.content))
            contents.forEach { content ->
                when (content) {
                    is AttachmentContent.Text -> {
                        if (isNotEmpty()) append("\n\n")
                        append("File \"").append(content.name).append("\":\n```\n").append(content.text.trimEnd()).append("\n```")
                    }
                    is AttachmentContent.Stored -> {
                        if (isNotEmpty()) append("\n\n")
                        append("File \"").append(content.name).append("\" (").append(content.mimeType).append(", ")
                            .append(ByteSize.describe(content.sizeBytes)).append(") is saved on the device at ").append(content.path)
                            .append(". Use the file tools to work with it.")
                    }
                    is AttachmentContent.Image -> Unit
                }
            }
            message.contextNote?.let { note ->
                if (isNotEmpty()) append("\n\n")
                append(CONTEXT_OPEN).append(note).append(CONTEXT_CLOSE)
            }
        }
        return ChatTurn(
            role = ChatTurn.Role.USER,
            content = text,
            imageUrls = contents.filterIsInstance<AttachmentContent.Image>().map { it.dataUrl },
        )
    }

    private const val TOOL_IMAGES_NOTE = "Images returned by the tool calls above."
    private const val CONTINUE_PROMPT = "Your last message was cut off by an error. Continue it from exactly where it stopped, without repeating or summarizing what you already wrote."
    private const val CONTEXT_OPEN = "<context>"
    private const val CONTEXT_CLOSE = "</context>"
}

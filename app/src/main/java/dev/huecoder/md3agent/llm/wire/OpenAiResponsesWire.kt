package dev.huecoder.md3agent.llm.wire

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.ChatTurn
import dev.huecoder.md3agent.llm.CompletionEvent
import dev.huecoder.md3agent.llm.ProviderEndpoint
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.ReasoningBlock
import dev.huecoder.md3agent.llm.ReasoningTrace
import dev.huecoder.md3agent.llm.TokenUsage
import dev.huecoder.md3agent.llm.isOfficialOpenAi
import dev.huecoder.md3agent.llm.isOpenRouter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object OpenAiResponsesWire : ChatWire {
    private const val RESPONSES_PATH = "responses"
    private const val ENCRYPTED_REASONING = "reasoning.encrypted_content"
    private const val SESSION_HEADER = "session-id"
    private const val SUMMARY_AUTO = "auto"
    private const val IMAGE_GENERATION = "image_generation"
    private const val INSTRUCTIONS_SEPARATOR = "\n\n"
    private const val SUMMARY_PARAGRAPH_BREAK = "\n\n"
    private const val FINISH_TOOL_CALLS = "tool_calls"
    private const val FINISH_LENGTH = "length"
    private const val FINISH_STOP = "stop"

    override fun request(endpoint: ProviderEndpoint, chat: ChatRequest): Request = endpoint
        .authorizedRequest(RESPONSES_PATH)
        .header("Accept", "text/event-stream")
        .apply { chat.options.sessionId?.takeIf { endpoint.provider.chatGptAuth != null }?.let { header(SESSION_HEADER, it) } }
        .post(body(chat, endpoint.provider).toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()

    override fun newStream(): ChatStream = ResponsesStream()

    private fun body(chat: ChatRequest, provider: ProviderProfile): JsonObject = buildJsonObject {
        val effort = chat.options.reasoningEffort
        put("model", chat.model)
        put("stream", true)
        put("store", false)
        val instructions = chat.turns.filter { it.role == ChatTurn.Role.SYSTEM }.joinToString(INSTRUCTIONS_SEPARATOR) { it.content }
        val cachesInput = provider.isOfficialOpenAi
        if (instructions.isNotBlank() && !cachesInput) put("instructions", instructions)
        chat.options.sessionId?.let { session ->
            if (provider.chatGptAuth != null) put("prompt_cache_key", session)
            if (provider.isOpenRouter) put("session_id", session)
        }
        putJsonArray("input") {
            if (instructions.isNotBlank() && cachesInput) add(developerMessage(instructions))
            chat.replayableTurns(ApiFormat.OPENAI_RESPONSES).filter { it.role != ChatTurn.Role.SYSTEM }.forEach { turn ->
                inputItems(turn, turn.reasoning).forEach { add(it) }
            }
        }
        if (chat.tools.isNotEmpty() || chat.options.nativeImageTool) {
            put("tool_choice", "auto")
            putJsonArray("tools") {
                if (chat.options.nativeImageTool) addJsonObject { put("type", IMAGE_GENERATION) }
                chat.tools.forEach { tool ->
                    addJsonObject {
                        put("type", "function")
                        put("name", tool.name)
                        put("description", tool.description)
                        put("parameters", tool.parameters)
                        put("strict", false)
                    }
                }
            }
        }
        if (effort != null) {
            putJsonObject("reasoning") {
                put("effort", effort.wireName)
                put("summary", SUMMARY_AUTO)
            }
            putJsonArray("include") { add(ENCRYPTED_REASONING) }
        }
    }

    private fun inputItems(turn: ChatTurn, trace: ReasoningTrace?): List<JsonObject> = when (turn.role) {
        ChatTurn.Role.TOOL -> listOf(
            buildJsonObject {
                put("type", "function_call_output")
                put("call_id", turn.toolCallId.orEmpty())
                put("output", turn.content)
            },
        )
        ChatTurn.Role.USER -> listOf(userMessage(turn))
        ChatTurn.Role.ASSISTANT -> assistantItems(turn, trace)
        ChatTurn.Role.SYSTEM -> emptyList()
    }

    private fun developerMessage(text: String): JsonObject = buildJsonObject {
        put("type", "message")
        put("role", "developer")
        putJsonArray("content") {
            addJsonObject {
                put("type", "input_text")
                put("text", text)
            }
        }
    }

    private fun userMessage(turn: ChatTurn): JsonObject = buildJsonObject {
        put("type", "message")
        put("role", "user")
        putJsonArray("content") {
            if (turn.content.isNotEmpty()) {
                addJsonObject {
                    put("type", "input_text")
                    put("text", turn.content)
                }
            }
            turn.imageUrls.forEach { url ->
                addJsonObject {
                    put("type", "input_image")
                    put("image_url", url)
                }
            }
        }
    }

    private fun assistantItems(turn: ChatTurn, trace: ReasoningTrace?): List<JsonObject> {
        val items = mutableListOf<JsonObject>()
        trace?.let { items += it.leading() }
        if (turn.content.isNotEmpty()) {
            items += buildJsonObject {
                put("type", "message")
                put("role", "assistant")
                putJsonArray("content") {
                    addJsonObject {
                        put("type", "output_text")
                        put("text", turn.content)
                    }
                }
            }
        }
        turn.toolCalls.forEach { call ->
            trace?.let { items += it.before(call.id) }
            items += buildJsonObject {
                put("type", "function_call")
                put("call_id", call.id)
                put("name", call.name)
                put("arguments", call.arguments)
            }
        }
        return items
    }

    private class ResponsesStream : ChatStream {
        private var bodyStarted = false
        private var sawToolCall = false
        private val lateReasoning = mutableListOf<JsonObject>()
        private val streamedArguments = mutableSetOf<Int>()

        override fun events(chunk: JsonObject): List<CompletionEvent> = when (chunk.text("type")) {
            "response.output_text.delta" -> textDelta(chunk)
            "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                listOfNotNull(chunk.text("delta")?.takeIf { it.isNotEmpty() }?.let(CompletionEvent::ReasoningDelta))
            "response.reasoning_summary_part.added" ->
                if ((chunk.int("summary_index") ?: 0) > 0) listOf(CompletionEvent.ReasoningDelta(SUMMARY_PARAGRAPH_BREAK)) else emptyList()
            "response.output_item.added" -> itemAdded(chunk)
            "response.function_call_arguments.delta" -> argumentsDelta(chunk)
            "response.output_item.done" -> itemDone(chunk)
            "response.completed" -> completed(chunk, incomplete = false)
            "response.incomplete" -> completed(chunk, incomplete = true)
            "response.failed" -> throw failure(chunk.obj("response")?.obj("error")?.text("message"))
            "error" -> throw failure(chunk.text("message") ?: chunk.obj("error")?.text("message"))
            else -> emptyList()
        }

        private fun failure(message: String?) = ProviderException.Http(code = 0, message = message ?: "The model reported an error")

        private fun textDelta(chunk: JsonObject): List<CompletionEvent> {
            bodyStarted = true
            return listOfNotNull(chunk.text("delta")?.takeIf { it.isNotEmpty() }?.let(CompletionEvent::ContentDelta))
        }

        private fun itemAdded(chunk: JsonObject): List<CompletionEvent> {
            val item = chunk.obj("item") ?: return emptyList()
            if (item.text("type") != FUNCTION_CALL) return emptyList()
            bodyStarted = true
            sawToolCall = true
            val callId = item.text("call_id")
            val anchored = lateReasoning.map { CompletionEvent.ReasoningBlockDone(ReasoningBlock(it, anchor = callId)) }
            lateReasoning.clear()
            return anchored + CompletionEvent.ToolCallDelta(chunk.int("output_index") ?: 0, callId, item.text("name"), arguments = null)
        }

        private fun argumentsDelta(chunk: JsonObject): List<CompletionEvent> {
            val index = chunk.int("output_index") ?: 0
            val delta = chunk.text("delta") ?: return emptyList()
            streamedArguments += index
            return listOf(CompletionEvent.ToolCallDelta(index, id = null, name = null, arguments = delta))
        }

        private fun itemDone(chunk: JsonObject): List<CompletionEvent> {
            val item = chunk.obj("item") ?: return emptyList()
            val index = chunk.int("output_index") ?: 0
            return when (item.text("type")) {
                REASONING -> reasoningDone(item)
                IMAGE_GENERATION_CALL -> listOfNotNull(item.text("result")?.takeIf { it.isNotEmpty() }?.let { CompletionEvent.ImageOutput(InlineData.url(GENERATED_MIME_TYPE, it)) })
                FUNCTION_CALL -> {
                    val arguments = item.text("arguments")?.takeIf { it.isNotEmpty() && index !in streamedArguments }
                    listOfNotNull(arguments?.let { CompletionEvent.ToolCallDelta(index, id = null, name = null, arguments = it) })
                }
                else -> emptyList()
            }
        }

        private fun reasoningDone(item: JsonObject): List<CompletionEvent> {
            if (item.text("encrypted_content").isNullOrEmpty()) return emptyList()
            val replayable = JsonObject(item.filterKeys { it != "id" })
            if (bodyStarted) {
                lateReasoning += replayable
                return emptyList()
            }
            return listOf(CompletionEvent.ReasoningBlockDone(ReasoningBlock(replayable)))
        }

        private fun completed(chunk: JsonObject, incomplete: Boolean): List<CompletionEvent> {
            val response = chunk.obj("response")
            val reason = when {
                sawToolCall -> FINISH_TOOL_CALLS
                incomplete -> FINISH_LENGTH
                else -> FINISH_STOP
            }
            return listOfNotNull(response?.obj("usage")?.let(::usageOf), CompletionEvent.Finished(reason))
        }

        private fun usageOf(usage: JsonObject): CompletionEvent.Usage? {
            val input = usage.int("input_tokens") ?: return null
            val output = usage.int("output_tokens") ?: return null
            val cached = usage.obj("input_tokens_details")?.int("cached_tokens") ?: 0
            return CompletionEvent.Usage(TokenUsage(input, output, cached))
        }

        private companion object {
            const val FUNCTION_CALL = "function_call"
            const val REASONING = "reasoning"
            const val IMAGE_GENERATION_CALL = "image_generation_call"
            const val GENERATED_MIME_TYPE = "image/png"
        }
    }
}

package dev.huecoder.md3agent.llm.wire

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.llm.ChatTurn
import dev.huecoder.md3agent.llm.CompletionEvent
import dev.huecoder.md3agent.llm.CompletionOptions
import dev.huecoder.md3agent.llm.ProviderEndpoint
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.llm.promptFingerprint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request

data class ChatRequest(
    val model: String,
    val turns: List<ChatTurn>,
    val tools: List<ToolSpec>,
    val options: CompletionOptions,
)

internal fun ChatRequest.replayableTurns(format: ApiFormat): List<ChatTurn> {
    val fingerprint = promptFingerprint(turns, tools)
    return turns.map { turn -> if (turn.reasoning?.matches(format, model, fingerprint) == false) turn.copy(reasoning = null) else turn }
}

internal fun cacheControl(longLived: Boolean = false): JsonObject = buildJsonObject {
    put("type", "ephemeral")
    if (longLived) put("ttl", "1h")
}

interface ChatWire {
    fun request(endpoint: ProviderEndpoint, chat: ChatRequest): Request

    fun newStream(): ChatStream

    companion object {
        fun of(format: ApiFormat): ChatWire = when (format) {
            ApiFormat.OPENAI -> OpenAiChatWire
            ApiFormat.OPENAI_RESPONSES -> OpenAiResponsesWire
            ApiFormat.ANTHROPIC -> AnthropicChatWire
            ApiFormat.GEMINI -> GeminiChatWire
            ApiFormat.ELEVENLABS -> throw ProviderException.InvalidConfiguration("ElevenLabs has no chat API")
            ApiFormat.DEEPSEEK -> throw ProviderException.InvalidConfiguration("DeepSeek only provides speech here; add its chat API as an OpenAI compatible provider")
        }
    }
}

fun interface ChatStream {
    fun events(chunk: JsonObject): List<CompletionEvent>
}

data class InlineData(val mimeType: String, val base64: String) {
    companion object {
        private const val PREFIX = "data:"
        private const val BASE64_MARKER = ";base64,"

        fun parse(url: String): InlineData? {
            if (!url.startsWith(PREFIX)) return null
            val marker = url.indexOf(BASE64_MARKER).takeIf { it > 0 } ?: return null
            return InlineData(url.substring(PREFIX.length, marker), url.substring(marker + BASE64_MARKER.length))
        }

        fun url(mimeType: String, base64: String) = "$PREFIX$mimeType$BASE64_MARKER$base64"
    }
}

internal val wireJson = Json { ignoreUnknownKeys = true }

internal val JSON_MEDIA_TYPE = "application/json".toMediaType()

internal fun argumentsObject(arguments: String): JsonObject =
    runCatching { wireJson.parseToJsonElement(arguments) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

internal fun JsonObject.obj(name: String) = this[name] as? JsonObject

internal fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.flag(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull == "true"

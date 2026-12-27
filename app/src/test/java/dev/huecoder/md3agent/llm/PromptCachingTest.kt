package dev.huecoder.md3agent.llm

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.ChatGptAuth
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.wire.ChatRequest
import dev.huecoder.md3agent.llm.wire.ChatWire
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PromptCachingTest {
    private val turns = listOf(
        ChatTurn(ChatTurn.Role.SYSTEM, "sys", cacheBreakpoint = true),
        ChatTurn(ChatTurn.Role.USER, "hi", cacheBreakpoint = true),
    )
    private val options = CompletionOptions(explicitCaching = true, sessionId = "chat-1", longLivedPrompt = true)

    private fun request(format: ApiFormat, url: String, model: String, auth: ChatGptAuth? = null, turns: List<ChatTurn> = this.turns): Request =
        ChatWire.of(format).request(
            ProviderEndpoint(ProviderProfile("p", "Test", url, apiKey = "k", format = format, chatGptAuth = auth)),
            ChatRequest(model, turns, emptyList(), options),
        )

    private fun Request.json(): JsonObject = Json.parseToJsonElement(Buffer().also { body!!.writeTo(it) }.readUtf8()).jsonObject

    private fun JsonObject.string(name: String) = get(name)?.jsonPrimitive?.content

    @Test
    fun `openai gets the prompt as the first input message where it can be cached`() {
        val official = request(ApiFormat.OPENAI_RESPONSES, "https://api.openai.com/v1", "gpt-6.2-sol").json()
        assertNull(official["instructions"])
        assertEquals(listOf("developer", "user"), official["input"]!!.jsonArray.map { it.jsonObject.string("role") })
        assertNull(official["prompt_cache_key"])

        val other = request(ApiFormat.OPENAI_RESPONSES, "https://example.test/v1", "gpt-6.2-sol").json()
        assertEquals("sys", other.string("instructions"))
        assertEquals(listOf("user"), other["input"]!!.jsonArray.map { it.jsonObject.string("role") })
        assertNull(other["session_id"])
    }

    @Test
    fun `chatgpt accounts keep one session for the whole chat`() {
        val auth = ChatGptAuth("access", "refresh", expiresAtMillis = Long.MAX_VALUE, accountId = "acc")
        val request = request(ApiFormat.OPENAI_RESPONSES, "https://chatgpt.com/backend-api/codex", "gpt-6.2-sol", auth)

        assertEquals("chat-1", request.header("session-id"))
        assertEquals("chat-1", request.json().string("prompt_cache_key"))
    }

    @Test
    fun `only openrouter gets a session id in chat completions`() {
        assertEquals("chat-1", request(ApiFormat.OPENAI, "https://openrouter.ai/api/v1", "anthropic/claude-opus-5.6").json().string("session_id"))
        assertNull(request(ApiFormat.OPENAI, "https://example.test/v1", "claude-opus-5-6").json()["session_id"])
    }

    @Test
    fun `the prompt is cached for an hour and the messages for the default time`() {
        val native = request(ApiFormat.ANTHROPIC, "https://api.anthropic.com/v1", "claude-opus-5-6").json()
        assertEquals("1h", native["system"]!!.jsonArray[0].jsonObject["cache_control"]!!.jsonObject.string("ttl"))
        val message = native["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray[0].jsonObject
        assertEquals("ephemeral", message["cache_control"]!!.jsonObject.string("type"))
        assertNull(message["cache_control"]!!.jsonObject["ttl"])

        val routed = request(ApiFormat.OPENAI, "https://openrouter.ai/api/v1", "anthropic/claude-opus-5.6").json()["messages"]!!.jsonArray
        val markers = routed.map { it.jsonObject["content"]!!.jsonArray[0].jsonObject["cache_control"]!!.jsonObject.string("ttl") }
        assertEquals(listOf("1h", null), markers)

        val proxy = request(ApiFormat.ANTHROPIC, "https://example.test/v1", "claude-opus-5-6").json()
        assertNull(proxy["system"]!!.jsonArray[0].jsonObject["cache_control"]!!.jsonObject["ttl"])
    }

    @Test
    fun `a trace from an older prompt is left out without touching the newer ones`() {
        val current = promptFingerprint(turns, emptyList())
        fun round(id: String, prompt: String) = listOf(
            ChatTurn(
                ChatTurn.Role.ASSISTANT,
                "",
                toolCalls = listOf(ToolCall(id, "t", "{}")),
                reasoning = ReasoningTrace(
                    ApiFormat.ANTHROPIC,
                    "claude-opus-5-6",
                    prompt,
                    listOf(ReasoningBlock(Json.parseToJsonElement("""{"type":"thinking","thinking":"","signature":"$id"}""").jsonObject)),
                ),
            ),
            ChatTurn(ChatTurn.Role.TOOL, "ok", toolCallId = id),
        )
        val body = request(ApiFormat.ANTHROPIC, "https://api.anthropic.com/v1", "claude-opus-5-6", turns = turns + round("old", "earlier") + round("new", current)).json()

        val kinds = body["messages"]!!.jsonArray.map { it.jsonObject }.filter { it.string("role") == "assistant" }
            .map { message -> message["content"]!!.jsonArray.map { it.jsonObject.string("type") } }
        assertEquals(listOf(listOf("tool_use"), listOf("thinking", "tool_use")), kinds)
    }
}

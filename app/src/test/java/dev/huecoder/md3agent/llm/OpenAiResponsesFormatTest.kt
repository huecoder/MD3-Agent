package dev.huecoder.md3agent.llm

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.ChatGptAuth
import dev.huecoder.md3agent.data.settings.NetworkSettings
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.models.ReasoningEffort
import dev.huecoder.md3agent.net.HttpClientProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiResponsesFormatTest {
    private val server = MockWebServer()
    private lateinit var client: ChatCompletionClient

    @Before
    fun setUp() {
        server.start()
        client = ChatCompletionClient(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))
    }

    @After
    fun tearDown() = server.close()

    private fun provider(auth: ChatGptAuth? = null) = ProviderProfile(
        id = "p",
        name = "Test",
        baseUrl = server.url("/v1").toString(),
        apiKey = "key-1",
        format = ApiFormat.OPENAI_RESPONSES,
        chatGptAuth = auth,
    )

    private fun sse(vararg events: String) = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(events.joinToString("") { "data: $it\n\n" })
        .build()

    private val tool = ToolSpec("read_screen", "Читает экран", Json.parseToJsonElement("""{"type":"object","properties":{}}""").jsonObject)

    private val history = listOf(
        ChatTurn(ChatTurn.Role.SYSTEM, "sys"),
        ChatTurn(ChatTurn.Role.USER, "что тут?", imageUrls = listOf("data:image/jpeg;base64,AAA")),
        ChatTurn(ChatTurn.Role.ASSISTANT, "смотрю", toolCalls = listOf(ToolCall("c1", "read_screen", """{"full":true}"""))),
        ChatTurn(ChatTurn.Role.TOOL, "текст экрана", toolCallId = "c1"),
    )

    @Test
    fun `request goes to responses with typed input items and stateless flags`() = runTest {
        server.enqueue(sse("""{"type":"response.completed","response":{}}"""))

        client.stream(provider(), "gpt-x", history, listOf(tool), CompletionOptions(reasoningEffort = ReasoningEffort.MEDIUM)).toList()

        val request = server.takeRequest()
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("/v1/responses", request.url.encodedPath)
        assertEquals("Bearer key-1", request.headers["Authorization"])
        assertEquals("sys", body["instructions"]!!.jsonPrimitive.content)
        assertEquals("false", body["store"]!!.jsonPrimitive.content)
        assertEquals("medium", body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertEquals("reasoning.encrypted_content", body["include"]!!.jsonArray.single().jsonPrimitive.content)
        val types = body["input"]!!.jsonArray.map { it.jsonObject["type"]!!.jsonPrimitive.content }
        assertEquals(listOf("message", "message", "function_call", "function_call_output"), types)
        val userParts = body["input"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray.map { it.jsonObject["type"]!!.jsonPrimitive.content }
        assertEquals(listOf("input_text", "input_image"), userParts)
        val tools = body["tools"]!!.jsonArray.single().jsonObject
        assertEquals("read_screen", tools["name"]!!.jsonPrimitive.content)
        assertEquals("false", tools["strict"]!!.jsonPrimitive.content)
    }

    @Test
    fun `chatgpt sign in sends account headers instead of the api key`() = runTest {
        val auth = ChatGptAuth("access-1", "refresh-1", expiresAtMillis = Long.MAX_VALUE, accountId = "acc-1")
        server.enqueue(sse("""{"type":"response.completed","response":{}}"""))

        client.stream(provider(auth), "gpt-x", history).toList()

        val request = server.takeRequest()
        assertEquals("Bearer access-1", request.headers["Authorization"])
        assertEquals("acc-1", request.headers["chatgpt-account-id"])
        assertEquals("md3_agent", request.headers["originator"])
    }

    @Test
    fun `stream maps text reasoning tool calls and usage`() = runTest {
        server.enqueue(
            sse(
                """{"type":"response.reasoning_summary_text.delta","delta":"думаю"}""",
                """{"type":"response.output_item.done","output_index":0,"item":{"type":"reasoning","id":"rs_1","summary":[],"encrypted_content":"ENC"}}""",
                """{"type":"response.output_text.delta","delta":"Привет"}""",
                """{"type":"response.output_item.added","output_index":1,"item":{"type":"function_call","call_id":"c9","name":"read_screen","arguments":""}}""",
                """{"type":"response.function_call_arguments.delta","output_index":1,"delta":"{\"a\":"}""",
                """{"type":"response.function_call_arguments.delta","output_index":1,"delta":"1}"}""",
                """{"type":"response.output_item.done","output_index":1,"item":{"type":"function_call","call_id":"c9","name":"read_screen","arguments":"{\"a\":1}"}}""",
                """{"type":"response.completed","response":{"usage":{"input_tokens":10,"output_tokens":4,"input_tokens_details":{"cached_tokens":3}}}}""",
            ),
        )

        val events = client.stream(provider(), "gpt-x", history).toList()

        assertEquals("думаю", events.filterIsInstance<CompletionEvent.ReasoningDelta>().single().text)
        assertEquals("Привет", events.filterIsInstance<CompletionEvent.ContentDelta>().single().text)
        val block = events.filterIsInstance<CompletionEvent.ReasoningBlockDone>().single().block
        assertNull(block.anchor)
        assertFalse(block.json.containsKey("id"))
        assertEquals("ENC", block.json["encrypted_content"]!!.jsonPrimitive.content)
        val calls = events.filterIsInstance<CompletionEvent.ToolCallDelta>()
        assertEquals("c9", calls.first().id)
        assertEquals("""{"a":1}""", calls.mapNotNull { it.arguments }.joinToString(""))
        assertEquals(TokenUsage(10, 4, 3), events.filterIsInstance<CompletionEvent.Usage>().single().usage)
        assertEquals("tool_calls", events.filterIsInstance<CompletionEvent.Finished>().single().reason)
    }

    @Test
    fun `failed response surfaces the model error`() = runTest {
        server.enqueue(sse("""{"type":"response.failed","response":{"error":{"message":"model not found"}}}"""))

        val failure = runCatching { client.stream(provider(), "gpt-x", history).toList() }.exceptionOrNull()

        assertTrue(failure is ProviderException.Http)
        assertEquals("model not found", failure?.message)
    }
}

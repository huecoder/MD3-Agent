package dev.huecoder.md3agent.data.models

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.NetworkSettings
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.ModelCatalogClient
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.net.HttpClientProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

class OpenRouterTest {
    private val server = MockWebServer()
    private lateinit var catalog: ModelCatalog

    @Before
    fun setUp() {
        server.start()
        val client = ModelCatalogClient(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))
        catalog = ModelCatalog(client, Files.createTempDirectory("catalog").toFile())
    }

    @After
    fun tearDown() = server.close()

    private fun provider() = ProviderProfile(
        id = "or",
        name = "OpenRouter",
        baseUrl = server.url("/api/v1").toString(),
        apiKey = "key-1",
        format = ApiFormat.OPENAI,
    )

    private fun modelsResponse() = MockResponse.Builder()
        .addHeader("Content-Type", "application/json")
        .body(
            """
            {"data":[
              {"id":"paid/model","pricing":{"prompt":"0.001","completion":"0.002"},"context_length":1000,"supported_parameters":["tools"]},
              {"id":"free/no-tools","pricing":{"prompt":"0","completion":"0"},"context_length":2000},
              {"id":"free/with-tools","pricing":{"prompt":"0","completion":"0"},"context_length":5000,"supported_parameters":["tools"]},
              {"id":"free/small-tools","pricing":{"prompt":"0","completion":"0"},"context_length":100,"supported_parameters":["tools"]}
            ]}
            """.trimIndent(),
        )
        .build()

    @Test
    fun `openrouterfree resolves to a free model that supports tools`() = runTest {
        server.enqueue(modelsResponse())

        val resolved = catalog.resolveModelId(provider(), OPENROUTER_FREE_MODEL)

        assertEquals("free/with-tools", resolved)
    }

    @Test
    fun `a concrete model id is left untouched`() = runTest {
        assertEquals("paid/model", catalog.resolveModelId(provider(), "paid/model"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `when no free model is listed the request fails with a clear message`() = runTest {
        repeat(2) {
            server.enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Type", "application/json")
                    .body("""{"data":[{"id":"paid/model","pricing":{"prompt":"1","completion":"2"}}]}""")
                    .build(),
            )
        }

        val error = runCatching { catalog.resolveModelId(provider(), OPENROUTER_FREE_MODEL) }.exceptionOrNull()

        assertTrue(error is ProviderException.InvalidConfiguration)
        assertTrue(error!!.message!!.contains("No free OpenRouter model"))
    }

    @Test
    fun `free models are ordered by tool support then context`() = runTest {
        server.enqueue(modelsResponse())
        catalog.refresh(provider())

        assertEquals("free/with-tools", catalog.freeModels(provider().id).bestFreeModel()?.id)
    }

    @Test
    fun `a provider is openrouter when its host is openrouter ai`() {
        assertTrue(ProviderProfile("p", "OR", "https://openrouter.ai/api/v1").isOpenRouter())
        assertTrue(ProviderProfile("p", "OR", "https://openrouter.ai/api/v1/").isOpenRouter())
        assertFalse(ProviderProfile("p", "Other", "https://api.openai.com/v1").isOpenRouter())
    }
}

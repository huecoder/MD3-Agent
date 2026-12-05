package dev.huecoder.md3agent.voice

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.NetworkSettings
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.data.settings.VoiceProvider
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.SpeechVoice
import dev.huecoder.md3agent.llm.TranscriptionClient
import dev.huecoder.md3agent.llm.VoiceListClient
import dev.huecoder.md3agent.net.HttpClientProvider
import dev.huecoder.md3agent.net.HttpStatusException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeepSeekVoiceTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val server = MockWebServer()
    private lateinit var httpClients: HttpClientProvider

    @Before
    fun setUp() {
        server.start()
        httpClients = HttpClientProvider(flowOf(NetworkSettings()), TestScope())
    }

    @After
    fun tearDown() = server.close()

    private val baseUrl get() = server.url("/v1").toString()

    /** A streamed wav announces an empty data chunk, which the players refuse to prepare. */
    private fun streamedWav(pcm: ByteArray): ByteArray = PcmWav.header(dataBytes = 0, sampleRate = 24_000) + pcm

    private fun profile() = ProviderProfile("p", "DeepSeek", baseUrl, apiKey = "key-1", format = ApiFormat.DEEPSEEK)

    private fun voiceProvider(voice: String = "stella") = VoiceProvider(
        id = "p",
        name = "DeepSeek",
        baseUrl = baseUrl,
        apiKey = "key-1",
        speechModel = "",
        speechVoice = voice,
        format = ApiFormat.DEEPSEEK,
    )

    @Test
    fun `speech posts the text and voice to the deepseek tools path`() = runTest {
        val pcm = byteArrayOf(1, 2, 3, 4)
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "audio/wav").body(Buffer().write(streamedWav(pcm))).build())

        val speech = ProviderSpeechSynthesizer(httpClients, voiceProvider(), temp.newFolder("cache")).prepare("你好，世界")

        val request = server.takeRequest()
        assertEquals("/v1/tools/tts", request.url.encodedPath)
        assertEquals("Bearer key-1", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("你好，世界", body["text"]!!.jsonPrimitive.content)
        assertEquals("stella", body["voice_id"]!!.jsonPrimitive.content)
        assertEquals("wav", body["format"]!!.jsonPrimitive.content)
        val file = (speech as PreparedSpeech.Audio).file
        assertEquals("wav", file.extension)
        assertArrayEquals(PcmWav.write(pcm, 24_000, temp.newFile("expected.wav")).readBytes(), file.readBytes())
    }

    @Test
    fun `a wav reply without a data size is written with a header the player accepts`() = runTest {
        val pcm = ByteArray(4_800) { (it % 256).toByte() }
        server.enqueue(MockResponse.Builder().body(Buffer().write(streamedWav(pcm))).build())

        val speech = ProviderSpeechSynthesizer(httpClients, voiceProvider(), temp.newFolder("cache")).prepare("hi")

        assertArrayEquals(PcmWav.write(pcm, 24_000, temp.newFile("expected.wav")).readBytes(), (speech as PreparedSpeech.Audio).file.readBytes())
    }

    @Test
    fun `a trailing half sample is dropped before the header is written`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(streamedWav(byteArrayOf(1, 2, 3)))).build())

        val speech = ProviderSpeechSynthesizer(httpClients, voiceProvider(), temp.newFolder("cache")).prepare("hi")

        val bytes = (speech as PreparedSpeech.Audio).file.readBytes()
        val header = PcmWav.header(dataBytes = 2, sampleRate = 24_000)
        assertEquals(header.size + 2, bytes.size)
        assertArrayEquals(byteArrayOf(1, 2), bytes.copyOfRange(header.size, bytes.size))
    }

    @Test
    fun `the chosen voice is sent as the voice id`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(byteArrayOf(1))).build())

        ProviderSpeechSynthesizer(httpClients, voiceProvider("tide"), temp.newFolder("cache")).prepare("hi")

        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertEquals("tide", body["voice_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a json body in place of audio is reported with its text`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"error":{"message":"quota exceeded"}}""").build())

        val failure = runCatching { ProviderSpeechSynthesizer(httpClients, voiceProvider(), temp.newFolder("cache")).prepare("hi") }.exceptionOrNull()

        assertTrue(failure is ProviderException.MalformedResponse)
        assertTrue(failure!!.message!!.contains("quota exceeded"))
    }

    @Test
    fun `a rejected key surfaces as an http error with the server message`() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"message":"Authentication Fails"}}""").build())

        val failure = runCatching { ProviderSpeechSynthesizer(httpClients, voiceProvider(), temp.newFolder("cache")).prepare("hi") }.exceptionOrNull()

        assertTrue(failure is HttpStatusException)
        assertEquals("HTTP 401: Authentication Fails", SpeechFailure.describe(failure as Exception))
    }

    @Test
    fun `transcription posts only the audio file and reads the text`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"request_id":"r","text":"  你好 世界 ","duration_ms":1200}""").build())
        val audio = temp.newFile("rec.ogg").apply { writeBytes(byteArrayOf(9, 9)) }

        val text = TranscriptionClient(httpClients).transcribe(profile(), "ignored-model", "zh", audio, "audio/ogg")

        assertEquals("你好 世界", text)
        val request = server.takeRequest()
        assertEquals("/v1/tools/asr", request.url.encodedPath)
        assertEquals("Bearer key-1", request.headers["Authorization"])
        val form = request.body!!.utf8()
        assertTrue(form.contains("name=\"file\""))
        assertFalse("DeepSeek detects the language itself", form.contains("name=\"language\""))
        assertFalse("DeepSeek picks its own model", form.contains("name=\"model\""))
    }

    @Test
    fun `deepseek voices are the built in pair without a request`() = runTest {
        val voices = VoiceListClient(httpClients).list(profile())

        assertEquals(listOf(SpeechVoice("stella", "Stella", traits = listOf("Female")), SpeechVoice("tide", "Tide", traits = listOf("Male"))), voices)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a response without a text field is reported as an unknown format`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"request_id":"r"}""").build())
        val audio = temp.newFile("rec.ogg").apply { writeBytes(byteArrayOf(9)) }

        try {
            TranscriptionClient(httpClients).transcribe(profile(), "", "", audio, "audio/ogg")
            fail("expected a failure")
        } catch (e: ProviderException.MalformedResponse) {
            assertTrue(e.message.orEmpty().contains("text"))
        }
    }
}

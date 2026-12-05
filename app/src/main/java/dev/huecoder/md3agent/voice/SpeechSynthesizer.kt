package dev.huecoder.md3agent.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dev.huecoder.md3agent.data.settings.VoiceProvider
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.llm.ProviderEndpoint
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.wire.GeminiGenerate
import dev.huecoder.md3agent.net.HttpClientProvider
import dev.huecoder.md3agent.net.fetchToFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface PreparedSpeech {
    data class Text(val text: String) : PreparedSpeech

    data class Audio(val file: File) : PreparedSpeech
}

interface SpeechSynthesizer {
    suspend fun prepare(text: String): PreparedSpeech

    suspend fun play(speech: PreparedSpeech)

    fun stop()

    fun release()
}

class SystemSpeechSynthesizer(context: Context, private val language: String) : SpeechSynthesizer {
    private val ready = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, PendingUtterance>()
    private val engine = TextToSpeech(context.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }

    init {
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit

                override fun onDone(utteranceId: String) = finish(utteranceId)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String) = fail(utteranceId, IOException(SYNTHESIS_FAILED))

                override fun onError(utteranceId: String, errorCode: Int) {
                    if (errorCode == TextToSpeech.ERROR_SYNTHESIS && retryWithNextVoice(utteranceId)) return
                    fail(utteranceId, IOException("$SYNTHESIS_FAILED (error $errorCode)"))
                }

                override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId)
            },
        )
    }

    override suspend fun prepare(text: String): PreparedSpeech = PreparedSpeech.Text(text)

    override suspend fun play(speech: PreparedSpeech) {
        if (speech !is PreparedSpeech.Text) return
        if (!ready.await()) throw IOException("System text-to-speech is unavailable")
        val voice = selectVoice()
        applyVoice(voice)
        val id = UUID.randomUUID().toString()
        suspendCancellableCoroutine { continuation ->
            pending[id] = PendingUtterance(continuation, speech.text, VoiceFallbacks(fallbackVoices(voice)))
            continuation.invokeOnCancellation {
                pending.remove(id)
                engine.stop()
            }
            if (!speak(id, speech.text)) fail(id, IOException(CANNOT_START))
        }
    }

    override fun stop() {
        engine.stop()
        pending.keys.toList().forEach(::finish)
    }

    override fun release() {
        stop()
        engine.shutdown()
    }

    private fun applyVoice(voice: Voice) {
        if (engine.setVoice(voice) == TextToSpeech.ERROR) {
            throw IOException("System text-to-speech could not select voice ${voice.name}")
        }
        if (engine.setAudioAttributes(SPEECH_ATTRIBUTES) == TextToSpeech.ERROR) {
            throw IOException("System text-to-speech could not configure audio output")
        }
    }

    private fun speak(utteranceId: String, text: String): Boolean =
        engine.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId) != TextToSpeech.ERROR

    private fun finish(utteranceId: String) {
        pending.remove(utteranceId)?.continuation?.resume(Unit)
    }

    private fun fail(utteranceId: String, error: IOException) {
        pending.remove(utteranceId)?.continuation?.resumeWithException(error)
    }

    /** Best installed, offline voice for the configured language, falling back to the engine default then any voice. */
    private fun selectVoice(): Voice {
        val requested = language.takeIf(String::isNotBlank)?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        val installed = engine.voices.orEmpty().filter(::isUsableVoice)
        return installed.firstOrNull { it.locale == requested }
            ?: installed.firstOrNull { it.locale.language == requested.language }
            ?: installed.firstOrNull { it.locale == Locale.getDefault() }
            ?: installed.firstOrNull()
            ?: engine.defaultVoice
            ?: throw IOException("System text-to-speech has no available voice")
    }

    /** Voices to retry with when [current] cannot synthesize, closest language first so retries stay understandable. */
    private fun fallbackVoices(current: Voice): List<Voice> {
        val candidates = listOfNotNull(engine.defaultVoice) + engine.voices.orEmpty()
        return candidates.filter { isUsableVoice(it) && it.name != current.name }
            .distinctBy { it.name }
            .sortedBy { voice -> if (voice.locale.language == current.locale.language) 0 else 1 }
    }

    private fun isUsableVoice(voice: Voice): Boolean =
        !voice.isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.getFeatures()

    /** Moves to the next fallback voice and re-queues the same utterance; false when no voice is left to try. */
    private fun retryWithNextVoice(utteranceId: String): Boolean {
        val utterance = pending[utteranceId] ?: return false
        while (true) {
            val fallback = utterance.fallbacks.next() ?: return false
            if (engine.setVoice(fallback) == TextToSpeech.ERROR) continue
            return speak(utteranceId, utterance.text)
        }
    }

    private class PendingUtterance(
        val continuation: Continuation<Unit>,
        val text: String,
        val fallbacks: VoiceFallbacks,
    )

    private class VoiceFallbacks(voices: List<Voice>) {
        private val queue = ArrayDeque(voices)

        fun next(): Voice? = synchronized(queue) { queue.removeFirstOrNull() }
    }

    private companion object {
        val SPEECH_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        const val SYNTHESIS_FAILED = "System text-to-speech failed to synthesize speech"
        const val CANNOT_START = "System text-to-speech could not start speaking"
    }
}

class ProviderSpeechSynthesizer(
    private val httpClients: HttpClientProvider,
    private val provider: VoiceProvider,
    private val cacheDir: File,
) : SpeechSynthesizer {
    private var player: MediaPlayer? = null

    private val endpoint by lazy { ProviderEndpoint(provider.asEndpointProfile()) }

    override suspend fun prepare(text: String): PreparedSpeech = when (provider.format) {
        ApiFormat.GEMINI -> gemini(text)
        ApiFormat.ELEVENLABS -> elevenLabs(text)
        ApiFormat.DEEPSEEK -> deepSeek(text)
        ApiFormat.OPENAI, ApiFormat.OPENAI_RESPONSES -> openAi(text)
        ApiFormat.ANTHROPIC -> throw ProviderException.InvalidConfiguration("Anthropic has no speech API")
    }

    private suspend fun openAi(text: String): PreparedSpeech {
        val body = buildJsonObject {
            put("model", provider.speechModel)
            put("voice", provider.speechVoice)
            put("input", text)
            put("response_format", RESPONSE_FORMAT)
        }.toString().toRequestBody(JSON)
        return fetchAudio(endpoint.authorizedRequest(SPEECH_PATH).post(body).build())
    }

    private suspend fun elevenLabs(text: String): PreparedSpeech {
        val url = endpoint.url(ELEVENLABS_SPEECH_PATH).newBuilder().addPathSegment(provider.speechVoice).build()
        val body = buildJsonObject {
            put("text", text)
            put("model_id", provider.speechModel)
        }.toString().toRequestBody(JSON)
        return fetchAudio(endpoint.authorizedRequest(url).post(body).build())
    }

    private suspend fun deepSeek(text: String): PreparedSpeech {
        val body = buildJsonObject {
            put("text", text)
            put("voice_id", provider.speechVoice)
            put("format", DEEPSEEK_FORMAT)
        }.toString().toRequestBody(JSON)
        val request = endpoint.authorizedRequest(DEEPSEEK_SPEECH_PATH).post(body).build()
        return withTempFile(".$DEEPSEEK_FORMAT") { response ->
            val audio = rejectTextBody(httpClients.current().fetchToFile(request, response)).readBytes()
            val speech = withTempFile(WAV_SUFFIX) { target -> PreparedSpeech.Audio(PcmWav.write(PcmWav.pcmOf(audio), DEEPSEEK_SAMPLE_RATE, target)) }
            response.delete()
            speech
        }
    }

    private suspend fun fetchAudio(request: Request): PreparedSpeech =
        withTempFile(".$RESPONSE_FORMAT") { target -> PreparedSpeech.Audio(rejectTextBody(httpClients.current().fetchToFile(request, target))) }

    private fun rejectTextBody(file: File): File {
        val first = file.inputStream().use { it.read() }
        if (first.toChar() in TEXT_BODY_STARTS) throw ProviderException.MalformedResponse("The voice service sent text instead of audio: " + file.readText().take(ERROR_TEXT_CHARS))
        return file
    }

    private suspend fun gemini(text: String): PreparedSpeech = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonArray("contents") { addJsonObject { putJsonArray("parts") { addJsonObject { put("text", text) } } } }
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") { add("AUDIO") }
                putJsonObject("speechConfig") {
                    putJsonObject("voiceConfig") { putJsonObject("prebuiltVoiceConfig") { put("voiceName", provider.speechVoice) } }
                }
            }
        }
        val request = GeminiGenerate.request(endpoint, provider.speechModel, body)
        val response = withTempFile(".json") { target ->
            httpClients.current().fetchToFile(request, target).readText().also { target.delete() }
        }
        val audio = GeminiGenerate.inlineData(GeminiGenerate.parts(response))
            ?: throw ProviderException.MalformedResponse("Gemini returned no audio")
        withTempFile(WAV_SUFFIX) { target ->
            PreparedSpeech.Audio(PcmWav.write(Base64.getDecoder().decode(audio.base64), PcmWav.sampleRateOf(audio.mimeType), target))
        }
    }

    private inline fun <T> withTempFile(suffix: String, block: (File) -> T): T {
        val target = File.createTempFile(FILE_PREFIX, suffix, cacheDir)
        return try {
            block(target)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    override suspend fun play(speech: PreparedSpeech) {
        if (speech !is PreparedSpeech.Audio) return
        if (speech.file.length() < MIN_AUDIO_BYTES) {
            speech.file.delete()
            return
        }
        try {
            suspendCancellableCoroutine { continuation ->
                val media = MediaPlayer()
                try {
                    media.apply {
                        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        setDataSource(speech.file.absolutePath)
                        setOnCompletionListener { if (continuation.isActive) continuation.resume(Unit) }
                        setOnErrorListener { _, _, _ -> if (continuation.isActive) continuation.resume(Unit); true }
                        prepare()
                        start()
                    }
                } catch (e: IOException) {
                    media.release()
                    throw IOException("The audio from the voice service could not be played (${speech.file.length()} bytes): ${e.message}", e)
                }
                player = media
                continuation.invokeOnCancellation { media.stop() }
            }
        } finally {
            player?.release()
            player = null
            speech.file.delete()
        }
    }

    override fun stop() {
        runCatching { player?.stop() }
    }

    override fun release() = stop()

    private companion object {
        const val SPEECH_PATH = "audio/speech"
        const val ELEVENLABS_SPEECH_PATH = "text-to-speech"
        const val DEEPSEEK_SPEECH_PATH = "tools/tts"
        // DeepSeek streams its wav: the data chunk is sized for a stream that never ends, which players refuse to prepare.
        const val DEEPSEEK_FORMAT = "wav"
        const val DEEPSEEK_SAMPLE_RATE = 24_000
        const val WAV_SUFFIX = ".wav"
        const val RESPONSE_FORMAT = "mp3"
        const val FILE_PREFIX = "speech"
        const val MIN_AUDIO_BYTES = 1024L
        const val ERROR_TEXT_CHARS = 300
        const val TEXT_BODY_STARTS = "{<["
        val JSON = "application/json".toMediaType()
    }
}

package dev.huecoder.md3agent.data.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VoiceProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val extraHeaders: List<HeaderEntry> = emptyList(),
    val transcriptionModel: String = DEFAULT_TRANSCRIPTION_MODEL,
    val speechModel: String = DEFAULT_SPEECH_MODEL,
    val speechVoice: String = DEFAULT_SPEECH_VOICE,
    val speechVoiceName: String = "",
    val format: ApiFormat = ApiFormat.OPENAI,
) {
    fun asEndpointProfile() =
        ProviderProfile(id = id, name = name, baseUrl = baseUrl, apiKey = apiKey, extraHeaders = extraHeaders, format = format)

    companion object {
        const val DEFAULT_TRANSCRIPTION_MODEL = "whisper-1"
        const val DEFAULT_SPEECH_MODEL = "gpt-4o-mini-tts"
        const val DEFAULT_SPEECH_VOICE = "alloy"

        fun defaultTranscriptionModel(format: ApiFormat) = when (format) {
            ApiFormat.GEMINI -> "gemini-2.5-flash"
            ApiFormat.ELEVENLABS -> "scribe_v2"
            ApiFormat.DEEPSEEK -> ""
            else -> DEFAULT_TRANSCRIPTION_MODEL
        }

        fun defaultSpeechModel(format: ApiFormat) = when (format) {
            ApiFormat.GEMINI -> "gemini-2.5-flash-preview-tts"
            ApiFormat.ELEVENLABS -> "eleven_multilingual_v2"
            ApiFormat.DEEPSEEK -> ""
            else -> DEFAULT_SPEECH_MODEL
        }

        fun defaultSpeechVoice(format: ApiFormat) = when (format) {
            ApiFormat.GEMINI -> "Kore"
            ApiFormat.ELEVENLABS -> "21m00Tcm4TlvDq8ikWAM"
            ApiFormat.DEEPSEEK -> DEEPSEEK_SPEECH_VOICE
            else -> DEFAULT_SPEECH_VOICE
        }

        const val DEEPSEEK_SPEECH_VOICE = "stella"
    }
}

const val LOCAL_RECOGNITION_ID = "on-device"

@Serializable
enum class SpeechOutput { SYSTEM, PROVIDER }

@Serializable
enum class SpeakReplies { NEVER, AFTER_VOICE_INPUT, ALWAYS }

@Serializable
enum class InvokeInput { TEXT, VOICE }

@Serializable
enum class VoicePurpose { RECOGNITION, SPEECH }

@Serializable
data class VoiceSettings(
    @SerialName("providers") val recognitionProviders: List<VoiceProvider> = emptyList(),
    val activeProviderId: String? = null,
    val speechProviders: List<VoiceProvider> = emptyList(),
    val speechProviderId: String? = null,
    val language: String = "",
    val speakReplies: SpeakReplies = SpeakReplies.AFTER_VOICE_INPUT,
    val speechOutput: SpeechOutput = SpeechOutput.SYSTEM,
    val invokeInput: InvokeInput = InvokeInput.TEXT,
    val split: Boolean = false,
) {
    val usesLocalRecognition: Boolean
        get() = activeProviderId == LOCAL_RECOGNITION_ID || (activeProviderId == null && recognitionProviders.isEmpty())

    val transcriptionProvider: VoiceProvider?
        get() = if (usesLocalRecognition) null else recognitionProviders.firstOrNull { it.id == activeProviderId } ?: recognitionProviders.firstOrNull()

    val speechProvider: VoiceProvider?
        get() = speechProviders.firstOrNull { it.id == speechProviderId } ?: speechProviders.firstOrNull()

    val hasProviders: Boolean get() = recognitionProviders.isNotEmpty() || speechProviders.isNotEmpty()

    fun providersFor(purpose: VoicePurpose): List<VoiceProvider> =
        if (purpose == VoicePurpose.SPEECH) speechProviders else recognitionProviders

    fun withProviders(purpose: VoicePurpose, providers: List<VoiceProvider>): VoiceSettings =
        if (purpose == VoicePurpose.SPEECH) copy(speechProviders = providers) else copy(recognitionProviders = providers)

    fun speechProviderFor(choice: AgentVoice): VoiceProvider? {
        val provider = speechProviders.firstOrNull { it.id == choice.providerId }
            ?: speechProvider.takeIf { speechOutput == SpeechOutput.PROVIDER }
            ?: return null
        return if (choice.voiceId.isBlank()) provider else provider.copy(speechVoice = choice.voiceId, speechVoiceName = choice.voiceName)
    }

    fun migrated(agentSpeechIds: Set<String>): VoiceSettings {
        if (split) return this
        val oldSpeechId = if (speechOutput == SpeechOutput.PROVIDER) (speechProviderId ?: transcriptionProvider?.id) else null
        val needed = agentSpeechIds + listOfNotNull(oldSpeechId)
        val speech = recognitionProviders.filter { it.id in needed }
        return copy(
            speechProviders = speech,
            speechProviderId = speechProviderId.takeIf { id -> speech.any { it.id == id } } ?: oldSpeechId?.takeIf { id -> speech.any { it.id == id } },
            split = true,
        )
    }
}

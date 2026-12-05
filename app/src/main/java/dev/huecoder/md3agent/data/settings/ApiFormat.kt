package dev.huecoder.md3agent.data.settings

import kotlinx.serialization.Serializable

@Serializable
enum class ApiFormat(val defaultBaseUrl: String) {
    OPENAI("https://api.openai.com/v1"),
    OPENAI_RESPONSES("https://api.openai.com/v1"),
    ANTHROPIC("https://api.anthropic.com/v1"),
    GEMINI("https://generativelanguage.googleapis.com/v1beta"),
    ELEVENLABS("https://api.elevenlabs.io/v1"),
    DEEPSEEK("https://api.deepseek.com/v1"),
    ;

    val hasChat: Boolean get() = this != ELEVENLABS && this != DEEPSEEK

    val hasVoice: Boolean get() = this != ANTHROPIC && this != OPENAI_RESPONSES

    /** Whether speech and transcription take an explicit model id; DeepSeek picks its models on the server. */
    val hasVoiceModels: Boolean get() = this != DEEPSEEK

    /** Whether the voice list has to be fetched; the other voice APIs ship a fixed list of voices. */
    val listsVoices: Boolean get() = this == ELEVENLABS || this == GEMINI

    fun adoptBaseUrl(current: String): String = if (current.isBlank() || isDefaultBaseUrl(current)) defaultBaseUrl else current

    companion object {
        val CHAT = entries.filter { it.hasChat }

        val VOICE = entries.filter { it.hasVoice }

        fun isDefaultBaseUrl(url: String) = entries.any { it.defaultBaseUrl == url.trim().removeSuffix("/") }
    }
}

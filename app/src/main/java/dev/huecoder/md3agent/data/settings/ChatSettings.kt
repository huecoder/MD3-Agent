package dev.huecoder.md3agent.data.settings

import kotlinx.serialization.Serializable

@Serializable
data class ChatSettings(
    val showTokenUsage: Boolean = false,
    val showContext: Boolean = false,
    val autoTitle: Boolean = true,
    val autoRetry: Boolean = false,
    val blockIncognitoScreenshots: Boolean = false,
    val attachMenu: AttachMenuStyle = AttachMenuStyle.COMPACT,
    val imageQuality: ImageQuality = ImageQuality.BALANCED,
    val changesStyle: ChangesStyle = ChangesStyle.COMPACT,
    val header: ChatHeaderStyle = ChatHeaderStyle.COMPACT,
    val decoration: HeaderDecoration = HeaderDecoration.OFF,
    val contextDisplay: ContextDisplay = ContextDisplay.NUMBERS,
    val typing: TypingStyle = TypingStyle(),
    val contextWindows: Map<String, Int> = emptyMap(),
    val compactSuggestAt: Int = DEFAULT_COMPACT_SUGGEST,
) {
    fun contextWindow(selection: ModelSelection): Int? = contextWindows[contextWindowKey(selection)]

    fun withContextWindow(selection: ModelSelection, tokens: Int?): ChatSettings {
        val key = contextWindowKey(selection)
        return copy(contextWindows = if (tokens == null) contextWindows - key else contextWindows + (key to tokens))
    }

    companion object {
        const val DEFAULT_COMPACT_SUGGEST = 100_000
    }

    private fun contextWindowKey(selection: ModelSelection) = "${selection.providerId}:${selection.modelId}"
}

@Serializable
enum class AttachMenuStyle { COMPACT, PANEL }

@Serializable
enum class ImageQuality(val maxSidePx: Int, val jpegQuality: Int) {
    SMALL(1024, 75),
    BALANCED(1600, 85),
    HIGH(2560, 92),
}

@Serializable
enum class ChangesStyle { COMPACT, BLOCK }

@Serializable
enum class ChatHeaderStyle { COMPACT, CLASSIC }

@Serializable
enum class HeaderDecoration { OFF, AUTO, SNOW, LEAVES, PETALS }

@Serializable
enum class ContextDisplay { NUMBERS, RING, MENU }

@Serializable
enum class TypingMode { FADE, TYPEWRITER, RAW }

@Serializable
data class TypingStyle(
    val mode: TypingMode = TypingMode.FADE,
    val charsPerSecond: Int = DEFAULT_CHARS_PER_SECOND,
) {
    val isAnimated: Boolean get() = mode != TypingMode.RAW

    companion object {
        const val MIN_CHARS_PER_SECOND = 30
        const val MAX_CHARS_PER_SECOND = 300
        const val DEFAULT_CHARS_PER_SECOND = 90
    }
}

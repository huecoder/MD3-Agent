package dev.huecoder.md3agent.assistant

sealed interface ScreenCapture {
    class Image(val jpeg: ByteArray) : ScreenCapture

    data class Failed(val reason: String) : ScreenCapture
}

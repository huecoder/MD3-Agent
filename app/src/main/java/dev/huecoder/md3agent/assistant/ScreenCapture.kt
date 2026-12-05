package dev.huecoder.md3agent.assistant

/** A capture of the screen under the overlay, ready to go out as an image attachment. */
sealed interface ScreenCapture {
    class Image(val jpeg: ByteArray) : ScreenCapture

    data class Failed(val reason: String) : ScreenCapture
}

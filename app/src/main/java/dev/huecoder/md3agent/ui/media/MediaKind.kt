package dev.huecoder.md3agent.ui.media

enum class MediaKind {
    AUDIO,
    VIDEO,
    ;

    companion object {
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac")
        private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "webm", "mkv", "3gp")

        fun ofLocation(location: String): MediaKind? = ofExtension(location.substringBefore('#').substringBefore('?').substringAfterLast('.', ""))

        fun ofMimeType(mimeType: String, name: String): MediaKind? = when {
            mimeType.startsWith("audio/") -> AUDIO
            mimeType.startsWith("video/") -> VIDEO
            else -> ofExtension(name.substringAfterLast('.', ""))
        }

        private fun ofExtension(extension: String): MediaKind? = when (extension.lowercase()) {
            in AUDIO_EXTENSIONS -> AUDIO
            in VIDEO_EXTENSIONS -> VIDEO
            else -> null
        }
    }
}

package dev.huecoder.md3agent.data.media

import dev.huecoder.md3agent.data.files.RemoteImages
import java.io.File

data class MediaSource(val location: String) {
    val file: File? = RemoteImages.localFile(location)

    val isPlayable: Boolean = file != null || location.startsWith("http://") || location.startsWith("https://")
}

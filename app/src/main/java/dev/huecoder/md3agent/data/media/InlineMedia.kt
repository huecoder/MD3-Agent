package dev.huecoder.md3agent.data.media

import android.content.Context
import dev.huecoder.md3agent.system.lifecycle.AppVisibility
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class InlineMedia(context: Context, val visibility: AppVisibility, backgroundScope: CoroutineScope) {
    val audio = AudioPlayer(context, visibility, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
    val metadata = MediaMetadataLoader(backgroundScope)
    private val _activeVideo = MutableStateFlow<String?>(null)
    val activeVideo: StateFlow<String?> = _activeVideo.asStateFlow()

    fun startVideo(location: String) {
        audio.stop()
        _activeVideo.value = location
    }

    fun stopVideo(location: String) {
        if (_activeVideo.value == location) _activeVideo.value = null
    }

    fun toggleAudio(source: MediaSource) {
        _activeVideo.value = null
        audio.toggle(source)
    }

    fun seekAudio(source: MediaSource, positionMs: Long) {
        _activeVideo.value = null
        audio.seek(source, positionMs)
    }
}

package dev.huecoder.md3agent.data.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import dev.huecoder.md3agent.system.lifecycle.AppVisibility
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

enum class AudioPhase { IDLE, LOADING, PLAYING, PAUSED, FAILED }

data class AudioState(
    val location: String? = null,
    val phase: AudioPhase = AudioPhase.IDLE,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
)

class AudioPlayer(context: Context, visibility: AppVisibility, private val scope: CoroutineScope) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val _state = MutableStateFlow(AudioState())
    val state: StateFlow<AudioState> = _state.asStateFlow()
    private var player: MediaPlayer? = null
    private var ticker: Job? = null
    private var focus: AudioFocusRequest? = null

    init {
        scope.launch { visibility.isVisible.collect { visible -> if (!visible) pause() } }
    }

    fun toggle(source: MediaSource) {
        val current = _state.value
        val sameSource = current.location == source.location
        when {
            sameSource && current.phase == AudioPhase.PLAYING -> pause()
            sameSource && current.phase == AudioPhase.PAUSED -> resume()
            sameSource && current.phase == AudioPhase.LOADING -> stop()
            else -> begin(source, startAtMs = 0)
        }
    }

    fun seek(source: MediaSource, positionMs: Long) {
        val active = player
        if (_state.value.location == source.location && active != null && _state.value.phase in SEEKABLE) {
            active.seekTo(positionMs.toInt())
            _state.value = _state.value.copy(positionMs = positionMs)
        } else {
            begin(source, startAtMs = positionMs)
        }
    }

    fun stop() {
        release()
        _state.value = AudioState()
    }

    private fun begin(source: MediaSource, startAtMs: Long) {
        release()
        if (!source.isPlayable) {
            _state.value = AudioState(source.location, AudioPhase.FAILED)
            return
        }
        _state.value = AudioState(source.location, AudioPhase.LOADING, startAtMs)
        val created = MediaPlayer()
        player = created
        try {
            created.setAudioAttributes(attributes)
            source.file?.let { created.setDataSource(it.path) } ?: created.setDataSource(source.location)
            created.setOnPreparedListener { prepared ->
                if (!requestFocus()) return@setOnPreparedListener fail(source.location)
                if (startAtMs > 0) prepared.seekTo(startAtMs.toInt())
                prepared.start()
                _state.value = AudioState(source.location, AudioPhase.PLAYING, startAtMs, prepared.duration.toLong())
                startTicker()
            }
            created.setOnCompletionListener { finish(source.location, it.duration.toLong()) }
            created.setOnErrorListener { _, _, _ ->
                fail(source.location)
                true
            }
            created.prepareAsync()
        } catch (e: IOException) {
            fail(source.location)
        } catch (e: IllegalStateException) {
            fail(source.location)
        } catch (e: IllegalArgumentException) {
            fail(source.location)
        } catch (e: SecurityException) {
            fail(source.location)
        }
    }

    private fun pause() {
        val active = player ?: return
        if (_state.value.phase != AudioPhase.PLAYING) return
        active.pause()
        stopTicker()
        abandonFocus()
        _state.value = _state.value.copy(phase = AudioPhase.PAUSED, positionMs = active.currentPosition.toLong())
    }

    private fun resume() {
        val active = player ?: return
        if (!requestFocus()) return
        active.start()
        _state.value = _state.value.copy(phase = AudioPhase.PLAYING)
        startTicker()
    }

    private fun finish(location: String, durationMs: Long) {
        release()
        _state.value = AudioState(location, AudioPhase.IDLE, 0, durationMs)
    }

    private fun fail(location: String) {
        release()
        _state.value = AudioState(location, AudioPhase.FAILED)
    }

    private fun release() {
        stopTicker()
        abandonFocus()
        player?.release()
        player = null
    }

    private fun startTicker() {
        stopTicker()
        ticker = scope.launch {
            while (isActive) {
                val active = player
                if (active != null && _state.value.phase == AudioPhase.PLAYING) {
                    _state.value = _state.value.copy(positionMs = active.currentPosition.toLong())
                }
                delay(TICK_MS)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun requestFocus(): Boolean {
        if (focus != null) return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
            .build()
        val granted = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted) focus = request
        return granted
    }

    private fun abandonFocus() {
        focus?.let(audioManager::abandonAudioFocusRequest)
        focus = null
    }

    private companion object {
        const val TICK_MS = 250L
        val SEEKABLE = setOf(AudioPhase.PLAYING, AudioPhase.PAUSED)
    }
}

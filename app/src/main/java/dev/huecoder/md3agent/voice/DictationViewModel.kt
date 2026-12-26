package dev.huecoder.md3agent.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.TranscriptionClient
import dev.huecoder.md3agent.ui.text.UiText
import dev.huecoder.md3agent.voice.local.LocalDictation
import dev.huecoder.md3agent.voice.local.LocalSpeech
import dev.huecoder.md3agent.voice.local.MicrophoneUnavailableException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

sealed interface DictationState {
    data object Idle : DictationState

    data class Recording(val liveText: String? = null) : DictationState

    data object Transcribing : DictationState

    data class Failed(val message: UiText) : DictationState
}

class DictationViewModel(
    private val recorder: VoiceRecorder,
    private val transcriber: TranscriptionClient,
    private val settings: SettingsRepository,
    private val local: LocalSpeech? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    private val _levels = MutableStateFlow<List<Float>>(emptyList())
    private val _elapsedMs = MutableStateFlow(0L)
    private val _transcripts = Channel<String>(Channel.BUFFERED)
    private var job: Job? = null
    private var localSession: LocalDictation? = null
    private var starting = false

    val state: StateFlow<DictationState> = _state.asStateFlow()

    val levels: StateFlow<List<Float>> = _levels.asStateFlow()

    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    val transcripts: Flow<String> = _transcripts.receiveAsFlow()

    fun start() {
        if (starting || _state.value is DictationState.Recording || _state.value is DictationState.Transcribing) return
        starting = true
        job = viewModelScope.launch {
            try {
                val voice = settings.current().voice
                if (voice.usesLocalRecognition) startLocal(voice.language) else startCloud()
            } finally {
                starting = false
            }
        }
    }

    private suspend fun startCloud() {
        try {
            recorder.start()
        } catch (e: IOException) {
            _state.value = DictationState.Failed(UiText.Resource(R.string.dictation_error_microphone_unavailable))
            return
        }
        trackRecording(startedAt = clock(), level = recorder::level, liveText = { null })
    }

    private suspend fun startLocal(language: String) {
        val noModel = DictationState.Failed(UiText.Resource(R.string.dictation_error_no_local_model))
        val engine = local ?: run {
            _state.value = noModel
            return
        }
        val route = engine.route(language)
        if (route == null) {
            _state.value = noModel
            return
        }
        val session = try {
            engine.begin(route)
        } catch (e: MicrophoneUnavailableException) {
            _state.value = DictationState.Failed(UiText.Resource(R.string.dictation_error_microphone_unavailable))
            return
        } catch (e: IOException) {
            _state.value = DictationState.Failed(
                UiText.Resource(R.string.dictation_error_local_failed, listOf(e.message ?: e.javaClass.simpleName)),
            )
            return
        }
        if (!currentCoroutineContext().isActive) {
            session.cancel()
            return
        }
        localSession = session
        trackRecording(startedAt = clock(), level = session::level, liveText = session::liveText)
    }

    fun finish() {
        if (_state.value !is DictationState.Recording) return
        job?.cancel()
        resetLiveLevels()
        localSession?.let { finishLocal(it) } ?: finishCloud()
    }

    private fun finishLocal(session: LocalDictation) {
        _state.value = DictationState.Transcribing
        job = viewModelScope.launch {
            val text = try {
                session.stop()
            } finally {
                localSession = null
            }
            if (text.isNotEmpty()) _transcripts.send(text)
            _state.value = if (text.isEmpty()) DictationState.Failed(UiText.Resource(R.string.dictation_error_no_speech)) else DictationState.Idle
        }
    }

    private fun finishCloud() {
        val audio = try {
            recorder.stop()
        } catch (e: RecordingTooShortException) {
            _state.value = DictationState.Failed(UiText.Resource(R.string.dictation_error_too_short))
            return
        } catch (e: IOException) {
            _state.value = DictationState.Failed(UiText.Resource(R.string.dictation_error_recording_failed))
            return
        }
        _state.value = DictationState.Transcribing
        job = viewModelScope.launch {
            try {
                val text = transcribe(audio)
                if (text.isNotEmpty()) _transcripts.send(text)
                _state.value = if (text.isEmpty()) DictationState.Failed(UiText.Resource(R.string.dictation_error_no_speech)) else DictationState.Idle
            } catch (e: NoSpeechProviderException) {
                _state.value = DictationState.Failed(UiText.Resource(R.string.dictation_error_no_provider))
            } catch (e: IOException) {
                _state.value = DictationState.Failed(
                    UiText.Resource(R.string.dictation_error_transcription_failed_reason, listOf(e.message ?: e.javaClass.simpleName)),
                )
            } catch (e: ProviderException) {
                _state.value = DictationState.Failed(e.message?.let(UiText::Raw) ?: UiText.Resource(R.string.dictation_error_transcription_failed))
            } finally {
                audio.delete()
            }
        }
    }

    fun cancel() {
        job?.cancel()
        localSession?.cancel()
        localSession = null
        recorder.cancel()
        resetLiveLevels()
        _state.value = DictationState.Idle
    }

    fun fail(message: UiText) {
        resetLiveLevels()
        _state.value = DictationState.Failed(message)
    }

    fun dismissError() {
        if (_state.value is DictationState.Failed) _state.value = DictationState.Idle
    }

    private suspend fun trackRecording(startedAt: Long, level: () -> Float, liveText: () -> String?) {
        val limit = recordingLimitMs()
        val smoother = LevelSmoother()
        val contrast = LevelContrast()
        var levels = emptyList<Float>()
        while (true) {
            val elapsed = clock() - startedAt
            val loudness = smoother.accept(contrast.accept(AudioLevel.perceptual(level())))
            levels = (levels + loudness).takeLast(WAVEFORM_BARS)
            _elapsedMs.value = elapsed
            _levels.value = levels
            _state.value = DictationState.Recording(liveText())
            if (elapsed >= limit) return finish()
            delay(LEVEL_POLL_MS)
        }
    }

    private fun resetLiveLevels() {
        _levels.value = emptyList()
        _elapsedMs.value = 0L
    }

    private suspend fun recordingLimitMs(): Long =
        if (settings.current().voice.transcriptionProvider?.format == ApiFormat.DEEPSEEK) DEEPSEEK_MAX_RECORDING_MS else MAX_RECORDING_MS

    private suspend fun transcribe(audio: File): String {
        val voice = settings.current().voice
        val provider = voice.transcriptionProvider ?: throw NoSpeechProviderException()
        return transcriber.transcribe(provider.asEndpointProfile(), provider.transcriptionModel, voice.language, audio, VoiceRecorder.MIME_TYPE)
    }

    override fun onCleared() {
        localSession?.cancel()
        recorder.cancel()
    }

    companion object {
        const val WAVEFORM_BARS = 512
        private const val LEVEL_POLL_MS = 80L
        private const val MAX_RECORDING_MS = 5 * 60 * 1_000L
        private const val DEEPSEEK_MAX_RECORDING_MS = 2 * 60 * 1_000L
    }
}

class NoSpeechProviderException : IllegalStateException("No speech recognition provider configured")

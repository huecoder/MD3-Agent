package dev.huecoder.md3agent.voice.local

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.IOException

class MicrophoneUnavailableException(cause: Throwable? = null) : IOException("Microphone is unavailable", cause)

class PcmRecorder private constructor(private val record: AudioRecord) {
    fun start() {
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            throw MicrophoneUnavailableException(e)
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicrophoneUnavailableException()
    }

    fun read(buffer: FloatArray): Int = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)

    fun release() {
        runCatching { record.stop() }
        record.release()
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000

        fun open(): PcmRecorder {
            val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            if (minimum <= 0) throw MicrophoneUnavailableException()
            val record = try {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(SAMPLE_RATE_HZ)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(maxOf(minimum, SAMPLE_RATE_HZ * Float.SIZE_BYTES))
                    .build()
            } catch (e: RuntimeException) {
                throw MicrophoneUnavailableException(e)
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                throw MicrophoneUnavailableException()
            }
            return PcmRecorder(record)
        }
    }
}

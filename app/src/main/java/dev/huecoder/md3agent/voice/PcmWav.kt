package dev.huecoder.md3agent.voice

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

object PcmWav {
    const val DEFAULT_SAMPLE_RATE = 24_000
    private const val HEADER_BYTES = 44
    private const val FORMAT_CHUNK_BYTES = 16
    private const val PCM_FORMAT: Short = 1
    private const val CHANNELS: Short = 1
    private const val BITS_PER_SAMPLE: Short = 16
    private const val BYTES_PER_SAMPLE = 2
    private const val RIFF_BYTES = 12
    private const val CHUNK_HEADER_BYTES = 8
    private const val RIFF_TAG = "RIFF"
    private const val WAVE_TAG = "WAVE"
    private const val DATA_TAG = "data"
    private val RATE_PATTERN = Regex("rate=(\\d+)")

    fun sampleRateOf(mimeType: String): Int = RATE_PATTERN.find(mimeType)?.groupValues?.get(1)?.toIntOrNull() ?: DEFAULT_SAMPLE_RATE

    fun write(pcm: ByteArray, sampleRate: Int, target: File): File {
        target.outputStream().use { output ->
            output.write(header(pcm.size, sampleRate))
            output.write(pcm)
        }
        return target
    }

    fun header(dataBytes: Int, sampleRate: Int): ByteArray = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray())
        putInt(HEADER_BYTES - 8 + dataBytes)
        put("WAVE".toByteArray())
        put("fmt ".toByteArray())
        putInt(FORMAT_CHUNK_BYTES)
        putShort(PCM_FORMAT)
        putShort(CHANNELS)
        putInt(sampleRate)
        putInt(sampleRate * CHANNELS * BYTES_PER_SAMPLE)
        putShort((CHANNELS * BYTES_PER_SAMPLE).toShort())
        putShort(BITS_PER_SAMPLE)
        put("data".toByteArray())
        putInt(dataBytes)
    }.array()

    /**
     * The audio frames of [audio] without any container around them. A streaming service sizes its
     * WAV header for a stream it never finishes, which players refuse to prepare, so the frames are
     * read out and later wrapped in a header of our own; headerless PCM is returned unchanged.
     */
    fun pcmOf(audio: ByteArray): ByteArray {
        val offset = dataOffset(audio)
        if (offset < 0) throw IOException("The voice service sent a wav without audio data")
        val frames = audio.copyOfRange(offset, audio.size)
        return if (frames.size % BYTES_PER_SAMPLE == 0) frames else frames.copyOf(frames.size - 1)
    }

    /** Start of the audio frames, 0 for headerless PCM, or -1 for a wav that has no data chunk. */
    private fun dataOffset(audio: ByteArray): Int {
        if (!audio.hasTag(RIFF_TAG, 0) || !audio.hasTag(WAVE_TAG, 8)) return 0
        var offset = RIFF_BYTES
        while (offset + CHUNK_HEADER_BYTES <= audio.size) {
            if (audio.hasTag(DATA_TAG, offset)) return offset + CHUNK_HEADER_BYTES
            val chunkBytes = ByteBuffer.wrap(audio, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (chunkBytes < 0) return -1
            offset += CHUNK_HEADER_BYTES + chunkBytes + chunkBytes % 2
        }
        return -1
    }

    private fun ByteArray.hasTag(tag: String, offset: Int): Boolean {
        if (offset < 0 || offset + tag.length > size) return false
        return tag.indices.all { this[offset + it] == tag[it].code.toByte() }
    }
}

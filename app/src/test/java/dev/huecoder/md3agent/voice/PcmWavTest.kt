package dev.huecoder.md3agent.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmWavTest {
    @Test
    fun `sample rate comes from the gemini mime type`() {
        assertEquals(24_000, PcmWav.sampleRateOf("audio/L16;codec=pcm;rate=24000"))
        assertEquals(16_000, PcmWav.sampleRateOf("audio/L16;rate=16000"))
        assertEquals(PcmWav.DEFAULT_SAMPLE_RATE, PcmWav.sampleRateOf("audio/L16"))
    }

    @Test
    fun `header describes 16 bit mono pcm of the given size`() {
        val header = ByteBuffer.wrap(PcmWav.header(dataBytes = 4_800, sampleRate = 24_000)).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals("RIFF", String(header.array(), 0, 4))
        assertEquals(36 + 4_800, header.getInt(4))
        assertEquals("WAVE", String(header.array(), 8, 4))
        assertEquals(1, header.getShort(22).toInt())
        assertEquals(24_000, header.getInt(24))
        assertEquals(48_000, header.getInt(28))
        assertEquals(16, header.getShort(34).toInt())
        assertEquals("data", String(header.array(), 36, 4))
        assertEquals(4_800, header.getInt(40))
    }

    @Test
    fun `headerless audio is taken as frames and odd trailing bytes are dropped`() {
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), PcmWav.pcmOf(byteArrayOf(1, 2, 3, 4)))
        assertArrayEquals(byteArrayOf(1, 2), PcmWav.pcmOf(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `frames are read out of a wav container`() {
        val pcm = ByteArray(64) { it.toByte() }

        assertArrayEquals(pcm, PcmWav.pcmOf(PcmWav.header(dataBytes = pcm.size, sampleRate = 24_000) + pcm))
    }

    @Test
    fun `frames are read even when the stream sized the data chunk as empty`() {
        val pcm = ByteArray(8) { it.toByte() }

        assertArrayEquals(pcm, PcmWav.pcmOf(PcmWav.header(dataBytes = 0, sampleRate = 24_000) + pcm))
    }

    @Test
    fun `a wav without a data chunk is reported instead of played as noise`() {
        val fmtOnly = PcmWav.header(dataBytes = 0, sampleRate = 24_000).copyOfRange(0, 36)

        try {
            PcmWav.pcmOf(fmtOnly)
            fail("expected a failure")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("without audio data"))
        }
    }
}

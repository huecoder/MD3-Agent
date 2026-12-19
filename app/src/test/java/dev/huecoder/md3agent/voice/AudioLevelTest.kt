package dev.huecoder.md3agent.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class AudioLevelTest {
    private fun peakForDb(db: Float): Float = 10f.pow(db / 20f)

    @Test
    fun silenceIsZero() {
        assertEquals(0f, AudioLevel.perceptual(0f), 0f)
    }

    @Test
    fun noiseFloorAndBelowClampToZero() {
        assertEquals(0f, AudioLevel.perceptual(peakForDb(-70f)), 0f)
        assertEquals(0f, AudioLevel.perceptual(peakForDb(AudioLevel.FLOOR_DB)), 1e-6f)
    }

    @Test
    fun ceilingAndAboveClampToOne() {
        assertEquals(1f, AudioLevel.perceptual(peakForDb(AudioLevel.CEILING_DB)), 1e-6f)
        assertEquals(1f, AudioLevel.perceptual(1f), 0f)
    }

    @Test
    fun speechRangeIsSpreadAcrossTheBarHeight() {
        val quiet = AudioLevel.perceptual(peakForDb(-42f))
        val normal = AudioLevel.perceptual(peakForDb(-26f))
        val loud = AudioLevel.perceptual(peakForDb(-12f))
        assertTrue(quiet in 0.15f..0.4f)
        assertTrue(normal in 0.5f..0.8f)
        assertTrue(loud in 0.85f..1f)
        assertTrue(quiet < normal && normal < loud)
    }

    @Test
    fun mappingIsMonotonicInAmplitude() {
        var previous = 0f
        for (step in 1..200) {
            val level = AudioLevel.perceptual(step / 200f)
            assertTrue("level must not drop at $step", level >= previous)
            previous = level
        }
    }

    @Test
    fun attackIsFasterThanRelease() {
        val rising = LevelSmoother()
        val rise = rising.accept(0.8f)
        val falling = LevelSmoother()
        val top = falling.accept(0.8f)
        val released = falling.accept(0f)
        assertEquals(rise, top, 0f)
        assertTrue("release should not collapse instantly", released > 0f)
        assertTrue("one step up should cover more than one step down", rise > top - released)
    }

    @Test
    fun loudPeakReachesFullHeight() {
        assertEquals(1f, LevelContrast().accept(0.9f), 1e-6f)
    }

    @Test
    fun dipsAfterAPeakDropVisibly() {
        val contrast = LevelContrast()
        val peak = contrast.accept(0.9f)
        val dip = contrast.accept(0.75f)
        assertEquals(1f, peak, 1e-6f)
        assertTrue("a -1.5dB syllable should drop well below the peak, was $dip", dip < 0.75f)
        assertTrue("the dip should still be visible, was $dip", dip > 0.4f)
    }

    @Test
    fun quieterSpeakerStillGetsContrast() {
        val contrast = LevelContrast()
        val loud = contrast.accept(0.45f)
        val quiet = contrast.accept(0.35f)
        assertTrue("quiet speech should still fill the bars, was $loud", loud > 0.9f)
        assertTrue("a further dip should be clearly lower, was $quiet", loud - quiet > 0.25f)
    }

    @Test
    fun silenceStaysAtTheBottom() {
        val contrast = LevelContrast()
        contrast.accept(0.9f)
        assertEquals(0f, contrast.accept(0f), 0f)
        assertEquals(0f, contrast.accept(0f), 0f)
    }

    @Test
    fun contrastOutputAlwaysStaysInUnitRange() {
        val contrast = LevelContrast()
        val inputs = listOf(0f, -1f, 0.01f, 0.3f, 1f, 3f, 0.2f, 0.95f, 0f)
        for (input in inputs) {
            val output = contrast.accept(input)
            assertTrue("output for $input was $output", output in 0f..1f)
        }
    }

    @Test
    fun inputOutsideUnitRangeIsClamped() {
        assertEquals(0f, LevelSmoother().accept(-1f), 0f)
        val smoother = LevelSmoother()
        assertTrue(smoother.accept(3f) <= 1f)
    }
}

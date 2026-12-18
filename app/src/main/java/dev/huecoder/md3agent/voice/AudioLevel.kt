package dev.huecoder.md3agent.voice

import kotlin.math.log10
import kotlin.math.pow

/**
 * Turns the recorder's raw peak amplitude into a 0..1 loudness value that is
 * evenly spread over the loudness range of human speech.
 *
 * The peak amplitude returned by [android.media.MediaRecorder.getMaxAmplitude] is linear
 * (0.01 = -40 dBFS, 0.1 = -20 dBFS), while loudness is perceived logarithmically.
 * Mapping linearly (or with a fixed gain) leaves almost no usable range: quiet speech
 * disappears and normal speech pins the display at its maximum. Mapping dBFS onto a
 * fixed window keeps quiet syllables visible and loud ones from clipping.
 */
object AudioLevel {
    /** Peaks below this are treated as room noise / silence. */
    const val FLOOR_DB = -55f

    /** Peaks at or above this map to the full bar height. */
    const val CEILING_DB = -8f

    private const val DB_RANGE = CEILING_DB - FLOOR_DB

    /**
     * @param peak linear peak amplitude in 0..1 (amplitude / 32767).
     * @return perceptual loudness in 0..1.
     */
    fun perceptual(peak: Float): Float {
        if (peak <= 0f) return 0f
        val db = 20f * log10(peak.coerceAtMost(1f))
        return ((db - FLOOR_DB) / DB_RANGE).coerceIn(0f, 1f)
    }
}

/**
 * One-pole envelope follower for the sampled level stream: rises quickly on speech
 * onsets (attack) and falls slowly afterwards (release), so single spiky buffers no
 * longer make the bars flicker.
 */
/**
 * Adaptive contrast for the live meter. Even after the dB mapping, the peaks of normal
 * speech only occupy the top quarter of the range, so plotting them directly produces
 * bars of almost identical height. This follows the speaker's recent peak (raises
 * immediately, decays slowly) and maps each sample against it, with a power curve that
 * pushes quiet syllables down and leaves the loud ones near the top.
 *
 * The floor on the tracked peak keeps room noise or a whisper from being amplified to
 * full height when nobody is speaking.
 */
class LevelContrast(
    private val peakDecay: Float = DEFAULT_PEAK_DECAY,
    private val minPeak: Float = DEFAULT_MIN_PEAK,
    private val gamma: Float = DEFAULT_GAMMA,
) {
    private var peak = 0f

    fun accept(level: Float): Float {
        val value = level.coerceIn(0f, 1f)
        peak = maxOf(peak * peakDecay, value, minPeak)
        val ratio = (value / peak).coerceIn(0f, 1f)
        return ratio.pow(gamma).coerceIn(0f, 1f)
    }

    private companion object {
        const val DEFAULT_PEAK_DECAY = 0.98f
        const val DEFAULT_MIN_PEAK = 0.4f
        const val DEFAULT_GAMMA = 2.5f
    }
}

/**
 * One-pole envelope follower for the sampled level stream: rises quickly on speech
 * onsets (attack) and falls a little slower afterwards, so single-frame jumps are
 * softened without flattening the syllable-to-syllable swings the bars should show.
 */
class LevelSmoother(
    private val attack: Float = DEFAULT_ATTACK,
    private val release: Float = DEFAULT_RELEASE,
) {
    private var smoothed = 0f

    fun accept(level: Float): Float {
        val target = level.coerceIn(0f, 1f)
        val factor = if (target > smoothed) attack else release
        smoothed += (target - smoothed) * factor
        return smoothed
    }

    private companion object {
        const val DEFAULT_ATTACK = 0.85f
        const val DEFAULT_RELEASE = 0.75f
    }
}

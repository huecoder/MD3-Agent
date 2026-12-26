package dev.huecoder.md3agent.voice

import kotlin.math.log10
import kotlin.math.pow

object AudioLevel {
    const val FLOOR_DB = -55f

    const val CEILING_DB = -8f

    private const val DB_RANGE = CEILING_DB - FLOOR_DB

    fun perceptual(peak: Float): Float {
        if (peak <= 0f) return 0f
        val db = 20f * log10(peak.coerceAtMost(1f))
        return ((db - FLOOR_DB) / DB_RANGE).coerceIn(0f, 1f)
    }
}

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

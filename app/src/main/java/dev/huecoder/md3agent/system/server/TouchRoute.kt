package dev.huecoder.md3agent.system.server

import kotlin.math.hypot

class TouchRoute(private val points: IntArray) {
    private val count = points.size / 2
    private val lengths = FloatArray(count)

    init {
        require(count > 0) { "A touch needs at least one point" }
        for (index in 1 until count) {
            lengths[index] = lengths[index - 1] + hypot(x(index) - x(index - 1), y(index) - y(index - 1))
        }
    }

    fun at(fraction: Float): Pair<Float, Float> {
        val travelled = lengths.last() * fraction.coerceIn(0f, 1f)
        val end = (1 until count).firstOrNull { lengths[it] >= travelled } ?: return x(count - 1) to y(count - 1)
        val span = lengths[end] - lengths[end - 1]
        val share = if (span == 0f) 1f else (travelled - lengths[end - 1]) / span
        return x(end - 1) + (x(end) - x(end - 1)) * share to y(end - 1) + (y(end) - y(end - 1)) * share
    }

    private fun x(index: Int): Float = points[index * 2].toFloat()

    private fun y(index: Int): Float = points[index * 2 + 1].toFloat()
}

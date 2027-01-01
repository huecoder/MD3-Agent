package dev.huecoder.md3agent.ui.avatar

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class GlyphStroke(val startX: Float, val startY: Float, val endX: Float, val endY: Float) {
    fun mirrored() = GlyphStroke(-startX, startY, -endX, endY)
}

enum class EyeGlyph {
    Plain,
    Squint,
    Cross,
    Happy;

    fun strokes(mirrored: Boolean): List<GlyphStroke> {
        val strokes = when (this) {
            Plain -> emptyList()
            Squint -> SQUINT
            Cross -> CROSS
            Happy -> ARCH
        }
        return if (mirrored) strokes.map(GlyphStroke::mirrored) else strokes
    }

    private companion object {
        const val SQUINT_HALF_WIDTH = 0.16f
        const val SQUINT_HALF_HEIGHT = 0.2f
        const val CROSS_HALF_SIZE = 0.19f

        const val ARCH_RADIUS = 0.165f
        const val ARCH_LEG = 0.1f
        const val ARCH_STEPS = 12

        val ARCH = run {
            val arc = (0..ARCH_STEPS).map { step ->
                val angle = PI.toFloat() * (1f - step / ARCH_STEPS.toFloat())
                ARCH_RADIUS * cos(angle) to -ARCH_RADIUS * sin(angle)
            }
            val points = listOf(-ARCH_RADIUS to ARCH_LEG) + arc + (ARCH_RADIUS to ARCH_LEG)
            points.zipWithNext { (startX, startY), (endX, endY) -> GlyphStroke(startX, startY, endX, endY) }
        }
        val SQUINT = listOf(
            GlyphStroke(-SQUINT_HALF_WIDTH, -SQUINT_HALF_HEIGHT, SQUINT_HALF_WIDTH, 0f),
            GlyphStroke(SQUINT_HALF_WIDTH, 0f, -SQUINT_HALF_WIDTH, SQUINT_HALF_HEIGHT),
        )
        val CROSS = listOf(
            GlyphStroke(-CROSS_HALF_SIZE, -CROSS_HALF_SIZE, CROSS_HALF_SIZE, CROSS_HALF_SIZE),
            GlyphStroke(CROSS_HALF_SIZE, -CROSS_HALF_SIZE, -CROSS_HALF_SIZE, CROSS_HALF_SIZE),
        )
    }
}

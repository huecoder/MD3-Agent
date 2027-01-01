package dev.huecoder.md3agent.ui.avatar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.graphics.shapes.Cubic
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun List<Cubic>.toJellyPath(petting: BotPetting, side: Float, degrees: Float): Path {
    val turn = Math.toRadians(degrees.toDouble()).toFloat()
    val cosine = cos(turn)
    val sine = sin(turn)
    fun placed(x: Float, y: Float): Offset {
        val left = x - BotGeometry.CENTER
        val top = y - BotGeometry.CENTER
        return (petting.warp(Offset(left * cosine - top * sine, left * sine + top * cosine)) + Offset(BotGeometry.CENTER, BotGeometry.CENTER)) * side
    }
    val path = Path()
    first().let { start -> placed(start.anchor0X, start.anchor0Y).let { path.moveTo(it.x, it.y) } }
    forEach { cubic ->
        val first = placed(cubic.control0X, cubic.control0Y)
        val second = placed(cubic.control1X, cubic.control1Y)
        val end = placed(cubic.anchor1X, cubic.anchor1Y)
        path.cubicTo(first.x, first.y, second.x, second.y, end.x, end.y)
    }
    path.close()
    return path
}

internal fun jellyCircle(petting: BotPetting, radius: Float, center: Offset): Path {
    val points = List(CIRCLE_POINTS) { index ->
        val angle = 2f * PI.toFloat() * index / CIRCLE_POINTS
        center + petting.warp(Offset(cos(angle), sin(angle)) * BotGeometry.CENTER) * (radius * 2f)
    }
    val path = Path()
    val start = (points.last() + points.first()) / 2f
    path.moveTo(start.x, start.y)
    points.forEachIndexed { index, point ->
        val middle = (point + points[(index + 1) % points.size]) / 2f
        path.quadraticTo(point.x, point.y, middle.x, middle.y)
    }
    path.close()
    return path
}

internal fun Eye.toJellyPath(petting: BotPetting, scale: Float, center: Offset): Path {
    if (!petting.isMoving) return toPath(scale, center.x, center.y)
    val path = Path()
    outlines.forEach { outline ->
        outline.xs.indices.forEach { index ->
            val point = center + petting.warp(Offset(outline.xs[index], outline.ys[index])) * scale
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
    }
    return path
}

private const val CIRCLE_POINTS = 48

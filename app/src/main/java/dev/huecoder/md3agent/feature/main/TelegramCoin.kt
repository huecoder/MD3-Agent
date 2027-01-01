package dev.huecoder.md3agent.feature.main

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import dev.huecoder.md3agent.ui.avatar.BotGeometry
import dev.huecoder.md3agent.ui.avatar.EyeGlyph
import dev.huecoder.md3agent.ui.avatar.EyeShape
import dev.huecoder.md3agent.ui.avatar.Gaze
import dev.huecoder.md3agent.ui.avatar.Orientation
import dev.huecoder.md3agent.ui.avatar.toPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal class TelegramCoin(private val radius: Float, private val back: Color, private val agent: Color) {
    private val disc = Path().apply { addOval(Rect(Offset.Zero, radius)) }
    private val body = clover(radius)
    private val plane = paperPlane(radius)

    fun draw(scope: DrawScope, center: Offset, coin: CoinPose, face: FacePose, turn: Float, unit: Float) = with(scope) {
        val scale = coin.radius * unit / radius
        withTransform({
            translate(center.x, center.y - coin.lift * unit + coin.radius * unit * coin.squash)
            rotate(Math.toDegrees(coin.roll.toDouble()).toFloat(), Offset.Zero)
            scale(scale * (1f + coin.squash * SPREAD), scale * (1f - coin.squash), Offset.Zero)
        }) {
            val facing = cos(turn)
            val side = sin(turn)
            val width = abs(facing).coerceAtLeast(THINNEST)
            val edge = THICKNESS / 2f * side * radius
            listOf(-edge, edge).forEach { x ->
                drawOval(back, Offset(x - width * radius, -radius), Size(2f * width * radius, 2f * radius))
            }
            drawRect(back, Offset(-abs(edge), -radius), Size(2f * abs(edge), 2f * radius))
            withTransform({
                translate(if (facing > 0f) edge else -edge, 0f)
                scale(width, 1f, Offset.Zero)
            }) {
                clipPath(disc) {
                    if (facing > 0f) drawAgent(face, side * facing) else drawPlane()
                }
            }
        }
    }

    private fun DrawScope.drawAgent(face: FacePose, tilt: Float) {
        val x = (BODY_X + BODY_DEPTH * tilt) * radius
        val y = (BODY_Y + (1f - face.rise) * RISE_FROM - NOD * face.nod) * radius
        translate(x, y) { drawPath(body, agent) }
        val eyes = BotGeometry.eyes(
            orientation = Straight,
            blink = face.blink,
            safeRadius = EYE_SPHERE,
            gaze = Gaze(GAZE_YAW + tilt.coerceIn(-0.5f, 0.5f) * GAZE_TURN + face.glance * GLANCE, 0f),
            glyph = if (face.isHappy) EyeGlyph.Happy else EyeGlyph.Plain,
            scale = face.eyeScale,
            shape = Eyes,
        )
        listOfNotNull(eyes.first, eyes.second).forEach { drawPath(it.toPath(radius, x + EYE_DEPTH * tilt * radius, y), back) }
    }

    private fun DrawScope.drawPlane() {
        drawPath(plane, agent)
        drawPath(plane, agent, style = Stroke(radius * 0.1f, join = StrokeJoin.Round))
    }

    private companion object {
        const val THICKNESS = 0.17f
        const val THINNEST = 0.002f
        const val SPREAD = 0.7f
        const val BODY_X = 0.3125f
        const val BODY_Y = 0.594f
        const val BODY_DEPTH = 0.34f
        const val RISE_FROM = 1.3f
        const val NOD = 0.05f
        const val EYE_SPHERE = 0.97f
        const val EYE_DEPTH = 0.08f
        const val GAZE_YAW = -0.33f
        const val GAZE_TURN = 0.7f
        const val GLANCE = 0.42f
        val Straight = Orientation(1f, 0f, 0f, 0f)
        val Eyes = EyeShape(halfLength = 0.36f, radius = 0.142f, spread = 0.31f, lift = 0.27f)
    }
}

private fun clover(radius: Float): Path = Path().apply {
    val petal = PETAL * radius
    val distance = (TIP - PETAL) * radius
    repeat(PETALS) { index ->
        val middle = (index * 2f / PETALS - 0.5f) * PI.toFloat()
        val center = Offset(cos(middle), sin(middle)) * distance
        fun angleTo(notch: Float): Float {
            val point = Offset(cos(notch), sin(notch)) * (NOTCH * radius) - center
            return Math.toDegrees(atan2(point.y, point.x).toDouble()).toFloat()
        }
        val start = angleTo(middle - PI.toFloat() / PETALS)
        val sweep = ((angleTo(middle + PI.toFloat() / PETALS) - start) % 360f + 360f) % 360f
        arcTo(Rect(center, petal), start, sweep, forceMoveTo = false)
    }
    close()
}

private fun paperPlane(radius: Float): Path = Path().apply {
    listOf(-0.5f to -0.02f, 0.52f to -0.44f, 0.34f to 0.46f, 0.03f to 0.22f, -0.14f to 0.4f, -0.17f to 0.1f)
        .forEachIndexed { index, (x, y) -> if (index == 0) moveTo(x * radius, y * radius) else lineTo(x * radius, y * radius) }
    close()
}

private const val PETALS = 8
private const val PETAL = 0.446f
private const val TIP = 1.094f
private const val NOTCH = 0.97f

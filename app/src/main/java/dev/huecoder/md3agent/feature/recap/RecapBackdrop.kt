package dev.huecoder.md3agent.feature.recap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import dev.huecoder.md3agent.data.settings.AgentShape
import dev.huecoder.md3agent.ui.avatar.polygon
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class BackdropPose(
    val ground: Morph,
    val progress: Float,
    val groundX: Float,
    val groundY: Float,
    val groundTurn: Float,
    val ballX: Float,
    val ballY: Float,
    val ballTurn: Float,
)

class Touch(val gap: Float, val x: Float)

object BackdropMath {
    private class Hit(val x: Float, val y: Float, val turn: Float, val push: Float, val kick: Float, val nextX: Float, val spin: Float)

    val ball = Morph(AgentShape.COOKIE_12.polygon, AgentShape.COOKIE_12.polygon)
    private val grounds = listOf(AgentShape.COOKIE_7, AgentShape.PENTAGON, AgentShape.COOKIE_7, AgentShape.CLOVER_4, AgentShape.COOKIE_7, AgentShape.COOKIE_4)
    private val morphs = grounds.indices.map { Morph(grounds[it].polygon, grounds[(it + 1) % grounds.size].polygon) }
    private val hits = ArrayList<Hit>()

    fun pose(seconds: Float): BackdropPose {
        val index = floor(seconds / BOUNCE_SECONDS).toInt()
        val elapsed = seconds - index * BOUNCE_SECONDS
        val phase = elapsed / BOUNCE_SECONDS
        val from = hit(index)
        val to = hit(index + 1)
        val drop = (1f - 2f * phase) * (1f - 2f * phase)
        val recoil = exp(-RECOIL_DECAY * elapsed) * sin(RECOIL_SPEED * elapsed)
        val landing = if (phase < 0.5f) from.y else to.y
        val morphing = min(1f, elapsed / MORPH_SECONDS)
        return BackdropPose(
            ground = morphs[index % morphs.size],
            progress = morphing * morphing * (3f - 2f * morphing),
            groundX = GROUND_X + from.push * SIDE_RECOIL * recoil,
            groundY = GROUND_Y + RECOIL * recoil,
            groundTurn = groundTurn(seconds) + from.kick * KICK_TURN * recoil,
            ballX = from.x + (to.x - from.x) * phase,
            ballY = REST_Y + (landing - REST_Y) * drop,
            ballTurn = from.turn + from.spin * elapsed,
        )
    }

    private fun hit(index: Int): Hit {
        while (hits.size <= index) {
            val number = hits.size
            val previous = hits.lastOrNull()
            val x = previous?.nextX ?: FIRST_X
            val turn = previous?.let { it.turn + it.spin * BOUNCE_SECONDS } ?: 0f
            val touch = touch(
                outline(ball.asCubics(0f), BALL_SIZE, turn, x, 0f),
                outline(morphs[number % morphs.size].asCubics(0f), GROUND_SIZE, groundTurn(number * BOUNCE_SECONDS), GROUND_X, GROUND_Y),
            )
            val push = ((touch.x - x) / BALL_RADIUS).coerceIn(-1f, 1f)
            val next = (x - (if (push == 0f) MIN_PUSH else push) * SIDE_JUMP).coerceIn(LEFT_LIMIT, RIGHT_LIMIT)
            hits += Hit(
                x = x,
                y = touch.gap,
                turn = turn,
                push = push,
                kick = ((touch.x - GROUND_X) / (GROUND_SIZE / 2f)).coerceIn(-1f, 1f),
                nextX = next,
                spin = BASE_SPIN + (next - x) / BALL_RADIUS * ROLL,
            )
        }
        return hits[index]
    }

    private fun groundTurn(seconds: Float) = GROUND_TILT - seconds * GROUND_SPIN

    internal fun gap(pose: BackdropPose): Float = touch(
        outline(ball.asCubics(0f), BALL_SIZE, pose.ballTurn, pose.ballX, pose.ballY),
        outline(pose.ground.asCubics(pose.progress), GROUND_SIZE, pose.groundTurn, pose.groundX, pose.groundY),
    ).gap

    private fun outline(cubics: List<Cubic>, size: Float, turn: Float, x: Float, y: Float): List<Offset> {
        val cosine = cos(turn)
        val sine = sin(turn)
        return cubics.flatMap { cubic ->
            (1..SAMPLES).map { step ->
                val t = step / SAMPLES.toFloat()
                val px = (bezier(t, cubic.anchor0X, cubic.control0X, cubic.control1X, cubic.anchor1X) - CENTER) * size
                val py = (bezier(t, cubic.anchor0Y, cubic.control0Y, cubic.control1Y, cubic.anchor1Y) - CENTER) * size
                Offset(x + px * cosine - py * sine, y + px * sine + py * cosine)
            }
        }
    }

    private fun touch(upper: List<Offset>, lower: List<Offset>): Touch {
        val bottom = edge(upper, lowest = true)
        val top = edge(lower, lowest = false)
        var gap = Float.MAX_VALUE
        var at = 0
        for (column in bottom.indices) {
            if (bottom[column].isNaN() || top[column].isNaN()) continue
            val distance = top[column] - bottom[column]
            if (distance < gap) {
                gap = distance
                at = column - COLUMN_OFFSET
            }
        }
        return Touch(gap - STROKE, at.toFloat())
    }

    private fun edge(points: List<Offset>, lowest: Boolean): FloatArray {
        val columns = FloatArray(COLUMNS) { Float.NaN }
        points.forEachIndexed { index, a ->
            val b = points[(index + 1) % points.size]
            var x = ceil(min(a.x, b.x)).toInt()
            while (x <= max(a.x, b.x)) {
                val column = x + COLUMN_OFFSET
                if (column in columns.indices) {
                    val y = if (abs(b.x - a.x) < EPSILON) a.y else a.y + (b.y - a.y) * (x - a.x) / (b.x - a.x)
                    val known = columns[column]
                    columns[column] = if (known.isNaN()) y else if (lowest) max(known, y) else min(known, y)
                }
                x++
            }
        }
        return columns
    }

    private fun bezier(t: Float, p0: Float, p1: Float, p2: Float, p3: Float): Float {
        val u = 1f - t
        return u * u * u * p0 + 3 * u * u * t * p1 + 3 * u * t * t * p2 + t * t * t * p3
    }

    const val BOUNCE_SECONDS = 3f
    const val BALL_SIZE = 286f
    const val GROUND_SIZE = 700f
    const val CENTER = 0.5f
    const val STROKE = 4f
    private const val BALL_RADIUS = BALL_SIZE / 2f
    private const val GROUND_X = 150f
    private const val GROUND_Y = 742f
    private const val GROUND_TILT = 0.35f
    private const val GROUND_SPIN = 0.045f
    private const val REST_Y = 54f
    private const val FIRST_X = 214f
    private const val LEFT_LIMIT = 120f
    private const val RIGHT_LIMIT = 246f
    private const val MIN_PUSH = 0.1f
    private const val SIDE_JUMP = 230f
    private const val BASE_SPIN = -0.12f
    private const val ROLL = 0.45f
    private const val RECOIL = 230f
    private const val SIDE_RECOIL = 90f
    private const val KICK_TURN = 0.22f
    private const val RECOIL_DECAY = 5.5f
    private const val RECOIL_SPEED = 8f
    private const val MORPH_SECONDS = 0.6f
    private const val SAMPLES = 8
    private const val COLUMNS = 1200
    private const val COLUMN_OFFSET = 400
    private const val EPSILON = 1e-6f
}

@Composable
fun RecapBackdrop(modifier: Modifier = Modifier) {
    var seconds by remember { mutableFloatStateOf(START_SECONDS) }
    val ballColor = MaterialTheme.colorScheme.primary.copy(alpha = BALL_ALPHA)
    val groundColor = MaterialTheme.colorScheme.onSurface.copy(alpha = GROUND_ALPHA)
    val ballPath = remember { Path() }
    val groundPath = remember { Path() }
    LaunchedEffect(Unit) {
        val started = withFrameNanos { it }
        while (true) withFrameNanos { seconds = START_SECONDS + (it - started) / NANOS_PER_SECOND }
    }
    Canvas(modifier.fillMaxSize()) {
        val pose = BackdropMath.pose(seconds)
        pose.ground.toPath(pose.progress, groundPath)
        outline(groundPath, pose.groundX, pose.groundY, pose.groundTurn, BackdropMath.GROUND_SIZE, groundColor)
        BackdropMath.ball.toPath(0f, ballPath)
        outline(ballPath, pose.ballX, pose.ballY, pose.ballTurn, BackdropMath.BALL_SIZE, ballColor)
    }
}

private fun DrawScope.outline(path: Path, x: Float, y: Float, turn: Float, size: Float, color: Color) {
    val side = size.dp.toPx()
    val left = x.dp.toPx()
    val top = y.dp.toPx()
    withTransform({
        translate(left, top)
        rotate(Math.toDegrees(turn.toDouble()).toFloat(), Offset.Zero)
        scale(side, side, Offset.Zero)
        translate(-BackdropMath.CENTER, -BackdropMath.CENTER)
    }) {
        drawPath(path, color, style = Stroke(width = BackdropMath.STROKE / size, join = StrokeJoin.Round))
    }
}

private const val START_SECONDS = 1.1f
private const val BALL_ALPHA = 0.45f
private const val GROUND_ALPHA = 0.26f
private const val NANOS_PER_SECOND = 1_000_000_000f

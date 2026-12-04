package dev.huecoder.md3agent.feature.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Eco
import dev.huecoder.md3agent.data.settings.HeaderDecoration
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal enum class DecorKind { SNOW, LEAVES, PETALS }

internal fun HeaderDecoration.resolve(month: Int): DecorKind? = when (this) {
    HeaderDecoration.OFF -> null
    HeaderDecoration.SNOW -> DecorKind.SNOW
    HeaderDecoration.LEAVES -> DecorKind.LEAVES
    HeaderDecoration.PETALS -> DecorKind.PETALS
    HeaderDecoration.AUTO -> when (month) {
        in WINTER_MONTHS -> DecorKind.SNOW
        in SPRING_MONTHS -> DecorKind.PETALS
        in AUTUMN_MONTHS -> DecorKind.LEAVES
        else -> null
    }
}

@Composable
internal fun HeaderDecorationLayer(setting: HeaderDecoration, modifier: Modifier = Modifier) {
    val kind = remember(setting) { setting.resolve(LocalDate.now().monthValue) } ?: return
    DecorationCanvas(kind, modifier)
}

@Composable
private fun DecorationCanvas(kind: DecorKind, modifier: Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE
    val particles = remember(kind) { particleBatch(kind) }
    val palette = decorPalette(kind, dark)
    val sprites = Sprites(
        snow = remember(palette) { softDotBrush(palette.first()) },
        leaf = rememberVectorPainter(MaterialSymbols.Rounded.Eco),
        petal = remember { petalPath() },
    )
    val time = rememberInfiniteTransition(label = "header_decoration").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(LOOP_MILLIS, easing = LinearEasing)),
        label = "header_decoration_time",
    )
    Canvas(modifier) {
        val zone = size.height + ZONE_OVERSHOOT.toPx()
        particles.forEach { drawParticle(it, kind, time.value, zone, palette, sprites) }
    }
}

private class Sprites(val snow: Brush, val leaf: Painter, val petal: Path)

private class Tier(val sizeDp: Float, val cycles: Int, val alpha: Float, val softness: Float = 0f)

private class KindSpec(
    val count: Int,
    val tierPool: List<Int>,
    val tiers: List<Tier>,
    val sizeJitter: ClosedFloatingPointRange<Float>,
    val swayDp: ClosedFloatingPointRange<Float>,
)

private class Particle(
    val xFraction: Float,
    val phase: Float,
    val cycles: Int,
    val swayCycles: Int,
    val swayPhase: Float,
    val swayDp: Float,
    val sizeDp: Float,
    val alpha: Float,
    val softness: Float,
    val colorIndex: Int,
    val tilt: Float,
    val rock: Float,
    val rockCycles: Int,
    val rockPhase: Float,
    val spinTurns: Int,
    val flipCycles: Int,
    val flipPhase: Float,
    val twinklePhase: Float,
)

private val SPECS = mapOf(
    DecorKind.SNOW to KindSpec(
        count = 42,
        tierPool = listOf(0, 0, 0, 1, 1, 2),
        tiers = listOf(Tier(2.3f, 1, 0.6f, 0.25f), Tier(3.4f, 1, 0.9f, 0.35f), Tier(5f, 2, 0.65f, 0.75f)),
        sizeJitter = 0.9f..1.15f,
        swayDp = 1.3f..3.3f,
    ),
    DecorKind.LEAVES to KindSpec(
        count = 13,
        tierPool = listOf(0, 1, 1, 2),
        tiers = listOf(Tier(10.5f, 1, 0.6f), Tier(14f, 1, 0.82f), Tier(18f, 2, 0.78f)),
        sizeJitter = 0.92f..1.08f,
        swayDp = 4f..7.3f,
    ),
    DecorKind.PETALS to KindSpec(
        count = 20,
        tierPool = listOf(0, 1, 1, 2),
        tiers = listOf(Tier(7.5f, 1, 0.6f), Tier(10f, 1, 0.8f), Tier(13f, 2, 0.78f)),
        sizeJitter = 0.9f..1.1f,
        swayDp = 3.3f..6f,
    ),
)

private fun Random.between(range: ClosedFloatingPointRange<Float>): Float =
    range.start + nextFloat() * (range.endInclusive - range.start)

private fun particleBatch(kind: DecorKind): List<Particle> {
    val spec = SPECS.getValue(kind)
    val random = Random(BATCH_SEED + kind.ordinal)
    return List(spec.count) {
        val tier = spec.tiers[spec.tierPool.random(random)]
        Particle(
            xFraction = random.nextFloat(),
            phase = random.nextFloat(),
            cycles = tier.cycles,
            swayCycles = SWAY_CYCLES.random(random),
            swayPhase = random.nextFloat(),
            swayDp = random.between(spec.swayDp),
            sizeDp = tier.sizeDp * random.between(spec.sizeJitter),
            alpha = tier.alpha,
            softness = tier.softness,
            colorIndex = random.nextInt(MAX_PALETTE_SIZE),
            tilt = random.nextFloat() * FULL_TURN,
            rock = random.between(ROCK_DEGREES),
            rockCycles = ROCK_CYCLES.random(random),
            rockPhase = random.nextFloat(),
            spinTurns = SPIN_TURNS.random(random),
            flipCycles = FLIP_CYCLES.random(random),
            flipPhase = random.nextFloat(),
            twinklePhase = random.nextFloat(),
        )
    }
}

private fun DrawScope.drawParticle(
    particle: Particle,
    kind: DecorKind,
    time: Float,
    zone: Float,
    palette: List<Color>,
    sprites: Sprites,
) {
    val progress = (particle.cycles * time + particle.phase) % 1f
    val alpha = particle.alpha * smoothstep(0f, FADE_IN_END, progress) * (1f - smoothstep(FADE_OUT_START, FADE_OUT_END, progress))
    if (alpha <= MIN_VISIBLE_ALPHA) return
    val sizePx = particle.sizeDp.dp.toPx()
    val sway = particle.swayDp.dp.toPx() * sin(TAU * (particle.swayCycles * time + particle.swayPhase))
    val x = particle.xFraction * size.width + sway
    val y = -sizePx + progress * (zone + 2 * sizePx)
    when (kind) {
        DecorKind.SNOW -> drawSnow(particle, time, x, y, alpha, sprites.snow)
        DecorKind.LEAVES -> drawLeaf(particle, time, x, y, alpha, palette, sprites.leaf)
        DecorKind.PETALS -> drawPetal(particle, time, x, y, alpha, palette, sprites.petal)
    }
}

private fun DrawScope.drawSnow(particle: Particle, time: Float, x: Float, y: Float, alpha: Float, brush: Brush) {
    val radius = particle.sizeDp.dp.toPx() / 2f * (SNOW_BASE_SCALE + SNOW_SOFT_SCALE * particle.softness) * SNOW_REACH
    val twinkle = TWINKLE_BASE + TWINKLE_DEPTH * sin(TAU * (particle.swayCycles * time + particle.twinklePhase))
    withTransform({
        translate(x, y)
        scale(radius / SNOW_BRUSH_RADIUS, radius / SNOW_BRUSH_RADIUS, pivot = Offset.Zero)
    }) {
        drawCircle(brush, radius = SNOW_BRUSH_RADIUS, center = Offset.Zero, alpha = (alpha * twinkle).coerceIn(0f, 1f))
    }
}

private fun DrawScope.drawLeaf(
    particle: Particle,
    time: Float,
    x: Float,
    y: Float,
    alpha: Float,
    palette: List<Color>,
    painter: Painter,
) {
    val flip = flipFactor(particle, time)
    val side = LEAF_DRAW_DP.dp.toPx()
    val centre = Offset(side / 2f, side / 2f)
    val sizeScale = particle.sizeDp / LEAF_DRAW_DP
    withTransform({
        translate(x - centre.x, y - centre.y)
        rotate(angleOf(particle, time), pivot = centre)
        scale(sizeScale * flip, sizeScale, pivot = centre)
    }) {
        with(painter) { draw(Size(side, side), alpha = alpha, colorFilter = ColorFilter.tint(shadedColor(particle, palette, flip))) }
    }
}

private fun DrawScope.drawPetal(
    particle: Particle,
    time: Float,
    x: Float,
    y: Float,
    alpha: Float,
    palette: List<Color>,
    path: Path,
) {
    val flip = flipFactor(particle, time)
    val sizePx = particle.sizeDp.dp.toPx()
    withTransform({
        translate(x, y)
        rotate(angleOf(particle, time), pivot = Offset.Zero)
        scale(sizePx * flip, sizePx, pivot = Offset.Zero)
    }) {
        drawPath(path, shadedColor(particle, palette, flip), alpha = alpha)
    }
}

private fun flipFactor(particle: Particle, time: Float): Float =
    FLIP_MIN + (1f - FLIP_MIN) * abs(cos(TAU * (particle.flipCycles * time + particle.flipPhase)))

private fun angleOf(particle: Particle, time: Float): Float =
    particle.tilt +
        particle.rock * sin(TAU * (particle.rockCycles * time + particle.rockPhase)) +
        particle.spinTurns * FULL_TURN * time

private fun shadedColor(particle: Particle, palette: List<Color>, flip: Float): Color {
    val base = palette[particle.colorIndex % palette.size]
    val shade = SHADE_BASE + (1f - SHADE_BASE) * flip
    return Color(base.red * shade, base.green * shade, base.blue * shade)
}

private fun smoothstep(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun softDotBrush(color: Color): Brush = Brush.radialGradient(
    colorStops = SOFT_DOT_STOPS.map { (stop, alpha) -> stop to color.copy(alpha = alpha) }.toTypedArray(),
    center = Offset.Zero,
    radius = SNOW_BRUSH_RADIUS,
)

private fun petalPath(): Path {
    val outline = (0 until PETAL_SMOOTHING_ROUNDS).fold(PETAL_OUTLINE) { current, _ ->
        current.indices.flatMap { index ->
            val from = current[index]
            val to = current[(index + 1) % current.size]
            listOf(lerp(from, to, CHAIKIN_NEAR), lerp(from, to, CHAIKIN_FAR))
        }
    }
    return Path().apply {
        outline.forEachIndexed { index, point ->
            val scaled = Offset(point.x * PETAL_HALF_WIDTH, point.y * PETAL_HALF_HEIGHT)
            if (index == 0) moveTo(scaled.x, scaled.y) else lineTo(scaled.x, scaled.y)
        }
        close()
    }
}

private fun decorPalette(kind: DecorKind, dark: Boolean): List<Color> = when (kind) {
    DecorKind.SNOW -> if (dark) SNOW_DARK else SNOW_LIGHT
    DecorKind.LEAVES -> if (dark) LEAVES_DARK else LEAVES_LIGHT
    DecorKind.PETALS -> if (dark) PETALS_DARK else PETALS_LIGHT
}

private val SNOW_DARK = listOf(Color(0xFFFFFFFF))
private val SNOW_LIGHT = listOf(Color(0xFF5C8ACD))
private val LEAVES_DARK = listOf(Color(0xFFF2A65A), Color(0xFFE8834A), Color(0xFFD9A441), Color(0xFFC9663A), Color(0xFFF5C77E))
private val LEAVES_LIGHT = listOf(Color(0xFFA8480F), Color(0xFFC96A12), Color(0xFF8A3B12), Color(0xFFB8860B), Color(0xFF9C5A14))
private val PETALS_DARK = listOf(Color(0xFFF8BBD0), Color(0xFFF48FB1), Color(0xFFFCE4EC), Color(0xFFF6A5C0))
private val PETALS_LIGHT = listOf(Color(0xFFE26B94), Color(0xFFEC8DB0), Color(0xFFD4547F), Color(0xFFF0A3BF))

private val PETAL_OUTLINE = listOf(
    Offset(0f, 1f), Offset(-0.55f, 0.35f), Offset(-0.7f, -0.35f), Offset(-0.42f, -0.92f), Offset(-0.12f, -0.78f),
    Offset(0f, -0.6f), Offset(0.12f, -0.78f), Offset(0.42f, -0.92f), Offset(0.7f, -0.35f), Offset(0.55f, 0.35f),
)
private val SOFT_DOT_STOPS = listOf(0f to 1f, 0.25f to 0.78f, 0.5f to 0.37f, 0.75f to 0.1f, 1f to 0f)

private val WINTER_MONTHS = listOf(12, 1, 2)
private val SPRING_MONTHS = listOf(3, 4, 5)
private val AUTUMN_MONTHS = listOf(9, 10, 11)

private val SWAY_CYCLES = listOf(2, 3, 3)
private val ROCK_CYCLES = listOf(3, 4)
private val FLIP_CYCLES = listOf(3, 4)
private val SPIN_TURNS = listOf(-1, 0, 1)
private val ROCK_DEGREES = 18f..32f
private val ZONE_OVERSHOOT = 14.dp

private const val LOOP_MILLIS = 18_000
private const val BATCH_SEED = 11
private const val MAX_PALETTE_SIZE = 6
private const val TAU = 6.2831855f
private const val FULL_TURN = 360f
private const val DARK_LUMINANCE = 0.5f
private const val FADE_IN_END = 0.12f
private const val FADE_OUT_START = 0.62f
private const val FADE_OUT_END = 0.99f
private const val MIN_VISIBLE_ALPHA = 0.01f
private const val SNOW_BRUSH_RADIUS = 100f
private const val SNOW_BASE_SCALE = 0.8f
private const val SNOW_SOFT_SCALE = 0.5f
private const val SNOW_REACH = 2f
private const val TWINKLE_BASE = 0.88f
private const val TWINKLE_DEPTH = 0.12f
private const val FLIP_MIN = 0.3f
private const val SHADE_BASE = 0.8f
private const val LEAF_DRAW_DP = 20f
private const val PETAL_HALF_WIDTH = 0.42f
private const val PETAL_HALF_HEIGHT = 0.46f
private const val PETAL_SMOOTHING_ROUNDS = 4
private const val CHAIKIN_NEAR = 0.25f
private const val CHAIKIN_FAR = 0.75f

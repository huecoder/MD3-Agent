package dev.huecoder.md3agent.feature.recap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_forward
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentShape
import dev.huecoder.md3agent.ui.avatar.BotAvatar
import kotlin.math.PI

const val STAGE_WIDTH = 360
const val STAGE_HEIGHT = 780
const val MARGIN = 16
const val CONTENT = STAGE_WIDTH - 2 * MARGIN

fun Modifier.place(x: Number, y: Number, width: Number? = null, height: Number? = null): Modifier {
    val moved = offset(x.toFloat().dp, y.toFloat().dp)
    return when {
        width != null && height != null -> moved.size(width.toFloat().dp, height.toFloat().dp)
        width != null -> moved.width(width.toFloat().dp)
        else -> moved
    }
}

@Composable
fun Wide(text: String, at: Int, x: Number, y: Number, width: Number, height: Number, color: Color) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val clock = LocalRecapClock.current
    remember(clock, at) { clock.beat(at) }
    val line = remember(text, width, height, density) {
        with(density) { WideType.line(context, text, width.toFloat().dp.toPx(), height.toFloat().dp.toPx()) }
    }
    val letters = remember(line) { line.letters.map { it.asComposePath() } }
    Canvas(Modifier.place(x, y, width, height).semantics { contentDescription = text }) {
        val bottom = size.height - line.height
        letters.forEachIndexed { index, letter ->
            val elapsed = clock.now - at - index * LETTER_DELAY_MS
            if (elapsed <= 0f) return@forEachIndexed
            val settled = RecapSpring.settle(elapsed)
            translate(top = bottom + (1f - settled) * line.height * LETTER_RISE) { drawPath(letter, color, alpha = RecapSpring.fade(elapsed)) }
        }
    }
}

@Composable
fun WideStack(texts: List<String>, at: Int, x: Int, y: Number, width: Int, height: Int, gap: Int, color: Color, step: Int = 120): Float {
    val context = LocalContext.current
    val density = LocalDensity.current
    val rows = remember(texts, width, height, density) {
        with(density) { WideType.stack(context, texts, width.dp.toPx(), height.dp.toPx(), gap.dp.toPx()).map { WideRow(it.text, it.top.toDp().value, it.height.toDp().value) } }
    }
    rows.forEachIndexed { index, row -> Wide(row.text, at + index * step, x, y.toFloat() + row.top, width, row.height, color) }
    return y.toFloat() + (rows.lastOrNull()?.let { it.top + it.height } ?: 0f)
}

@Composable
fun rememberBrokenWords(words: List<String>, width: Int, height: Int, gap: Int): List<String> {
    val context = LocalContext.current
    val density = LocalDensity.current
    return remember(words, width, height, density) { with(density) { WideType.breakWords(context, words, width.dp.toPx(), height.dp.toPx(), gap.dp.toPx()) } }
}

@Composable
fun Label(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Int = 24,
    smallest: Int = 15,
    lines: Int = 1,
    weight: FontWeight = FontWeight.Bold,
    align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge.copy(color = color, fontSize = size.sp, lineHeight = LINE_HEIGHT_EM, fontWeight = weight, textAlign = align, letterSpacing = 0.sp),
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = smallest.sp, maxFontSize = size.sp, stepSize = 1.sp),
    )
}

@Composable
fun Caption(text: String, at: Int, y: Number, color: Color, x: Int = MARGIN, width: Int = CONTENT) =
    Label(text, color, Modifier.place(x, y, width, CAPTION_HEIGHT).rise(at))

@Composable
fun RecapCard(at: Int, x: Int, y: Number, width: Int, height: Int, color: Color, corner: Int = 32, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.place(x, y, width, height).rise(at, distance = 96.dp, fromScale = 0.92f).clip(RoundedCornerShape(corner.dp)).background(color),
        content = content,
    )
}

@Composable
fun GrowingBar(at: Int, share: Float, color: Color, track: Color, modifier: Modifier, corner: Int) {
    val clock = LocalRecapClock.current
    Box(modifier.clip(RoundedCornerShape(corner.dp)).background(track)) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0.02f, 1f)).graphicsLayer { translationX = (RecapSpring.settle(clock.now - at) - 1f) * size.width }
                .clip(RoundedCornerShape(corner.dp)).background(color),
        )
    }
}

class Glance(val at: Int, val x: Int, val y: Int)

val ToUser: (Int) -> Glance = { Glance(it, Int.MIN_VALUE, 0) }

@Composable
fun RecapBot(
    tone: RecapTone,
    x: Number,
    y: Number,
    size: Int,
    modifier: Modifier = Modifier,
    profile: AgentProfile = LocalRecapAgent.current,
    onCard: Boolean = false,
    at: Int = 0,
    glances: List<Glance> = emptyList(),
    dance: IntRange? = null,
    hops: List<Int> = emptyList(),
    happy: IntRange? = null,
    wanderAfter: Int? = null,
    interactive: Boolean = true,
    turn: () -> Float = { 0f },
) {
    val clock = LocalRecapClock.current
    val look by remember(clock, glances) { derivedStateOf { glances.lastOrNull { clock.now >= it.at } } }
    val dancing by remember(clock, dance) { derivedStateOf { dance != null && clock.now.toInt() in dance } }
    val smiling by remember(clock, happy) { derivedStateOf { happy != null && clock.now.toInt() in happy } }
    val wandering by remember(clock, wanderAfter) { derivedStateOf { wanderAfter != null && clock.now >= wanderAfter } }
    val target = look?.takeIf { it.x != Int.MIN_VALUE }?.let { glance ->
        val way = Offset(glance.x - x.toFloat(), glance.y - y.toFloat())
        if (way.getDistance() < 1f) Offset.Zero else way / way.getDistance()
    } ?: Offset.Zero
    val body = if (onCard) tone.ink else tone.text
    val eyes = if (onCard) tone.container else tone.face
    BotAvatar(
        isWorking = dancing,
        restShape = if (profile.shape == AgentShape.CIRCLE) AgentShape.COOKIE_9 else profile.shape,
        workingShapes = profile.workingShapes,
        size = size.dp,
        bodyColor = body,
        eyeColor = eyes,
        punchable = interactive,
        lookAt = target,
        wandering = wandering,
        happy = smiling,
        turn = turn,
        modifier = modifier.place(x.toFloat() - size / 2f, y.toFloat() - size / 2f).graphicsLayer {
            val grown = RecapSpring.settle(clock.now - at)
            val scale = if (at == 0) 1f else grown
            scaleX = scale
            scaleY = scale
            translationY = hops.sumOf { RecapSpring.hop(clock.now - it, HOP_SHARE * size.dp.toPx()).toDouble() }.toFloat()
        },
    )
}

val LocalRecapAgent = compositionLocalOf { AgentProfile() }

@Composable
fun BigButton(
    text: String,
    at: Int,
    onClick: () -> Unit,
    tone: RecapTone,
    modifier: Modifier = Modifier,
    icon: ImageVector = MaterialSymbols.Rounded.Arrow_forward,
    x: Int = MARGIN,
    width: Int = CONTENT,
) {
    val clock = LocalRecapClock.current
    val isReady by clock.passed(at)
    Row(
        modifier.place(x, BUTTON_TOP, width, BUTTON_HEIGHT).rise(at, distance = 60.dp).clip(CircleShape).background(tone.text)
            .clickable(enabled = isReady, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(text, tone.face, Modifier.weight(1f, fill = false), size = 23)
        Icon(icon, contentDescription = null, tint = tone.face, modifier = Modifier.size(26.dp))
    }
}

const val HALF_TURN = PI.toFloat()
const val CAPTION_HEIGHT = 32
const val BUTTON_TOP = 684
const val BUTTON_HEIGHT = 72
private const val LETTER_DELAY_MS = 35f
private const val LETTER_RISE = 0.6f
private const val HOP_SHARE = 0.28f
private val LINE_HEIGHT_EM = 1.25.em

package dev.huecoder.md3agent.feature.recap

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Featured_seasonal_and_gifts
import dev.huecoder.md3agent.R
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun RecapGift(isSeen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "gift")
    val cycle by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(CYCLE_MS, easing = LinearEasing), RepeatMode.Restart), label = "giftCycle")
    val container = MaterialTheme.colorScheme.secondaryContainer
    Box(
        modifier.size(48.dp).drawWithContent {
            drawContent()
            if (!isSeen) {
                sparkle(Offset(3.dp.toPx(), 5.dp.toPx()), 6.dp.toPx(), cycle * 2f)
                sparkle(Offset(45.dp.toPx(), 9.dp.toPx()), 4.5.dp.toPx(), cycle * 2f + 0.35f)
                sparkle(Offset(7.dp.toPx(), 43.dp.toPx()), 4.dp.toPx(), cycle * 2f + 0.65f)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .graphicsLayer {
                    if (isSeen) return@graphicsLayer
                    val shake = ((cycle - SHAKE_FROM) / SHAKE_LENGTH).coerceIn(0f, 1f)
                    rotationZ = sin(shake * 4 * PI.toFloat()) * (1f - shake) * SHAKE_DEGREES
                    val swell = 1f + sin(shake * PI.toFloat()) * SHAKE_SWELL
                    scaleX = swell
                    scaleY = swell
                }
                .clip(RoundedCornerShape(14.dp))
                .background(container)
                .drawWithContent {
                    drawContent()
                    val sheen = (cycle - SHEEN_FROM) / SHEEN_LENGTH
                    if (!isSeen && sheen in 0f..1f) {
                        val x = size.width * (sheen * 2f - 0.5f)
                        val band = size.width * 0.35f
                        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent), Offset(x - band, 0f), Offset(x + band, size.height * 0.4f)))
                    }
                }
                .clickable(onClickLabel = stringResource(R.string.recap_gift), role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MaterialSymbols.Rounded.Featured_seasonal_and_gifts,
                contentDescription = stringResource(R.string.recap_gift),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

private fun DrawScope.sparkle(center: Offset, radius: Float, phase: Float) {
    val size = radius * sin((phase % 1f) * PI.toFloat())
    val waist = size * SPARKLE_WAIST
    val path = Path().apply {
        moveTo(center.x, center.y - size)
        lineTo(center.x + waist, center.y - waist)
        lineTo(center.x + size, center.y)
        lineTo(center.x + waist, center.y + waist)
        lineTo(center.x, center.y + size)
        lineTo(center.x - waist, center.y + waist)
        lineTo(center.x - size, center.y)
        lineTo(center.x - waist, center.y - waist)
        close()
    }
    drawPath(path, SparkleColor)
}

private val SparkleColor = Color(0xFFFFD45C)
private const val CYCLE_MS = 4_500
private const val SHAKE_FROM = 0.7f
private const val SHAKE_LENGTH = 0.22f
private const val SHAKE_DEGREES = 11f
private const val SHAKE_SWELL = 0.1f
private const val SHEEN_FROM = 0.6f
private const val SHEEN_LENGTH = 0.22f
private const val SPARKLE_WAIST = 0.22f

package dev.huecoder.md3agent.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.feature.chat.ChatItem
import dev.huecoder.md3agent.feature.chat.ReplyPart
import dev.huecoder.md3agent.ui.components.ShimmerText
import dev.huecoder.md3agent.ui.text.UiText
import dev.huecoder.md3agent.ui.text.asString

internal sealed interface Peek {
    data class Answer(val markdown: String, val live: Boolean) : Peek

    data object Waiting : Peek

    data class Failure(val message: UiText) : Peek

    companion object {
        fun of(messages: List<ChatItem>): Peek? {
            val reply = messages.lastOrNull() as? ChatItem.Reply ?: return null
            val text = reply.parts.filterIsInstance<ReplyPart.Text>().joinToString("\n\n") { it.content }.trim()
            return when {
                text.isNotEmpty() -> Answer(text, reply.isActive)
                reply.isActive -> Waiting
                else -> reply.parts.filterIsInstance<ReplyPart.Error>().lastOrNull()?.let { Failure(it.text) }
            }
        }
    }
}

@Composable
internal fun BoxScope.PeekCard(
    peek: Peek,
    fade: () -> Float,
    active: Boolean,
    onExpand: () -> Unit,
    onHeight: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val innerMax = with(LocalDensity.current) { (PEEK_MAX_HEIGHT - PEEK_PADDING_VERTICAL * 2).roundToPx() }
    var natural by remember { mutableIntStateOf(0) }
    val atTail = (peek as? Peek.Answer)?.live == true
    Surface(
        shape = RoundedCornerShape(PEEK_CORNER),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .wrapContentHeight(Alignment.Bottom, unbounded = true)
            .padding(start = PEEK_SIDE_MARGIN, end = PEEK_SIDE_MARGIN, bottom = PEEK_GAP)
            .fillMaxWidth()
            .graphicsLayer {
                alpha = fade()
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .onSizeChanged { onHeight(it.height) }
            .then(if (active) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onExpand) else Modifier),
    ) {
        Box(
            Modifier
                .heightIn(max = PEEK_MAX_HEIGHT)
                .padding(horizontal = PEEK_PADDING_HORIZONTAL, vertical = PEEK_PADDING_VERTICAL)
                .clipToBounds()
                .fadingEdge(show = natural > innerMax, atTop = atTail, color = colors.surfaceContainer),
        ) {
            Box(
                Modifier
                    .wrapContentHeight(if (atTail) Alignment.Bottom else Alignment.Top, unbounded = true)
                    .onSizeChanged { natural = it.height },
            ) {
                when (peek) {
                    is Peek.Answer -> Text(remember(peek.markdown) { PeekText.plain(peek.markdown) }, style = MaterialTheme.typography.bodyLarge)
                    Peek.Waiting -> ShimmerText(stringResource(R.string.chat_thinking))
                    is Peek.Failure -> Text(peek.message.asString(), color = colors.error, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

internal object PeekText {
    private val image = Regex("!\\[([^\\]]*)]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val fence = Regex("^\\s*```.*$", RegexOption.MULTILINE)
    private val tableRule = Regex("^\\s*\\|?\\s*:?-{2,}:?(\\s*\\|\\s*:?-{2,}:?)*\\s*\\|?\\s*$", RegexOption.MULTILINE)
    private val heading = Regex("^\\s{0,3}#{1,6}\\s+", RegexOption.MULTILINE)
    private val quote = Regex("^\\s{0,3}>\\s?", RegexOption.MULTILINE)
    private val bullet = Regex("^\\s*[-*+]\\s+", RegexOption.MULTILINE)
    private val emphasis = Regex("\\*\\*|__|~~|\\*|`")
    private val gaps = Regex("\\n{3,}")

    fun plain(markdown: String): String = markdown
        .replace(image, "$1")
        .replace(link, "$1")
        .replace(fence, "")
        .replace(tableRule, "")
        .replace(heading, "")
        .replace(quote, "")
        .replace(bullet, "• ")
        .replace(emphasis, "")
        .replace(gaps, "\n\n")
        .trim()
}

private fun Modifier.fadingEdge(show: Boolean, atTop: Boolean, color: Color): Modifier = if (!show) {
    this
} else {
    drawWithContent {
        drawContent()
        val depth = PEEK_FADE_DEPTH.toPx().coerceAtMost(size.height)
        val top = if (atTop) 0f else size.height - depth
        val brush = if (atTop) {
            Brush.verticalGradient(listOf(color, Color.Transparent), startY = 0f, endY = depth)
        } else {
            Brush.verticalGradient(listOf(Color.Transparent, color), startY = top, endY = size.height)
        }
        drawRect(brush, topLeft = Offset(0f, top), size = Size(size.width, depth))
    }
}

internal val PEEK_GAP = 8.dp
internal val PEEK_FALLBACK_HEIGHT = 72.dp
private val PEEK_MAX_HEIGHT = 168.dp
private val PEEK_CORNER = 28.dp
private val PEEK_SIDE_MARGIN = 20.dp
private val PEEK_PADDING_HORIZONTAL = 20.dp
private val PEEK_PADDING_VERTICAL = 14.dp
private val PEEK_FADE_DEPTH = 36.dp

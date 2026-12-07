package dev.huecoder.md3agent.feature.chat

import android.content.ClipData
import android.os.PersistableBundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Format_quote
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.text.QuoteMarks
import dev.huecoder.md3agent.ui.text.QuotePill

val LocalQuoteSink = staticCompositionLocalOf<((String) -> Unit)?> { null }

val LocalQuoteJump = staticCompositionLocalOf<((quote: String, fromId: String) -> Boolean)?> { null }

object QuoteSource {
    private val LINK_TARGET = Regex("""\]\([^)]*\)""")

    private fun flat(text: String): String = buildString {
        for (char in LINK_TARGET.replace(text, "")) if (char.isLetterOrDigit()) append(char.lowercaseChar())
    }

    fun find(messages: List<ChatItem>, quote: String, fromId: String): String? {
        val needle = flat(quote)
        if (needle.isEmpty()) return null
        val end = messages.indexOfFirst { it.id == fromId }.takeIf { it >= 0 } ?: messages.size
        return messages.subList(0, end).asReversed().firstOrNull { item ->
            item is ChatItem.Reply && item.parts.any { it is ReplyPart.Text && flat(it.content).contains(needle) }
        }?.id
    }
}

val QuotePillsOutput = OutputTransformation {
    QuoteMarks.display(asCharSequence()).replacements.asReversed().forEach { (span, shown) -> replace(span.start, span.end, shown) }
}

fun Modifier.quotePills(
    text: () -> CharSequence,
    layout: () -> TextLayoutResult?,
    scroll: ScrollState,
    style: QuotePillStyle,
    onRemove: (QuotePill) -> Unit,
): Modifier = clipToBounds()
    .drawBehind {
        val laidOut = layout() ?: return@drawBehind
        val pills = QuoteMarks.display(text()).pills
        translate(top = -scroll.value.toFloat()) {
            pills.forEach { pill ->
                val bounds = pillBounds(laidOut, pill) ?: return@forEach
                drawRoundRect(style.container, bounds.topLeft, bounds.size, CornerRadius(bounds.height / 2))
                val iconSize = style.iconSizePx
                val iconTop = bounds.center.y - iconSize / 2
                translate(bounds.left + style.iconInsetPx, iconTop) {
                    with(style.quoteIcon) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(style.content)) }
                }
                val close = closeBounds(bounds, style)
                translate(close.left, close.top) {
                    with(style.closeIcon) { draw(close.size, colorFilter = ColorFilter.tint(style.content)) }
                }
            }
        }
    }
    .pointerInput(style) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val laidOut = layout() ?: return@awaitEachGesture
            val point = down.position + Offset(0f, scroll.value.toFloat())
            val hit = QuoteMarks.display(text()).pills.firstOrNull { pill ->
                pillBounds(laidOut, pill)?.let { closeBounds(it, style).inflate(style.touchSlopPx).contains(point) } == true
            } ?: return@awaitEachGesture
            down.consume()
            val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
            up.consume()
            onRemove(hit)
        }
    }

class QuotePillStyle(
    val container: Color,
    val content: Color,
    val quoteIcon: Painter,
    val closeIcon: Painter,
    val iconSizePx: Float,
    val closeSizePx: Float,
    val iconInsetPx: Float,
    val touchSlopPx: Float,
)

@Composable
fun rememberQuotePillStyle(): QuotePillStyle {
    val colors = MaterialTheme.colorScheme
    val quoteIcon = rememberVectorPainter(MaterialSymbols.Rounded.Format_quote)
    val closeIcon = rememberVectorPainter(MaterialSymbols.Rounded.Close)
    val density = LocalDensity.current
    return remember(colors.secondaryContainer, colors.onSecondaryContainer, quoteIcon, closeIcon, density) {
        with(density) {
            QuotePillStyle(
                container = colors.secondaryContainer,
                content = colors.onSecondaryContainer,
                quoteIcon = quoteIcon,
                closeIcon = closeIcon,
                iconSizePx = PILL_ICON_SIZE.toPx(),
                closeSizePx = PILL_CLOSE_SIZE.toPx(),
                iconInsetPx = PILL_ICON_INSET.toPx(),
                touchSlopPx = PILL_TOUCH_SLOP.toPx(),
            )
        }
    }
}

private fun pillBounds(layout: TextLayoutResult, pill: QuotePill): Rect? {
    val length = layout.layoutInput.text.length
    if (pill.visualEnd > length || pill.visualStart >= pill.visualEnd) return null
    val first = layout.getBoundingBox(pill.visualStart)
    val last = layout.getBoundingBox(pill.visualEnd - 1)
    val line = layout.getLineForOffset(pill.visualStart)
    val right = if (layout.getLineForOffset(pill.visualEnd - 1) == line) last.right else layout.getLineRight(line)
    val top = layout.getLineTop(line)
    val bottom = layout.getLineBottom(line)
    val inset = (bottom - top) * LINE_INSET_SHARE
    return Rect(first.left, top + inset, right, bottom - inset)
}

private fun closeBounds(pill: Rect, style: QuotePillStyle): Rect {
    val size = style.closeSizePx
    val left = pill.right - style.iconInsetPx - size
    val top = pill.center.y - size / 2
    return Rect(left, top, left + size, top + size)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuotableSelection(content: @Composable () -> Unit) {
    val sink = LocalQuoteSink.current
    val selection = rememberSelectionState()
    val label = stringResource(R.string.chat_quote)
    val latestSink by rememberUpdatedState(sink)
    SelectionContainer(
        selection,
        Modifier.appendTextContextMenuComponents {
            if (latestSink != null) {
                item(QuoteMenuKey, label) {
                    val quoted = selection.selectedTexts.joinToString("\n") { it.text }.trim()
                    if (quoted.isNotEmpty()) latestSink?.invoke(quoted)
                    selection.clear()
                    close()
                }
            }
        },
    ) { content() }
}

private object QuoteMenuKey

private object QuoteCopyKey

private object QuoteCutKey

private object QuotePasteKey

@Composable
fun Modifier.quoteClipboardMenu(field: TextFieldState, onChanged: (String) -> Unit): Modifier {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copyLabel = stringResource(android.R.string.copy)
    val cutLabel = stringResource(android.R.string.cut)
    val pasteLabel = stringResource(android.R.string.paste)
    val latestOnChanged by rememberUpdatedState(onChanged)
    fun selectedRaw(): String? {
        val range = field.selection
        if (range.collapsed) return null
        return field.text.substring(range.min, range.max).takeIf(QuoteMarks::hasQuotes)
    }
    fun copy(raw: String) {
        val clip = ClipData.newPlainText(CLIP_LABEL, QuoteMarks.plain(raw))
        clip.description.extras = PersistableBundle().apply { putString(RAW_TEXT_KEY, raw) }
        scope.launch { clipboard.setClipEntry(ClipEntry(clip)) }
    }
    fun pastedRaw(): String? {
        val manager = clipboard.nativeClipboard
        val clip = manager.primaryClip ?: return null
        val raw = clip.description?.extras?.getString(RAW_TEXT_KEY) ?: return null
        val shown = clip.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        return raw.takeIf { shown == QuoteMarks.plain(it) }
    }
    return this
        .filterTextContextMenuComponents { component ->
            when (component.key) {
                TextContextMenuKeys.CopyKey, TextContextMenuKeys.CutKey -> selectedRaw() == null
                TextContextMenuKeys.PasteKey -> pastedRaw() == null
                else -> true
            }
        }
        .appendTextContextMenuComponents {
            val raw = selectedRaw()
            if (raw != null) {
                item(QuoteCutKey, cutLabel) {
                    val range = field.selection
                    copy(raw)
                    field.edit { replace(range.min, range.max, "") }
                    latestOnChanged(field.text.toString())
                    close()
                }
                item(QuoteCopyKey, copyLabel) {
                    copy(raw)
                    field.edit { selection = TextRange(field.selection.max) }
                    close()
                }
            }
            val pasted = pastedRaw()
            if (pasted != null) {
                item(QuotePasteKey, pasteLabel) {
                    val range = field.selection
                    field.edit {
                        replace(range.min, range.max, pasted)
                        selection = TextRange(range.min + pasted.length)
                    }
                    latestOnChanged(field.text.toString())
                    close()
                }
            }
        }
}

@Composable
fun rememberQuotedText(
    text: String,
    style: TextStyle,
    container: Color,
    content: Color,
    onQuoteClick: ((String) -> Boolean)? = null,
): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelLarge
    return remember(text, style, container, content, density, labelStyle, onQuoteClick) {
        val spans = QuoteMarks.spans(text)
        val inline = mutableMapOf<String, InlineTextContent>()
        val annotated = buildAnnotatedString {
            var copied = 0
            spans.forEachIndexed { index, span ->
                append(QuoteMarks.withoutStrayMarks(text.substring(copied, span.start)))
                val id = "$QUOTE_INLINE_PREFIX$index"
                val label = QuoteMarks.label(span.quote)
                val labelWidth = measurer.measure(label, labelStyle, maxLines = 1).size.width
                val width = with(density) { (labelWidth + (BUBBLE_ICON_SIZE + BUBBLE_GAP + BUBBLE_PADDING * 2).roundToPx()).toSp() }
                val height = with(density) { BUBBLE_PILL_HEIGHT.toSp() }
                inline[id] = InlineTextContent(Placeholder(width, height, PlaceholderVerticalAlign.TextCenter)) {
                    BubbleQuotePill(label, span.quote.trim(), labelStyle, container, content, onQuoteClick)
                }
                appendInlineContent(id, OPENING_MARK + span.quote.trim() + CLOSING_MARK)
                copied = span.end
            }
            append(QuoteMarks.withoutStrayMarks(text.substring(copied)))
        }
        annotated to inline
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BubbleQuotePill(label: String, quote: String, style: TextStyle, container: Color, content: Color, onQuoteClick: ((String) -> Boolean)?) {
    val tooltip = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { RichTooltip { Text(quote, maxLines = TOOLTIP_MAX_LINES, overflow = TextOverflow.Ellipsis) } },
        state = tooltip,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BUBBLE_GAP),
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(container)
                .clickable {
                    if (onQuoteClick?.invoke(quote) == true) return@clickable
                    if (tooltip.isVisible) tooltip.dismiss() else scope.launch(start = CoroutineStart.UNDISPATCHED) { tooltip.show() }
                }
                .padding(horizontal = BUBBLE_PADDING),
        ) {
            Icon(MaterialSymbols.Rounded.Format_quote, contentDescription = null, tint = content, modifier = Modifier.size(BUBBLE_ICON_SIZE))
            Text(label, style = style, color = content, maxLines = 1)
        }
    }
}

private const val CLIP_LABEL = "md3agent-text"
private const val RAW_TEXT_KEY = "dev.huecoder.md3agent.quotes"
private const val QUOTE_INLINE_PREFIX = "quote-"
private const val OPENING_MARK = "“"
private const val CLOSING_MARK = "”"
private const val TOOLTIP_MAX_LINES = 12
private val BUBBLE_ICON_SIZE = 16.dp
private val BUBBLE_GAP = 4.dp
private val BUBBLE_PADDING = 8.dp
private val BUBBLE_PILL_HEIGHT = 24.dp
private const val LINE_INSET_SHARE = 0.06f
private val PILL_ICON_SIZE = 16.dp
private val PILL_CLOSE_SIZE = 14.dp
private val PILL_ICON_INSET = 4.dp
private val PILL_TOUCH_SLOP = 10.dp

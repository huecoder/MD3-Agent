package dev.huecoder.md3agent.feature.chat

import dev.huecoder.md3agent.ui.components.AnimatedIcon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_upward
import com.composables.icons.materialsymbols.rounded.Attach_file
import com.composables.icons.materialsymbols.rounded.Check
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Mic
import com.composables.icons.materialsymbols.roundedfilled.Stop
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.ui.text.QuoteMarks
import dev.huecoder.md3agent.ui.haptics.clickHaptics
import dev.huecoder.md3agent.ui.haptics.rememberHaptics
import dev.huecoder.md3agent.voice.DictationState

private val InlineShape = RoundedCornerShape(percent = 50)
private val StackedShape = RoundedCornerShape(28.dp)
private val SUGGESTIONS_GAP = 8.dp
private const val MAX_VISIBLE_LINES = 8
private const val SENT_FADE_MS = 160

@Composable
fun ChatInput(
    text: String,
    onTextChange: (String) -> Unit,
    isStreaming: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    attachments: List<Attachment> = emptyList(),
    isImporting: Boolean = false,
    onAttach: (() -> Unit)? = null,
    attachIcon: ImageVector = MaterialSymbols.Rounded.Attach_file,
    attachMenu: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
    onRemoveAttachment: (Attachment) -> Unit = {},
    onPasteImages: ((List<Uri>) -> Unit)? = null,
    dictation: DictationControls? = null,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onLetterTyped: (Offset) -> Unit = {},
    steerable: Boolean = false,
    skills: List<SlashEntry> = emptyList(),
    queue: QueueControls? = null,
) {
    val haptics = rememberHaptics()
    val slashMatches = SlashCommands.matches(text, skills)
    val dictationState = dictation?.state ?: DictationState.Idle
    val isDictating = dictationState != DictationState.Idle
    var liveSeen by remember { mutableStateOf<String?>(null) }
    val liveNow = (dictationState as? DictationState.Recording)?.liveText
    val nextLive = when {
        liveNow != null -> liveNow
        dictationState == DictationState.Transcribing -> liveSeen
        else -> null
    }
    if (nextLive != liveSeen) liveSeen = nextLive
    val typingLive = nextLive != null
    val shownText = if (nextLive != null && nextLive.isNotBlank()) appendDictated(text, nextLive) else text
    val steering = steerable && isStreaming && canSend && !isDictating
    val action = when {
        isStreaming && !steering -> ComposerAction.STOP
        dictationState is DictationState.Recording -> ComposerAction.FINISH_DICTATION
        canSend || dictation == null || dictationState == DictationState.Transcribing -> ComposerAction.SEND
        else -> ComposerAction.DICTATE
    }
    var wrappedAt by remember { mutableStateOf<Int?>(null) }
    val settledAt = ComposerStacking.settle(wrappedAt, shownText)
    if (settledAt != wrappedAt) wrappedAt = settledAt
    val stacked = ComposerStacking.isStacked(settledAt, shownText) && (!isDictating || typingLive)
    var sentText by remember { mutableStateOf<String?>(null) }
    var attachOpen by remember { mutableStateOf(false) }
    var attachClosedAt by remember { mutableLongStateOf(0L) }
    val leading: (() -> Unit)? = when {
        isDictating -> dictation?.onCancel
        attachMenu != null -> ({
            if (attachOpen) {
                attachOpen = false
            } else if (SystemClock.uptimeMillis() - attachClosedAt > REOPEN_GUARD_MS) {
                attachOpen = true
            }
        })
        else -> onAttach
    }

    val leadingButton = @Composable {
        leading?.let { click ->
            Box {
                LeadingButton(isDictating, attachIcon, click, open = attachMenu != null && attachOpen)
                if (attachMenu != null) {
                    DropdownMenu(
                        expanded = attachOpen && !isDictating,
                        onDismissRequest = {
                            attachOpen = false
                            attachClosedAt = SystemClock.uptimeMillis()
                        },
                        modifier = Modifier.clickHaptics(),
                        properties = PopupProperties(focusable = false),
                    ) {
                        attachMenu { attachOpen = false }
                    }
                }
            }
        }
    }
    val actionButton = @Composable {
        if (steering) {
            StopButton(onClick = { haptics.confirm(); onStop() })
            Spacer(Modifier.width(SIDE_BUTTON_GAP))
        }
        ActionButton(
            action = action,
            enabled = action != ComposerAction.SEND || (canSend && !isDictating),
            onClick = {
                haptics.confirm()
                when (action) {
                    ComposerAction.STOP -> onStop()
                    ComposerAction.SEND -> {
                        sentText = QuoteMarks.plain(text).ifBlank { null }
                        onSend()
                    }
                    ComposerAction.DICTATE -> dictation?.onStart?.invoke()
                    ComposerAction.FINISH_DICTATION -> dictation?.onFinish?.invoke()
                }
            },
        )
    }
    val field = @Composable { fieldModifier: Modifier ->
        if (nextLive != null) {
            LiveDictationText(
                base = QuoteMarks.plain(text),
                live = nextLive,
                onLineCount = { lines -> wrappedAt = ComposerStacking.wrappedAfter(wrappedAt, shownText, lines) },
                modifier = fieldModifier,
            )
        } else if (isDictating && dictation != null) {
            DictationStrip(
                state = dictationState,
                levels = dictation.levels,
                elapsedMs = dictation.elapsedMs,
                onDismissError = dictation.onDismissError,
                modifier = fieldModifier,
            )
        } else {
            Box(fieldModifier) {
                MessageField(
                    text = text,
                    onTextChange = onTextChange,
                    focusRequester = focusRequester,
                    onLineCount = { lines, laidOut -> wrappedAt = ComposerStacking.wrappedAfter(wrappedAt, laidOut, lines) },
                    onLetterTyped = onLetterTyped,
                    onPasteImages = onPasteImages,
                    modifier = Modifier.fillMaxWidth(),
                )
                sentText?.let { SentTextFade(it, onFaded = { sentText = null }) }
            }
        }
    }

    var composerWidth by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxWidth().onSizeChanged { composerWidth = it.width }) {
        Surface(
            shape = if (stacked || attachments.isNotEmpty() || isImporting || queue?.items?.isNotEmpty() == true) StackedShape else InlineShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(COMPOSER_INSET).animateContentSize()) {
                if (queue != null && queue.items.isNotEmpty()) QueueStrip(queue)
                if (attachments.isNotEmpty() || isImporting) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 6.dp, end = 6.dp, bottom = 4.dp)) {
                        AttachmentStrip(attachments, onRemove = onRemoveAttachment, modifier = Modifier.weight(1f, fill = false))
                        if (isImporting) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!stacked) leadingButton()
                    field(Modifier.weight(1f).padding(start = if (stacked || leading == null) FIELD_SIDE_INSET else 0.dp, end = if (stacked) FIELD_SIDE_INSET else 4.dp))
                    if (!stacked) actionButton()
                }
                if (stacked) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        leadingButton()
                        Spacer(Modifier.weight(1f))
                        actionButton()
                    }
                }
            }
        }
        if (slashMatches.isNotEmpty() && composerWidth > 0) {
            val density = LocalDensity.current
            val positioner = remember(density) { AboveAnchorPositioner(with(density) { SUGGESTIONS_GAP.roundToPx() }) }
            Popup(popupPositionProvider = positioner, properties = PopupProperties(focusable = false)) {
                SlashSuggestions(
                    slashMatches,
                    onPick = { onTextChange(SlashCommands.insertion(it)) },
                    modifier = Modifier.width(with(density) { composerWidth.toDp() }),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.SentTextFade(text: String, onFaded: () -> Unit) {
    val alpha = remember(text) { Animatable(1f) }
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(text) {
        alpha.animateTo(0f, tween(SENT_FADE_MS))
        onFaded()
    }
    Box(
        Modifier
            .matchParentSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(colors.surfaceContainerHigh),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = FIELD_VERTICAL_INSET),
        )
    }
}

@Composable
private fun StopButton(onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, shape = CircleShape, modifier = Modifier.size(ACTION_SIZE)) {
        Icon(MaterialSymbols.RoundedFilled.Stop, contentDescription = stringResource(R.string.chat_stop))
    }
}

@Composable
private fun LeadingButton(isDictating: Boolean, attachIcon: ImageVector, onClick: () -> Unit, open: Boolean) {
    val turn by animateFloatAsState(if (open) OPEN_TURN else 0f, spring(dampingRatio = 0.7f, stiffness = 420f), label = "attach-turn")
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        AnimatedIcon(
            if (isDictating) MaterialSymbols.Rounded.Close else attachIcon,
            contentDescription = stringResource(if (isDictating) R.string.dictation_cancel else R.string.chat_attach_file),
            modifier = Modifier.rotate(turn),
        )
    }
}

private const val OPEN_TURN = 45f
private const val REOPEN_GUARD_MS = 350L

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageField(
    text: String,
    onTextChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onLineCount: (lineCount: Int, laidOutText: String) -> Unit,
    onLetterTyped: (Offset) -> Unit,
    onPasteImages: ((List<Uri>) -> Unit)?,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    val caret = remember { CaretTracker() }
    val field = rememberTextFieldState(text)
    val latestText by rememberUpdatedState(text)
    val latestOnTextChange by rememberUpdatedState(onTextChange)
    val reportEdits = remember {
        InputTransformation {
            val before = originalText.toString()
            if (before.contentEquals(asCharSequence())) return@InputTransformation
            if (QuoteMarks.hasQuotes(before)) {
                val broken = QuoteMarks.brokenRanges(before, asCharSequence().toString())
                if (broken == null) {
                    revertAllChanges()
                    return@InputTransformation
                }
                broken.asReversed().forEach { delete(it.first, it.last + 1) }
            }
            val edited = asCharSequence().toString()
            caret.onEdit(before, edited)
            latestOnTextChange(edited)
        }
    }
    LaunchedEffect(text) {
        if (field.text.toString() != latestText) field.setTextAndPlaceCursorAtEnd(latestText)
    }
    val scroll = rememberScrollState()
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val pillStyle = rememberQuotePillStyle()
    BasicTextField(
        state = field,
        inputTransformation = reportEdits,
        outputTransformation = QuotePillsOutput,
        textStyle = style,
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_VISIBLE_LINES),
        scrollState = scroll,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        onTextLayout = { layout ->
            layout()?.let { result ->
                layoutResult = result
                onLineCount(result.lineCount, result.layoutInput.text.text)
                caret.onLayout(result)?.let(onLetterTyped)
            }
        },
        modifier = modifier
            .heightIn(min = FIELD_MIN_HEIGHT)
            .focusRequester(focusRequester)
            .quoteClipboardMenu(field) { latestOnTextChange(it) }
            .then(if (onPasteImages == null) Modifier else Modifier.contentReceiver(pastedImages(onPasteImages))),
        decorator = { inner ->
            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(vertical = FIELD_VERTICAL_INSET)) {
                if (field.text.isEmpty()) Text(stringResource(R.string.chat_input_placeholder), style = style, color = colors.onSurfaceVariant)
                Box(
                    Modifier
                        .onGloballyPositioned { caret.textCoordinates = it }
                        .quotePills(
                            text = { field.text },
                            layout = { layoutResult },
                            scroll = scroll,
                            style = pillStyle,
                            onRemove = { pill ->
                                field.edit { delete(pill.span.start, pill.span.end) }
                                latestOnTextChange(field.text.toString())
                            },
                        ),
                ) { inner() }
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
private fun pastedImages(onImages: (List<Uri>) -> Unit) = ReceiveContentListener { content ->
    if (!content.hasMediaType(MediaType.Image)) return@ReceiveContentListener content
    val uris = mutableListOf<Uri>()
    val rest = content.consume { item -> item.uri?.let(uris::add) == true }
    if (uris.isNotEmpty()) onImages(uris)
    rest
}

private class CaretTracker {
    var textCoordinates: LayoutCoordinates? = null
    private var pendingIndex: Int? = null

    fun onEdit(before: String, after: String) {
        val prefix = before.commonPrefixWith(after).length
        val suffix = before.substring(prefix).commonSuffixWith(after.substring(prefix)).length
        pendingIndex = after.length - suffix
    }

    fun onLayout(layout: TextLayoutResult): Offset? {
        val index = pendingIndex ?: return null
        pendingIndex = null
        val coordinates = textCoordinates?.takeIf { it.isAttached } ?: return null
        val cursor = layout.getCursorRect(index.coerceIn(0, layout.layoutInput.text.length))
        return coordinates.localToRoot(cursor.center)
    }
}

private val COMPOSER_INSET = 6.dp
private val FIELD_SIDE_INSET = 12.dp
private val FIELD_VERTICAL_INSET = 12.dp
internal val FIELD_MIN_HEIGHT = 48.dp
private val ACTION_SIZE = 48.dp
private const val LIGHT_CONTAINER_LUMINANCE = 0.5f
private val ICON_ON_LIGHT = Color(0xFF1B1B21)
private val SIDE_BUTTON_GAP = 6.dp

private val ColorScheme.isDarkScheme: Boolean
    get() = surface.luminance() < LIGHT_CONTAINER_LUMINANCE

private enum class ComposerAction(val icon: ImageVector, @StringRes val description: Int) {
    SEND(MaterialSymbols.Rounded.Arrow_upward, R.string.chat_send),
    STOP(MaterialSymbols.RoundedFilled.Stop, R.string.chat_stop),
    DICTATE(MaterialSymbols.Rounded.Mic, R.string.dictation_start),
    FINISH_DICTATION(MaterialSymbols.Rounded.Check, R.string.dictation_finish),
}

@Composable
private fun ActionButton(action: ComposerAction, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dimmed = scheme.isDarkScheme
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (dimmed) scheme.primaryContainer else scheme.primary,
            contentColor = when {
                dimmed -> scheme.onPrimaryContainer
                scheme.primary.luminance() > LIGHT_CONTAINER_LUMINANCE -> ICON_ON_LIGHT
                else -> scheme.onPrimary
            },
            disabledContainerColor = scheme.surfaceContainerHighest,
            disabledContentColor = scheme.onSurfaceVariant,
        ),
        modifier = Modifier.size(ACTION_SIZE),
    ) {
        AnimatedIcon(action.icon, contentDescription = stringResource(action.description))
    }
}

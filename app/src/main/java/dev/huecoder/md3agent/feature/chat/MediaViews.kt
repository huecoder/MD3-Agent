package dev.huecoder.md3agent.feature.chat

import dev.huecoder.md3agent.ui.components.AnimatedIcon
import dev.huecoder.md3agent.feature.chat.lightbox.LocalLightbox
import android.net.Uri
import android.widget.VideoView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Music_note
import com.composables.icons.materialsymbols.rounded.Pause
import com.composables.icons.materialsymbols.rounded.Play_arrow
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.files.RemoteImages
import dev.huecoder.md3agent.data.media.AudioPhase
import dev.huecoder.md3agent.data.media.InlineMedia
import dev.huecoder.md3agent.data.media.MediaInfo
import dev.huecoder.md3agent.data.media.MediaSource
import dev.huecoder.md3agent.ui.media.MediaItem
import dev.huecoder.md3agent.ui.media.MediaKind
import dev.huecoder.md3agent.ui.media.MediaTime
import dev.huecoder.md3agent.ui.pictures.PictureSizing
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun MediaView(item: MediaItem, modifier: Modifier = Modifier) {
    when {
        item.kind == MediaKind.VIDEO -> VideoPlayerView(item, modifier)
        item.compact -> AudioRow(item, modifier)
        else -> AudioCard(item, modifier)
    }
}

@Composable
fun AttachmentMedia(attachment: Attachment, kind: MediaKind, modifier: Modifier = Modifier) {
    val store = (LocalContext.current.applicationContext as App).container.attachments
    val item = remember(attachment) {
        MediaItem(kind, store.file(attachment).path, attachment.name, attachment.caption, compact = false, cover = null)
    }
    MediaView(item, modifier)
}

@Composable
private fun inlineMedia(): InlineMedia = (LocalContext.current.applicationContext as App).container.inlineMedia

@Composable
private fun rememberInfo(media: InlineMedia, item: MediaItem, source: MediaSource): State<MediaInfo?> =
    produceState<MediaInfo?>(null, source) { value = media.metadata.load(source, item.kind) }

private class AudioUi(
    val phase: AudioPhase,
    val positionMs: Long,
    val durationMs: Long,
    val info: MediaInfo?,
    val toggle: () -> Unit,
    val seek: (Long) -> Unit,
) {
    val playing: Boolean get() = phase == AudioPhase.PLAYING
}

@Composable
private fun rememberAudioUi(item: MediaItem): AudioUi {
    val media = inlineMedia()
    val source = remember(item.location) { MediaSource(item.location) }
    val state by media.audio.state.collectAsState()
    val info by rememberInfo(media, item, source)
    val active = state.location == item.location
    val duration = if (active && state.durationMs > 0) state.durationMs else info?.durationMs ?: 0L
    return AudioUi(
        phase = if (active) state.phase else if (source.isPlayable) AudioPhase.IDLE else AudioPhase.FAILED,
        positionMs = if (active) state.positionMs else 0L,
        durationMs = duration,
        info = info,
        toggle = { media.toggleAudio(source) },
        seek = { media.seekAudio(source, it) },
    )
}

@Composable
private fun AudioCard(item: MediaItem, modifier: Modifier) {
    val audio = rememberAudioUi(item)
    val title = item.title.ifBlank { audio.info?.title ?: fileName(item.location) }
    val subtitle = item.subtitle ?: audio.info?.artist
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.widthIn(max = MEDIA_MAX_WIDTH).fillMaxWidth(),
    ) {
        Column(Modifier.padding(CARD_PADDING), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            Row(horizontalArrangement = Arrangement.spacedBy(CARD_GAP), verticalAlignment = Alignment.CenterVertically) {
                Cover(item.cover, audio.info)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (audio.phase == AudioPhase.FAILED) {
                        Text(stringResource(R.string.media_unavailable), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    } else if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CARD_GAP), verticalAlignment = Alignment.CenterVertically) {
                PlayToggle(audio, Modifier.size(PLAY_BUTTON_SIZE))
                Column(Modifier.weight(1f)) {
                    MediaSlider(audio.positionMs, audio.durationMs, audio.playing, audio.seek, wavy = true)
                    Row(Modifier.fillMaxWidth()) {
                        TimeLabel(audio.positionMs)
                        Box(Modifier.weight(1f))
                        TimeLabel(audio.durationMs)
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioRow(item: MediaItem, modifier: Modifier) {
    val audio = rememberAudioUi(item)
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.widthIn(max = MEDIA_MAX_WIDTH).fillMaxWidth(),
    ) {
        Row(Modifier.padding(ROW_PADDING), horizontalArrangement = Arrangement.spacedBy(ROW_GAP), verticalAlignment = Alignment.CenterVertically) {
            PlayToggle(audio, Modifier.size(ROW_BUTTON_SIZE), tonal = true)
            TimeLabel(audio.positionMs)
            Box(Modifier.weight(1f)) { MediaSlider(audio.positionMs, audio.durationMs, audio.playing, audio.seek, wavy = false) }
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                TimeLabel(audio.durationMs, Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun PlayToggle(audio: AudioUi, modifier: Modifier, tonal: Boolean = false) {
    val label = stringResource(if (audio.playing) R.string.media_pause else R.string.media_play)
    val content: @Composable () -> Unit = {
        if (audio.phase == AudioPhase.LOADING) {
            CircularProgressIndicator(Modifier.size(LOADING_SIZE), strokeWidth = 3.dp, color = LocalContentColor.current)
        } else {
            AnimatedIcon(if (audio.playing) MaterialSymbols.Rounded.Pause else MaterialSymbols.Rounded.Play_arrow, contentDescription = label)
        }
    }
    if (tonal) {
        FilledTonalIconToggleButton(
            checked = audio.playing,
            onCheckedChange = { audio.toggle() },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = modifier,
            content = content,
        )
    } else {
        FilledIconToggleButton(
            checked = audio.playing,
            onCheckedChange = { audio.toggle() },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = modifier,
            content = content,
        )
    }
}

@Composable
private fun Cover(explicit: String?, info: MediaInfo?) {
    var explicitFailed by remember(explicit) { mutableStateOf(false) }
    Box(
        Modifier.size(COVER_SIZE).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val picture = info?.picture
        when {
            explicit != null && !explicitFailed -> AsyncImage(
                model = RemoteImages.localFile(explicit) ?: explicit,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { if (it is AsyncImagePainter.State.Error) explicitFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
            picture != null -> Image(picture.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Icon(MaterialSymbols.Rounded.Music_note, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(COVER_ICON_SIZE))
        }
    }
}

@Composable
private fun TimeLabel(millis: Long, modifier: Modifier = Modifier) {
    Text(MediaTime.format(millis), style = MaterialTheme.typography.labelMedium, modifier = modifier)
}

@Composable
private fun MediaSlider(positionMs: Long, durationMs: Long, playing: Boolean, onSeek: (Long) -> Unit, wavy: Boolean) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableIntStateOf(0) }
    val fraction = dragged ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val amplitude by animateFloatAsState(if (playing) 1f else 0f, label = "waveAmplitude")
    val latestSeek by rememberUpdatedState(onSeek)
    val description = stringResource(R.string.media_position)
    val thumbWidthPx = with(LocalDensity.current) { THUMB_WIDTH.roundToPx() }
    val enabled = durationMs > 0
    fun fractionAt(x: Float, width: Int): Float = if (width > 0) (x / width).coerceIn(0f, 1f) else 0f
    Box(
        Modifier
            .fillMaxWidth()
            .height(SLIDER_HEIGHT)
            .onSizeChanged { widthPx = it.width }
            .semantics { contentDescription = description }
            .pointerInput(enabled, durationMs) {
                if (enabled) detectTapGestures { latestSeek((fractionAt(it.x, size.width) * durationMs).toLong()) }
            }
            .pointerInput(enabled, durationMs) {
                if (enabled) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = fractionAt(it.x, size.width) },
                        onDragEnd = {
                            dragged?.let { latestSeek((it * durationMs).toLong()) }
                            dragged = null
                        },
                        onDragCancel = { dragged = null },
                        onHorizontalDrag = { change, _ -> dragged = fractionAt(change.position.x, size.width) },
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (wavy) {
            LinearWavyProgressIndicator(progress = { fraction }, amplitude = { amplitude }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        Box(
            Modifier
                .offset { IntOffset((fraction * widthPx - thumbWidthPx / 2).roundToInt().coerceIn(0, (widthPx - thumbWidthPx).coerceAtLeast(0)), 0) }
                .size(width = THUMB_WIDTH, height = THUMB_HEIGHT)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
    }
}

@Composable
private fun VideoPlayerView(item: MediaItem, modifier: Modifier) {
    val media = inlineMedia()
    val lightbox = LocalLightbox.current
    val source = remember(item.location) { MediaSource(item.location) }
    val info by rememberInfo(media, item, source)
    val activeVideo by media.activeVideo.collectAsState()
    var failed by remember(item.location) { mutableStateOf(!source.isPlayable) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val ratio = info?.aspectRatio ?: DEFAULT_VIDEO_RATIO
        Box(
            Modifier
                .widthIn(max = PictureSizing.widthCap(maxWidth.value, null, null).dp)
                .heightIn(max = PictureSizing.MAX_HEIGHT_DP.dp)
                .aspectRatio(ratio)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            when {
                failed -> UnavailableMedia(Modifier.align(Alignment.Center))
                activeVideo == item.location -> VideoSurface(source, media, onFailed = { failed = true })
                else -> VideoPoster(item, info) {
                    if (lightbox != null) lightbox.showVideo(item.location, item.title) else media.startVideo(item.location)
                }
            }
        }
    }
}

@Composable
private fun UnavailableMedia(modifier: Modifier) {
    Text(stringResource(R.string.media_unavailable), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = modifier.padding(CARD_PADDING))
}

@Composable
private fun VideoPoster(item: MediaItem, info: MediaInfo?, onPlay: () -> Unit) {
    var explicitFailed by remember(item.cover) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().clickable(onClick = onPlay)) {
        val frame = info?.picture
        when {
            item.cover != null && !explicitFailed -> AsyncImage(
                model = RemoteImages.localFile(item.cover) ?: item.cover,
                contentDescription = item.title.ifBlank { null },
                contentScale = ContentScale.Crop,
                onState = { if (it is AsyncImagePainter.State.Error) explicitFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
            frame != null -> Image(frame.asImageBitmap(), contentDescription = item.title.ifBlank { null }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        FilledIconButton(onClick = onPlay, modifier = Modifier.align(Alignment.Center).size(VIDEO_PLAY_SIZE)) {
            Icon(MaterialSymbols.Rounded.Play_arrow, contentDescription = stringResource(R.string.media_play), modifier = Modifier.size(VIDEO_PLAY_ICON))
        }
        info?.durationMs?.takeIf { it > 0 }?.let { duration ->
            OverlayPill(MediaTime.format(duration), Modifier.align(Alignment.BottomEnd).padding(OVERLAY_PADDING))
        }
    }
}

@Composable
private fun OverlayPill(text: String, modifier: Modifier) {
    Surface(shape = CircleShape, color = SCRIM_STRONG, contentColor = Color.White, modifier = modifier) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
internal fun VideoSurface(source: MediaSource, media: InlineMedia, onFailed: () -> Unit) {
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var seekHint by remember { mutableStateOf<SeekHint?>(null) }
    val appVisible by media.visibility.isVisible.collectAsState()

    DisposableEffect(source.location) { onDispose { media.stopVideo(source.location) } }
    LaunchedEffect(appVisible) {
        if (!appVisible) {
            view?.pause()
            playing = false
        }
    }
    LaunchedEffect(view, playing) {
        while (playing) {
            view?.let { position = it.currentPosition.toLong() }
            delay(POSITION_TICK_MS)
        }
    }
    LaunchedEffect(seekHint) {
        if (seekHint != null) {
            delay(SEEK_HINT_MS)
            seekHint = null
        }
    }
    LaunchedEffect(controlsVisible, playing) {
        if (controlsVisible && playing) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }
    val skip = { forward: Boolean ->
        view?.let { video ->
            val step = if (forward) SKIP_MS else -SKIP_MS
            val target = (video.currentPosition + step).coerceIn(0, video.duration.coerceAtLeast(0))
            video.seekTo(target)
            position = target.toLong()
            seekHint = SeekHint(forward, (seekHint?.stamp ?: 0) + 1)
        }
        Unit
    }
    val togglePlayback = {
        view?.let { video ->
            if (video.isPlaying) {
                video.pause()
                playing = false
            } else {
                if (duration > 0 && position >= duration) video.seekTo(0)
                video.start()
                playing = true
            }
        }
        Unit
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    setOnPreparedListener { player ->
                        duration = player.duration.toLong()
                        start()
                        playing = true
                    }
                    setOnCompletionListener {
                        playing = false
                        position = duration
                        controlsVisible = true
                    }
                    setOnErrorListener { _, _, _ ->
                        onFailed()
                        true
                    }
                    source.file?.let { setVideoPath(it.path) } ?: setVideoURI(Uri.parse(source.location))
                    view = this
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.stopPlayback() },
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset -> skip(offset.x > size.width / 2) },
                    )
                },
        ) {
            seekHint?.let { hint ->
                OverlayPill(
                    "${if (hint.forward) "+" else "-"}${SKIP_MS / MS_PER_SECOND}",
                    Modifier.align(if (hint.forward) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = SEEK_HINT_INSET),
                )
            }
            if (controlsVisible) {
                Box(Modifier.fillMaxSize().background(SCRIM_SOFT))
                FilledIconButton(onClick = { togglePlayback() }, modifier = Modifier.align(Alignment.Center).size(VIDEO_PLAY_SIZE)) {
                    Icon(
                        if (playing) MaterialSymbols.Rounded.Pause else MaterialSymbols.Rounded.Play_arrow,
                        contentDescription = stringResource(if (playing) R.string.media_pause else R.string.media_play),
                        modifier = Modifier.size(VIDEO_PLAY_ICON),
                    )
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = OVERLAY_PADDING),
                    horizontalArrangement = Arrangement.spacedBy(ROW_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(MediaTime.format(position), style = MaterialTheme.typography.labelMedium, color = Color.White)
                    Box(Modifier.weight(1f)) {
                        MediaSlider(position, duration, playing, { target ->
                            view?.seekTo(target.toInt())
                            position = target
                        }, wavy = false)
                    }
                    Text(MediaTime.format(duration), style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }
    }
}

private data class SeekHint(val forward: Boolean, val stamp: Long)

private fun fileName(location: String): String =
    Uri.decode(location.substringBefore('#').substringBefore('?').substringAfterLast('/'))

private val MEDIA_MAX_WIDTH = 360.dp
private val CARD_PADDING = 16.dp
private val CARD_GAP = 12.dp
private val ROW_PADDING = 6.dp
private val ROW_GAP = 8.dp
private val COVER_SIZE = 72.dp
private val COVER_ICON_SIZE = 32.dp
private val PLAY_BUTTON_SIZE = 56.dp
private val ROW_BUTTON_SIZE = 40.dp
private val LOADING_SIZE = 24.dp
private val THUMB_WIDTH: Dp = 4.dp
private val THUMB_HEIGHT = 28.dp
private val SLIDER_HEIGHT = 32.dp
private val VIDEO_PLAY_SIZE = 64.dp
private val VIDEO_PLAY_ICON = 36.dp
private val OVERLAY_PADDING = 12.dp
private val SCRIM_STRONG = Color.Black.copy(alpha = 0.6f)
private val SCRIM_SOFT = Color.Black.copy(alpha = 0.35f)
private const val DEFAULT_VIDEO_RATIO = 16f / 9f
private const val POSITION_TICK_MS = 250L
private const val CONTROLS_HIDE_MS = 3000L
private const val SKIP_MS = 10_000
private const val MS_PER_SECOND = 1000
private const val SEEK_HINT_MS = 600L
private val SEEK_HINT_INSET = 48.dp

package dev.huecoder.md3agent.assistant

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Attach_file
import com.composables.icons.materialsymbols.rounded.Chevron_right
import com.composables.icons.materialsymbols.rounded.Folder
import com.composables.icons.materialsymbols.rounded.Photo_camera
import com.composables.icons.materialsymbols.rounded.Photo_library
import com.composables.icons.materialsymbols.rounded.Screenshot
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.files.FileLibrary
import dev.huecoder.md3agent.data.files.ViewableFile
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.navigation.SlideBack
import dev.huecoder.md3agent.ui.navigation.SlideEdge
import dev.huecoder.md3agent.ui.navigation.slideBack
import kotlin.math.roundToInt

internal enum class AttachPage { SOURCES, APP_FILES }

@Stable
internal class AttachMenuState {
    var isOpen by mutableStateOf(false)
        private set
    var page by mutableStateOf(AttachPage.SOURCES)
        private set
    val files = AppFilesState()
    val slide = SlideBack()
    private var firstPage = AttachPage.SOURCES

    fun open(first: AttachPage = AttachPage.SOURCES) {
        files.reset()
        page = first
        firstPage = first
        isOpen = true
    }

    fun close() {
        isOpen = false
    }

    fun openAppFiles() {
        page = AttachPage.APP_FILES
    }

    fun back(): Boolean {
        if (!isOpen) return false
        when {
            page == AttachPage.APP_FILES && files.goUp() -> Unit
            page == AttachPage.APP_FILES && firstPage == AttachPage.SOURCES -> page = AttachPage.SOURCES
            else -> close()
        }
        return true
    }
}

@Composable
internal fun AttachMenuLayer(
    menu: AttachMenuState,
    library: FileLibrary,
    onSource: (AttachSource) -> Unit,
    onPickFiles: (List<ViewableFile>) -> Unit,
    onScreenshot: (() -> Unit)? = null,
) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(menu.isOpen) { if (menu.isOpen) menu.slide.reset() }
    Box(Modifier.fillMaxSize()) {
        MenuScrim(visible = menu.isOpen, onDismiss = menu::close)
        AnimatedVisibility(
            visible = menu.isOpen,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spatial) { it } + fadeIn(effects),
            exit = slideOutVertically(spatial) { it } + fadeOut(effects),
        ) {
            AttachPanel(menu, library, onSource, onPickFiles, onScreenshot)
        }
    }
}

@Composable
private fun MenuScrim(visible: Boolean, onDismiss: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()), exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = SCRIM_ALPHA))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        )
    }
}

@Composable
private fun AttachPanel(
    menu: AttachMenuState,
    library: FileLibrary,
    onSource: (AttachSource) -> Unit,
    onPickFiles: (List<ViewableFile>) -> Unit,
    onScreenshot: (() -> Unit)?,
) {
    val density = LocalDensity.current
    val dismissDistance = with(density) { DISMISS_DISTANCE.toPx() }
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val pageSize = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val pageFade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    var dragged by remember { mutableFloatStateOf(0f) }

    Surface(
        shape = RoundedCornerShape(topStart = PANEL_CORNER, topEnd = PANEL_CORNER),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .slideBack(menu.slide, SlideEdge.BOTTOM)
            .offset { IntOffset(0, dragged.roundToInt()) }
            .draggable(
                state = rememberDraggableState { delta -> dragged = (dragged + delta).coerceAtLeast(0f) },
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (dragged > dismissDistance || velocity > DISMISS_VELOCITY) {
                        menu.close()
                    } else {
                        animate(dragged, 0f, animationSpec = settle) { value, _ -> dragged = value }
                    }
                },
            ),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            SheetHandle(Modifier.align(Alignment.CenterHorizontally))
            AnimatedContent(
                targetState = menu.page,
                transitionSpec = { (fadeIn(pageFade) togetherWith fadeOut(pageFade)).using(SizeTransform(clip = true) { _, _ -> pageSize }) },
                label = "attach-page",
            ) { page ->
                when (page) {
                    AttachPage.SOURCES -> SourcesPage(onSource, onScreenshot = onScreenshot, onAppFiles = menu::openAppFiles)
                    AttachPage.APP_FILES -> AppFilesPage(menu.files, library, onBack = { menu.back() }, onAttach = onPickFiles)
                }
            }
        }
    }
}

@Composable
private fun SourcesPage(onSource: (AttachSource) -> Unit, onScreenshot: (() -> Unit)?, onAppFiles: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.assistant_attach_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
        )
        val tiles = buildList {
            add(AttachTile(MaterialSymbols.Rounded.Photo_library, R.string.assistant_attach_photos) { onSource(AttachSource.PHOTOS) })
            add(AttachTile(MaterialSymbols.Rounded.Photo_camera, R.string.assistant_attach_camera) { onSource(AttachSource.CAMERA) })
            add(AttachTile(MaterialSymbols.Rounded.Attach_file, R.string.assistant_attach_files) { onSource(AttachSource.FILES) })
            if (onScreenshot != null) add(AttachTile(MaterialSymbols.Rounded.Screenshot, R.string.overlay_screenshot, onScreenshot))
        }
        // The overlay adds a fourth tile, which reads better as two rows of two;
        // the panel inside the app keeps its single row of three.
        TileGrid(tiles, columns = if (onScreenshot != null) 2 else 3)
        AppFilesEntry(onAppFiles)
    }
}

private class AttachTile(val icon: ImageVector, @StringRes val label: Int, val onClick: () -> Unit)

@Composable
private fun TileGrid(tiles: List<AttachTile>, columns: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { SourceTile(it.icon, it.label, it.onClick, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SourceTile(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit, modifier: Modifier) {
    val badge = primaryBadge()
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ShapeBadge(icon, containerColor = badge.container, contentColor = badge.content)
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun AppFilesEntry(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val badge = tertiaryBadge()
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ShapeBadge(MaterialSymbols.Rounded.Folder, containerColor = badge.container, contentColor = badge.content)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.assistant_attach_app_files), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.assistant_attach_app_files_hint), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(MaterialSymbols.Rounded.Chevron_right, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

private class BadgeColors(val container: Color, val content: Color)

@Composable
private fun primaryBadge(): BadgeColors = with(MaterialTheme.colorScheme) {
    brighter(BadgeColors(primary, onPrimary), BadgeColors(primaryContainer, onPrimaryContainer))
}

@Composable
private fun tertiaryBadge(): BadgeColors = with(MaterialTheme.colorScheme) {
    brighter(BadgeColors(tertiary, onTertiary), BadgeColors(tertiaryContainer, onTertiaryContainer))
}

private fun brighter(first: BadgeColors, second: BadgeColors) =
    if (first.container.luminance() >= second.container.luminance()) first else second

private const val SCRIM_ALPHA = 0.4f
private const val DISMISS_VELOCITY = 1_200f
private val DISMISS_DISTANCE = 96.dp
private val PANEL_CORNER = 28.dp

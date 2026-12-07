package dev.huecoder.md3agent.feature.chat.lightbox

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Download
import com.composables.icons.materialsymbols.rounded.Open_in_new
import com.composables.icons.materialsymbols.rounded.Share
import com.composables.icons.materialsymbols.rounded.Visibility
import dev.huecoder.md3agent.data.files.FileOrigin
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.files.RemoteImages
import dev.huecoder.md3agent.data.files.ViewableFile
import dev.huecoder.md3agent.ui.files.openFile
import dev.huecoder.md3agent.ui.files.shareFiles
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

interface Lightbox {
    fun show(images: List<ViewableFile>, startIndex: Int)

    fun showDocument(document: ViewableFile)

    fun showVideo(location: String, title: String)
}

val LocalLightbox = staticCompositionLocalOf<Lightbox?> { null }

val LocalShowInChat = staticCompositionLocalOf<((FileOrigin) -> Unit)?> { null }

private sealed interface LightboxRequest {
    data class Images(val images: List<ViewableFile>, val startIndex: Int) : LightboxRequest

    data class Document(val document: ViewableFile) : LightboxRequest

    data class Video(val location: String, val title: String) : LightboxRequest
}

@Stable
class LightboxController : Lightbox {
    private var request by mutableStateOf<LightboxRequest?>(null)

    val isOpen: Boolean get() = request != null

    override fun show(images: List<ViewableFile>, startIndex: Int) {
        if (images.isNotEmpty()) request = LightboxRequest.Images(images, startIndex.coerceIn(images.indices))
    }

    override fun showDocument(document: ViewableFile) {
        request = LightboxRequest.Document(document)
    }

    override fun showVideo(location: String, title: String) {
        request = LightboxRequest.Video(location, title)
    }

    fun dismiss() {
        request = null
    }

    @Composable
    internal fun Viewer(onLeaveApp: () -> Unit) {
        when (val current = request) {
            is LightboxRequest.Images -> LightboxViewer(current.images, current.startIndex, onDismiss = ::dismiss, onLeaveApp = onLeaveApp)
            is LightboxRequest.Document -> DocumentViewer(current.document, onDismiss = ::dismiss, onLeaveApp = onLeaveApp)
            is LightboxRequest.Video -> VideoViewer(current.location, current.title, onDismiss = ::dismiss)
            null -> Unit
        }
    }
}

@Composable
fun LightboxHost(content: @Composable () -> Unit) {
    val controller = remember { LightboxController() }
    CompositionLocalProvider(LocalLightbox provides controller, content = content)
    if (controller.isOpen) {
        Dialog(onDismissRequest = controller::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            controller.Viewer(onLeaveApp = {})
        }
    }
}

@Composable
fun InlineLightbox(controller: LightboxController, onLeaveApp: () -> Unit) {
    controller.Viewer(onLeaveApp)
}

@Composable
private fun LightboxViewer(images: List<ViewableFile>, startIndex: Int, onDismiss: () -> Unit, onLeaveApp: () -> Unit) {
    val context = LocalContext.current
    val store = (context.applicationContext as App).container.attachments
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startIndex) { images.size }
    var chromeVisible by remember { mutableStateOf(true) }
    val current = images[pager.currentPage]

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {}) {
        HorizontalPager(state = pager, beyondViewportPageCount = 1, pageSpacing = PAGE_SPACING, modifier = Modifier.fillMaxSize()) { page ->
            val zoom = rememberZoomState()
            AsyncImage(
                model = images[page].url ?: images[page].file,
                contentDescription = images[page].name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().zoomable(zoom, onTap = { chromeVisible = !chromeVisible }),
            )
        }
        AnimatedVisibility(chromeVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SCRIM)
                    .systemBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                ChromeButton(MaterialSymbols.Rounded.Close, stringResource(R.string.lightbox_close), onDismiss)
                Text(
                    if (images.size > 1) "${pager.currentPage + 1} / ${images.size}" else current.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                val origin = current.origin
                val showInChat = LocalShowInChat.current
                if (origin != null && showInChat != null) {
                    ChromeButton(MaterialSymbols.Rounded.Visibility, stringResource(R.string.lightbox_show_in_chat)) {
                        onDismiss()
                        showInChat(origin)
                    }
                }
                if (current.canExport) {
                    ChromeButton(MaterialSymbols.Rounded.Share, stringResource(R.string.files_share)) {
                        scope.launch {
                            val local = stored(context, current)
                            if (local != null) {
                                context.shareFiles(listOf(local))
                                onLeaveApp()
                            } else {
                                Toast.makeText(context, R.string.lightbox_load_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    ChromeButton(MaterialSymbols.Rounded.Open_in_new, stringResource(R.string.lightbox_open)) {
                        scope.launch {
                            val local = stored(context, current)
                            if (local != null) {
                                context.openFile(local)
                                onLeaveApp()
                            } else {
                                Toast.makeText(context, R.string.lightbox_load_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    ChromeButton(MaterialSymbols.Rounded.Download, stringResource(R.string.lightbox_download)) {
                        Toast.makeText(context, R.string.lightbox_saving, Toast.LENGTH_SHORT).show()
                        scope.launch {
                            val message = try {
                                val local = stored(context, current)
                                if (local == null) {
                                    context.getString(R.string.lightbox_load_failed)
                                } else {
                                    context.getString(R.string.lightbox_saved_to, store.exportToDownloads(local))
                                }
                            } catch (e: IOException) {
                                context.getString(R.string.lightbox_save_failed)
                            }
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }
}

private suspend fun stored(context: Context, target: ViewableFile): ViewableFile? =
    try {
        RemoteImages.materialize((context.applicationContext as App).container.httpClients.current(), target) { destination ->
            copyFromViewerCache(context, target, destination)
        }
    } catch (e: IOException) {
        null
    }

private fun copyFromViewerCache(context: Context, target: ViewableFile, destination: File): Boolean {
    val url = target.url ?: return false
    val snapshot = SingletonImageLoader.get(context).diskCache?.openSnapshot(url) ?: return false
    return snapshot.use { cached ->
        val source = cached.data.toFile()
        source.length() > 0 && source.copyTo(destination, overwrite = true).length() > 0
    }
}

@Composable
internal fun ChromeButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = BUTTON_CONTAINER, contentColor = Color.White),
    ) { Icon(icon, contentDescription = label) }
}

private val SCRIM = Color.Black.copy(alpha = 0.45f)
private val BUTTON_CONTAINER = Color.White.copy(alpha = 0.14f)
private val PAGE_SPACING = 16.dp

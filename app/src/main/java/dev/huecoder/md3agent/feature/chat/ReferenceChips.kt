package dev.huecoder.md3agent.feature.chat

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Chat_bubble
import com.composables.icons.materialsymbols.rounded.Description
import com.composables.icons.materialsymbols.rounded.Folder
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotator
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.attachments.TextFormats
import dev.huecoder.md3agent.data.files.LibraryLocation
import dev.huecoder.md3agent.data.files.LibraryRoot
import dev.huecoder.md3agent.data.files.ViewableFile
import dev.huecoder.md3agent.feature.chat.lightbox.LocalLightbox
import dev.huecoder.md3agent.feature.chat.lightbox.open
import dev.huecoder.md3agent.ui.components.copyText
import dev.huecoder.md3agent.ui.markdown.Reference
import dev.huecoder.md3agent.ui.markdown.ReferenceLink
import dev.huecoder.md3agent.ui.markdown.ReferenceLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import java.io.File

class ReferenceNavigation(val openChat: ((String) -> Unit)? = null, val openFolder: ((LibraryLocation) -> Unit)? = null)

val LocalReferenceNavigation = staticCompositionLocalOf { ReferenceNavigation() }

@Stable
class ReferenceContent internal constructor(
    val inlineContent: Map<String, InlineTextContent>,
    private val idsByDestination: Map<String, String>,
) {
    fun annotator(base: MarkdownAnnotator): MarkdownAnnotator {
        if (idsByDestination.isEmpty()) return base
        return markdownAnnotator(base.config) { content, node ->
            (node.type == MarkdownElementTypes.INLINE_LINK && appendReference(content, node)) || base.annotate?.invoke(this, content, node) == true
        }
    }

    private fun AnnotatedString.Builder.appendReference(content: String, node: ASTNode): Boolean {
        val destination = node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.getTextInNode(content)?.toString() ?: return false
        val id = idsByDestination[ReferenceLinks.normalized(destination)] ?: return false
        val label = node.findChildOfType(MarkdownElementTypes.LINK_TEXT)?.getTextInNode(content)?.toString()?.removeSurrounding("[", "]")
        appendInlineContent(id, label?.ifBlank { null } ?: destination)
        return true
    }
}

@Composable
fun rememberReferenceContent(markdown: String): ReferenceContent {
    val links = remember(markdown) { ReferenceLinks.findAll(markdown) }
    val context = LocalContext.current
    val chatIds = remember(links) { links.mapNotNull { (it.reference as? Reference.Chat)?.chatId } }
    val chatTitles by produceState(emptyMap<String, String>(), chatIds) {
        if (chatIds.isEmpty()) return@produceState
        val chats = (context.applicationContext as App).container.chats
        value = chatIds.mapNotNull { id -> chats.chat(id)?.let { id to it.title } }.toMap()
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelLarge
    return remember(links, chatTitles, density, labelStyle) {
        val ids = links.mapIndexed { index, link -> link.destination to "$REFERENCE_ID_PREFIX$index" }.toMap()
        val content = links.mapIndexed { index, link ->
            val label = chipLabel(link, chatTitles)
            val textWidth = measurer.measure(label, labelStyle, maxLines = 1).size.width
            val chipWidth = with(density) { (textWidth + (CHIP_ICON_SIZE + CHIP_ICON_GAP + CHIP_PADDING * 2).roundToPx()).coerceAtMost(CHIP_MAX_WIDTH.roundToPx()).toSp() }
            "$REFERENCE_ID_PREFIX$index" to InlineTextContent(Placeholder(chipWidth, CHIP_HEIGHT, PlaceholderVerticalAlign.TextCenter)) {
                ReferenceChip(label, link.reference, labelStyle)
            }
        }.toMap()
        ReferenceContent(content, ids)
    }
}

private fun chipLabel(link: ReferenceLink, chatTitles: Map<String, String>): String = when (val reference = link.reference) {
    is Reference.Chat -> chatTitles[reference.chatId] ?: link.label.ifBlank { reference.chatId }
    is Reference.Path -> link.label.ifBlank { ReferenceLinks.displayName(reference) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReferenceChip(label: String, reference: Reference, style: TextStyle) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val lightbox = LocalLightbox.current
    val navigation = LocalReferenceNavigation.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CHIP_ICON_GAP),
        modifier = Modifier
            .fillMaxSize()
            .clip(CHIP_SHAPE)
            .background(colors.primary.copy(alpha = CHIP_BACKGROUND_ALPHA))
            .combinedClickable(
                onClick = { scope.launch { openReference(context, reference, navigation) { lightbox.open(context, it) } } },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val copied = when (reference) {
                        is Reference.Path -> reference.path
                        is Reference.Chat -> label
                    }
                    scope.launch { clipboard.copyText(copied) }
                    Toast.makeText(context, if (reference is Reference.Path) R.string.reference_path_copied else R.string.reference_title_copied, Toast.LENGTH_SHORT).show()
                },
            )
            .padding(horizontal = CHIP_PADDING),
    ) {
        Icon(iconOf(reference), contentDescription = null, tint = colors.primary, modifier = Modifier.size(CHIP_ICON_SIZE))
        Text(label, style = style, color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun iconOf(reference: Reference): ImageVector = when (reference) {
    is Reference.Chat -> MaterialSymbols.Rounded.Chat_bubble
    is Reference.Path -> if (reference.isFolder) MaterialSymbols.Rounded.Folder else MaterialSymbols.Rounded.Description
}

private suspend fun openReference(context: Context, reference: Reference, navigation: ReferenceNavigation, openFile: (ViewableFile) -> Unit) {
    val container = (context.applicationContext as App).container
    when (reference) {
        is Reference.Chat -> {
            val exists = container.chats.chat(reference.chatId) != null
            val open = navigation.openChat
            when {
                !exists -> toast(context, R.string.reference_chat_missing)
                open == null -> toast(context, R.string.reference_open_in_app)
                else -> open(reference.chatId)
            }
        }
        is Reference.Path -> {
            val file = File(reference.path)
            val kind = withContext(Dispatchers.IO) {
                when {
                    file.isDirectory -> PathKind.FOLDER
                    file.isFile && file.canRead() -> PathKind.FILE
                    else -> PathKind.MISSING
                }
            }
            when (kind) {
                PathKind.FILE -> openFile(ViewableFile(file, file.name, TextFormats.guessMimeType(file.name)))
                PathKind.FOLDER -> openFolder(context, file, navigation)
                PathKind.MISSING -> toast(context, R.string.reference_file_missing)
            }
        }
    }
}

private fun openFolder(context: Context, folder: File, navigation: ReferenceNavigation) {
    val files = (context.applicationContext as App).container.deviceFiles
    val canonical = runCatching { folder.canonicalFile }.getOrDefault(folder)
    val location = libraryLocation(canonical, files.uploads, LibraryRoot.MINE) ?: libraryLocation(canonical, files.workspace, LibraryRoot.AGENT)
    val open = navigation.openFolder
    if (location != null && open != null) open(location) else toast(context, R.string.reference_folder_outside)
}

private fun libraryLocation(folder: File, root: File, kind: LibraryRoot): LibraryLocation? {
    if (folder.path != root.path && !folder.path.startsWith(root.path + File.separator)) return null
    val segments = folder.path.removePrefix(root.path).split(File.separatorChar).filter { it.isNotEmpty() }
    return LibraryLocation(kind, segments)
}

private enum class PathKind { FILE, FOLDER, MISSING }

private fun toast(context: Context, message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

private const val REFERENCE_ID_PREFIX = "reference-"
private const val CHIP_BACKGROUND_ALPHA = 0.12f
private val CHIP_HEIGHT = 22.sp
private val CHIP_ICON_SIZE = 16.dp
private val CHIP_ICON_GAP = 4.dp
private val CHIP_PADDING = 8.dp
private val CHIP_MAX_WIDTH = 240.dp
private val CHIP_SHAPE = RoundedCornerShape(8.dp)

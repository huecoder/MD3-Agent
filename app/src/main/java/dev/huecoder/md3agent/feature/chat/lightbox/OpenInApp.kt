package dev.huecoder.md3agent.feature.chat.lightbox

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.huecoder.md3agent.data.files.ViewableFile
import dev.huecoder.md3agent.ui.files.openFile

fun Lightbox?.open(context: Context, file: ViewableFile) = when {
    this != null && file.isImage -> show(listOf(file), 0)
    this != null && DocumentFormats.isViewable(file) -> showDocument(file)
    else -> context.openFile(file)
}

@Composable
fun rememberFileOpener(): (ViewableFile) -> Unit {
    val context = LocalContext.current
    val lightbox = LocalLightbox.current
    return remember(context, lightbox) { { file -> lightbox.open(context, file) } }
}

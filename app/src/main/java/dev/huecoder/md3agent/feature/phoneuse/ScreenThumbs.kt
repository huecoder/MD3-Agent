package dev.huecoder.md3agent.feature.phoneuse

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Phone_android
import dev.huecoder.md3agent.system.control.OwnScreen

@Composable
fun rememberFrame(screen: OwnScreen): Bitmap? {
    val frame by screen.frame.collectAsStateWithLifecycle()
    return frame
}

@Composable
fun LastFrame(frame: Bitmap?, modifier: Modifier = Modifier, isLive: Boolean = false, fillWidth: Boolean = true) {
    val image = remember(frame) { frame?.asImageBitmap() }
    val width = if (fillWidth) Modifier.fillMaxWidth() else Modifier
    Box(modifier.then(width).aspectRatio(if (frame == null) FALLBACK_RATIO else frame.width.toFloat() / frame.height).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.matchParentSize().alpha(if (isLive) 1f else FINISHED_ALPHA)) else EmptyScreen(Modifier.matchParentSize())
    }
}

@Composable
fun ScreenThumb(screen: OwnScreen?, lastFrame: Bitmap?, isLive: Boolean, modifier: Modifier = Modifier) {
    val frame = screen?.let { rememberFrame(it) } ?: lastFrame
    val image = remember(frame) { frame?.asImageBitmap() }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        if (image == null) {
            Icon(MaterialSymbols.Rounded.Phone_android, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(EMPTY_ICON))
        } else {
            Image(
                image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.matchParentSize().alpha(if (isLive) 1f else FINISHED_ALPHA),
            )
        }
    }
}

@Composable
fun AppIcon(packageName: String, size: Dp, modifier: Modifier = Modifier) {
    val packages = LocalContext.current.packageManager
    val icon = remember(packageName) { runCatching { packages.getApplicationIcon(packageName).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull() } ?: return
    Image(icon, contentDescription = null, modifier = modifier.size(size))
}

private const val FINISHED_ALPHA = 0.55f
private const val FALLBACK_RATIO = 0.46f
private const val ICON_PX = 64
private val EMPTY_ICON = 18.dp

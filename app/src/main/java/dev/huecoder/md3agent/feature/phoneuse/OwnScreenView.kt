package dev.huecoder.md3agent.feature.phoneuse

import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Phone_android
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.system.control.OwnScreen

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OwnScreenView(screen: OwnScreen, settings: PhoneUseSettings, modifier: Modifier = Modifier, isTouchable: Boolean = false, showCursor: Boolean = true) {
    val frame by screen.frame.collectAsStateWithLifecycle()
    val app by screen.app.collectAsStateWithLifecycle()
    val hasApp = app != null
    var scale by remember { mutableFloatStateOf(1f) }
    val touch = if (isTouchable) {
        Modifier.pointerInteropFilter { event ->
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) screen.session.noteUser("touched your own screen at ${(event.x / scale).toInt()},${(event.y / scale).toInt()}")
            if (action in FORWARDED) screen.touch(action, event.x / scale, event.y / scale)
            true
        }
    } else {
        Modifier
    }
    Box(modifier.aspectRatio(screen.size.x.toFloat() / screen.size.y).onSizeChanged { scale = it.width.toFloat() / screen.size.x }.then(touch)) {
        if (hasApp) Frame(frame) else EmptyScreen(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
        if (showCursor && hasApp) {
            val cursor by screen.session.cursor.collectAsStateWithLifecycle()
            CursorLayer(cursor.copy(x = cursor.x?.times(scale), y = cursor.y?.times(scale)), settings, NO_ACKNOWLEDGEMENTS)
        }
    }
}

@Composable
internal fun EmptyScreen(modifier: Modifier) {
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(MaterialSymbols.Rounded.Phone_android, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.own_screen_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Frame(frame: Bitmap?) {
    val image = remember(frame) { frame?.asImageBitmap() } ?: return
    Canvas(Modifier.fillMaxSize()) {
        drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
    }
}

private val FORWARDED = setOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)
private val NO_ACKNOWLEDGEMENTS = CursorAcknowledgements({}, {})

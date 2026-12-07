package dev.huecoder.md3agent.ui.components

import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import dev.huecoder.md3agent.ui.navigation.SlideBackHandler
import dev.huecoder.md3agent.ui.navigation.SlideEdge
import dev.huecoder.md3agent.ui.navigation.rememberSlideBack
import dev.huecoder.md3agent.ui.navigation.slideBack
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    val back = rememberSlideBack()
    val scope = rememberCoroutineScope()
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    val dismissed = remember { AtomicBoolean(false) }
    val dismiss = remember { { if (dismissed.compareAndSet(false, true)) latestDismiss() } }
    var sheetTop by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        modifier = Modifier.slideBack(back, SlideEdge.BOTTOM),
        sheetState = sheetState,
        containerColor = containerColor,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        SlideBackHandler(enabled = sheetState.isVisible, back = back) {
            sheetState.hide()
            dismiss()
        }
        TapAboveToDismiss(sheetTop = { sheetTop }) { scope.launch { sheetState.hide() }.invokeOnCompletion { dismiss() } }
        Column(modifier.fillMaxWidth().onGloballyPositioned { sheetTop = it.boundsInWindow().top }) { content() }
    }
}

@Composable
private fun TapAboveToDismiss(sheetTop: () -> Float, onTap: () -> Unit) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val slop = remember(view) { ViewConfiguration.get(view.context).scaledTouchSlop }
    val latestTop by rememberUpdatedState(sheetTop)
    val latestTap by rememberUpdatedState(onTap)
    DisposableEffect(window) {
        val original = window.callback
        window.callback = object : Window.Callback by original {
            private var downX = 0f
            private var downY = 0f
            private var armed = false

            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                        armed = downY < latestTop()
                    }
                    MotionEvent.ACTION_UP -> {
                        val still = kotlin.math.hypot(event.x - downX, event.y - downY) < slop
                        if (armed && still && event.y < latestTop()) latestTap()
                        armed = false
                    }
                    MotionEvent.ACTION_CANCEL -> armed = false
                }
                return original.dispatchTouchEvent(event)
            }
        }
        onDispose { window.callback = original }
    }
}

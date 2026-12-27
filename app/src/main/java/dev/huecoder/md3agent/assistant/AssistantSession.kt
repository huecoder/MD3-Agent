package dev.huecoder.md3agent.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.MainActivity
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.system.control.ScreenRegion
import dev.huecoder.md3agent.system.control.ScreenshotResult
import dev.huecoder.md3agent.ui.avatar.ProvideAgentLook
import dev.huecoder.md3agent.ui.haptics.ProvideHaptics
import dev.huecoder.md3agent.ui.haptics.clickHaptics
import dev.huecoder.md3agent.ui.navigation.LaunchTarget
import dev.huecoder.md3agent.ui.theme.AssistantTheme
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AssistantSession(context: Context) :
    VoiceInteractionSession(context),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val container = (context.applicationContext as App).container

    private var activation = 0
    private var contentHost: FrameLayout? = null
    private var backHandler: (() -> Boolean)? = null
    private var mounting: Job? = null

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onCreateContentView(): View {
        configureWindow()
        return FrameLayout(context).also { host ->
            host.viewTreeObserver.addOnDrawListener(SystemPanCanceller(host))
            contentHost = host
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        container.screenContext.clear()
        activation += 1
        window.window?.let {
            it.clearFlags(UNTOUCHABLE_FLAGS)
            it.decorView.visibility = View.VISIBLE
        }
        contentHost?.let { host ->
            host.translationY = 0f
            host.alpha = 1f
        }
        mountWhenSettingsReady(activation)
        container.visibility.onOverlayShown(true)
        container.assistant.onShown(close = ::hide, resume = ::restoreAfterPicker)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        captureScreenElements()
    }

    override fun onHide() {
        mounting?.cancel()
        contentHost?.removeAllViews()
        viewModelStore.clear()
        window.window?.clearFlags(UNTOUCHABLE_FLAGS)
        backHandler = null
        container.assistant.onHidden()
        container.visibility.onOverlayShown(false)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onHide()
    }

    override fun onBackPressed() {
        if (backHandler?.invoke() != true) super.onBackPressed()
    }

    override fun onHandleAssist(state: AssistState) {
        container.screenContext.recordStructure(state.assistStructure)
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        container.screenContext.recordScreenshot(screenshot)
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        super.onDestroy()
    }

    private fun configureWindow() {
        window.window?.let { sessionWindow ->
            sessionWindow.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            WindowCompat.setDecorFitsSystemWindows(sessionWindow, false)
            sessionWindow.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            sessionWindow.setGravity(Gravity.FILL)
            sessionWindow.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            sessionWindow.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            sessionWindow.decorView.let { decor ->
                decor.setViewTreeLifecycleOwner(this)
                decor.setViewTreeViewModelStoreOwner(this)
                decor.setViewTreeSavedStateRegistryOwner(this)
            }
        }
    }

    private fun mountWhenSettingsReady(shownActivation: Int) {
        mounting?.cancel()
        mounting = container.applicationScope.launch(Dispatchers.Main.immediate) {
            withTimeoutOrNull(SETTINGS_WAIT_MS) { container.assistantSettings.first { it != null } }
            mountContent(shownActivation)
        }
    }

    private fun mountContent(shownActivation: Int) {
        val host = contentHost ?: return
        host.removeAllViews()
        val overlay = ComposeView(context).apply {
            setContent {
                AssistantTheme {
                    ProvideAgentLook {
                        ProvideHaptics {
                            Box(Modifier.clickHaptics()) {
                                AssistantOverlay(
                                    activation = shownActivation,
                                    onDismiss = ::hide,
                                    onOpenInApp = ::openInApp,
                                    onPickAttachment = ::pickAttachment,
                                    onCaptureScreen = ::captureScreen,
                                    onBackHandler = { backHandler = it },
                                )
                            }
                        }
                    }
                }
            }
        }
        host.addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun captureScreenElements() {
        container.applicationScope.launch(Dispatchers.Default) {
            container.phoneControl.describeFrontScreen(SCREEN_ELEMENTS_CHARS)?.let { screen ->
                container.screenContext.recordElements(screen.packageName, screen.text)
            }
        }
    }

    private fun pickAttachment(source: AttachSource) {
        makeUntouchable()
        context.startActivity(AttachPickerActivity.intent(context, source))
    }

    private fun makeUntouchable() {
        window.window?.let {
            it.addFlags(UNTOUCHABLE_FLAGS)
            it.decorView.visibility = View.INVISIBLE
        }
    }

    private fun restoreAfterPicker() {
        window.window?.let {
            it.clearFlags(UNTOUCHABLE_FLAGS)
            it.decorView.visibility = View.VISIBLE
        }
    }

    private suspend fun captureScreen(): ScreenCapture {
        val live = runCatching { captureWithoutOverlay() }.getOrElse { ScreenCapture.Failed(it.message.orEmpty()) }
        return if (live is ScreenCapture.Image) live else runCatching { systemScreenshot() }.getOrNull() ?: live
    }

    private suspend fun captureWithoutOverlay(): ScreenCapture {
        if (!container.phoneControl.isReady()) return ScreenCapture.Failed(context.getString(R.string.overlay_screenshot_no_phone_control))
        val decor = window.window?.decorView
        decor?.visibility = View.INVISIBLE
        try {
            delay(OVERLAY_HIDE_WAIT_MS)
            return when (val shot = container.phoneControl.main.screenshot(ScreenRegion.Full, marks = false)) {
                is ScreenshotResult.Captured -> ScreenCapture.Image(shot.jpeg)
                is ScreenshotResult.Failed -> ScreenCapture.Failed(shot.reason)
            }
        } finally {
            decor?.visibility = View.VISIBLE
        }
    }

    private suspend fun systemScreenshot(): ScreenCapture? {
        val bitmap = container.screenContext.latest.value?.screenshot ?: return null
        return withContext(Dispatchers.IO) {
            val bytes = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, SYSTEM_SCREENSHOT_QUALITY, bytes)
            bytes.toByteArray().takeIf { it.isNotEmpty() }?.let { ScreenCapture.Image(it) }
        }
    }

    private fun openInApp(chatId: String?) {
        val intent = if (chatId == null) {
            MainActivity.targetIntent(context, LaunchTarget.NEW_CHAT)
        } else {
            MainActivity.chatIntent(context, chatId)
        }
        startAssistantActivity(intent)
        hide()
    }

    private class SystemPanCanceller(private val target: View) : ViewTreeObserver.OnDrawListener {
        private val location = IntArray(2)

        override fun onDraw() {
            target.getLocationInWindow(location)
            if (location[1] != 0) target.translationY -= location[1]
        }
    }

    private companion object {
        const val UNTOUCHABLE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        const val SCREEN_ELEMENTS_CHARS = 6_000
        const val OVERLAY_HIDE_WAIT_MS = 200L
        const val SETTINGS_WAIT_MS = 1_500L
        const val SYSTEM_SCREENSHOT_QUALITY = 85
    }
}

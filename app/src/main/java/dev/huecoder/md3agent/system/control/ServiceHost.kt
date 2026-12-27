package dev.huecoder.md3agent.system.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal fun windowKind(type: Int): WindowKind = when (type) {
    AccessibilityWindowInfo.TYPE_APPLICATION -> WindowKind.APP
    AccessibilityWindowInfo.TYPE_INPUT_METHOD -> WindowKind.KEYBOARD
    AccessibilityWindowInfo.TYPE_SYSTEM -> WindowKind.SYSTEM
    AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> WindowKind.OVERLAY
    else -> WindowKind.OTHER
}

internal fun globalAction(key: GlobalKey): Int = when (key) {
    GlobalKey.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
    GlobalKey.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
    GlobalKey.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
    GlobalKey.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
    GlobalKey.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
    GlobalKey.LOCK_SCREEN -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
    GlobalKey.SCREENSHOT -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
}

internal const val ALREADY_SHOWN = "You already work on the user's screen, there is nothing to move"

internal fun refused(key: GlobalKey): String = "The system refused ${key.key}"

internal class ServiceHost(private val service: AccessibilityService, override val injector: InputInjector) : PhoneHost {
    private val gestures = PhoneGestures(service)
    private val windowManager = service.getSystemService(WindowManager::class.java)

    override val isOwnScreen = false

    override val size: Point get() = windowManager.realDisplaySize()

    override val cutouts: List<ScreenBox>
        get() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
            return windowManager.maximumWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty().map(ScreenBox::of)
        }

    override fun windows(): List<UiWindow> = service.windows.map { window ->
        UiWindow(windowKind(window.type), window.isActive, window.isFocused, Rect().also(window::getBoundsInScreen)) { window.root?.let(::ServiceNode) }
    }

    override fun activeRoot(): UiNode? {
        val root = service.rootInActiveWindow ?: return null
        val window = root.window ?: return ServiceNode(root)
        val elsewhere = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && window.displayId != Display.DEFAULT_DISPLAY
        return if (elsewhere || window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) null else ServiceNode(root)
    }

    override fun fullRoot(root: UiNode?): UiNode? = root

    override fun forget() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) service.clearCache() else service.rootInActiveWindow?.refresh()
    }

    override suspend fun <T> withQuietKeyboard(wasOpen: Boolean, block: suspend () -> T): T {
        val controller = service.softKeyboardController
        val previous = controller.showMode
        if (!controller.setShowMode(AccessibilityService.SHOW_MODE_HIDDEN)) return block()
        if (wasOpen) delay(KEYBOARD_HIDE_MS)
        try {
            return block()
        } finally {
            controller.setShowMode(previous)
        }
    }

    override suspend fun tap(x: Int, y: Int): Boolean = gestures.tap(x, y)

    override suspend fun longPress(x: Int, y: Int): Boolean = gestures.longPress(x, y)

    override suspend fun doubleTap(x: Int, y: Int): Boolean = gestures.doubleTap(x, y)

    override suspend fun swipe(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean = gestures.swipe(from, to, durationMs)

    override suspend fun swipeAndHold(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean = gestures.swipeAndHold(from, to, durationMs)

    override suspend fun drag(points: List<ScreenPoint>, durationMs: Long): Boolean = gestures.path(points, durationMs)

    override suspend fun press(key: GlobalKey): String? = if (service.performGlobalAction(globalAction(key))) null else refused(key)

    override suspend fun start(intent: Intent) = service.startActivity(intent)

    override suspend fun returnTo(packageName: String): Boolean = false

    override suspend fun showUser(): String = ALREADY_SHOWN

    override suspend fun holderOf(packageName: String): AppHolder? = null

    override suspend fun grab(): Grab = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) Grab.Error(NEEDS_ANDROID_11) else grab(attempt = 0)

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun grab(attempt: Int): Grab {
        var failure = 0
        val bitmap = suspendCancellableCoroutine { continuation ->
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                service.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                        val hardware = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                        val software = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                        hardware?.recycle()
                        screenshot.hardwareBuffer.close()
                        if (continuation.isActive) continuation.resume(software) else software?.recycle()
                    }

                    override fun onFailure(errorCode: Int) {
                        failure = errorCode
                        if (continuation.isActive) continuation.resume(null)
                    }
                },
            )
        }
        if (bitmap != null) return Grab.Image(bitmap)
        if (failure == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT && attempt < MAX_RETRIES) {
            delay(RETRY_DELAY_MS)
            return grab(attempt + 1)
        }
        return Grab.Error(if (failure == 0) EMPTY_SCREENSHOT else failureText(failure))
    }

    private fun failureText(code: Int): String = when (code) {
        AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "Phone control is not allowed to take screenshots"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "Screenshots are limited to about one per second, try again"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> "The display is not available for screenshots"
        ERROR_SECURE_WINDOW -> "The app on screen blocks screenshots (secure window), rely on phone_screen text instead"
        else -> "The system could not take a screenshot (code $code)"
    }

    private companion object {
        const val KEYBOARD_HIDE_MS = 300L
        const val NEEDS_ANDROID_11 = "Screenshots need Android 11 or newer, use phone_screen text instead"
        const val EMPTY_SCREENSHOT = "The system returned an empty screenshot"
        const val ERROR_SECURE_WINDOW = 6
        const val MAX_RETRIES = 2
        const val RETRY_DELAY_MS = 1_100L
    }
}

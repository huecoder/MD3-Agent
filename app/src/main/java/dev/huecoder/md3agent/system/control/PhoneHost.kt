package dev.huecoder.md3agent.system.control

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect

internal enum class WindowKind(val label: String) { APP("app"), KEYBOARD("keyboard"), SYSTEM("system"), OVERLAY("overlay"), OTHER("other") }

internal class UiWindow(val kind: WindowKind, val isActive: Boolean, val isFocused: Boolean, val bounds: Rect, private val loadRoot: () -> UiNode?) {
    val root: UiNode? by lazy(LazyThreadSafetyMode.NONE) { loadRoot() }
}

internal enum class AppHolder { USER, OTHER_AGENT }

internal sealed interface Grab {
    class Image(val bitmap: Bitmap) : Grab
    data class Error(val reason: String) : Grab
}

internal interface InputInjector {
    suspend fun tap(x: Int, y: Int): Boolean

    suspend fun longPress(x: Int, y: Int, durationMs: Long): Boolean

    suspend fun swipe(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean

    suspend fun enter(): Boolean
}

internal interface PhoneHost {
    val isOwnScreen: Boolean
    val size: Point
    val cutouts: List<ScreenBox>
    val injector: InputInjector

    fun windows(): List<UiWindow>

    fun activeRoot(): UiNode?

    fun fullRoot(root: UiNode?): UiNode?

    fun forget()

    suspend fun <T> withQuietKeyboard(wasOpen: Boolean, block: suspend () -> T): T

    suspend fun tap(x: Int, y: Int): Boolean

    suspend fun longPress(x: Int, y: Int): Boolean

    suspend fun doubleTap(x: Int, y: Int): Boolean

    suspend fun swipe(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean

    suspend fun swipeAndHold(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean

    suspend fun drag(points: List<ScreenPoint>, durationMs: Long): Boolean

    suspend fun press(key: GlobalKey): String?

    suspend fun start(intent: Intent)

    suspend fun returnTo(packageName: String): Boolean

    suspend fun showUser(): String?

    suspend fun holderOf(packageName: String): AppHolder?

    suspend fun grab(): Grab
}

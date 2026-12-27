package dev.huecoder.md3agent.system.control

import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import dev.huecoder.md3agent.system.server.IPhoneServer
import dev.huecoder.md3agent.system.server.WireScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal class ServerHost(private val context: Context, private val server: IPhoneServer, private val own: OwnScreen? = null) : PhoneHost {
    private val displayId = own?.displayId ?: Display.DEFAULT_DISPLAY
    private val input = ServerInput(server, displayId)
    private var seen: List<UiWindow> = emptyList()
    private var seenAt = 0L
    private var seenEverything = false

    override val isOwnScreen = own != null

    override val size: Point get() = own?.size ?: context.getSystemService(WindowManager::class.java).realDisplaySize()

    override val cutouts: List<ScreenBox> = emptyList()

    override val injector: InputInjector = input

    override fun windows(): List<UiWindow> = look(everything = false)

    override fun activeRoot(): UiNode? = activeRootOf(windows())

    private fun activeRootOf(windows: List<UiWindow>): UiNode? {
        val apps = windows.filter { it.kind != WindowKind.OVERLAY && it.kind != WindowKind.KEYBOARD && it.root != null }
        val current = if (isOwnScreen) apps.firstOrNull { it.isFocused } else apps.firstOrNull { it.isActive }
        val front = current ?: apps.firstOrNull { it.isActive || it.isFocused } ?: apps.firstOrNull { it.kind == WindowKind.APP } ?: apps.firstOrNull()
        return front?.root
    }

    override fun fullRoot(root: UiNode?): UiNode? {
        look(everything = true)
        return activeRoot()
    }

    override fun forget() {
        seenAt = 0L
    }

    @Synchronized
    private fun look(everything: Boolean): List<UiWindow> {
        val fresh = SystemClock.uptimeMillis() - seenAt < FRESH_MS
        if (fresh && (seenEverything || !everything)) return seen
        val windows = WireScreen.decode(server.read(displayId, everything)).map { window ->
            UiWindow(windowKind(window.type), window.active, window.focused, Rect(window.left, window.top, window.right, window.bottom)) {
                ServerNode.tree(window.nodes, ::reload, ::act)
            }
        }
        seen = windows
        seenAt = SystemClock.uptimeMillis()
        seenEverything = everything
        own?.showsApp(activeRootOf(windows)?.packageName)
        return windows
    }

    private fun reload(id: Int) = server.node(id)?.let(WireScreen::decodeNode)

    private fun act(id: Int, action: Int, text: String?): Boolean = server.act(id, action, text).also { forget() }

    override suspend fun <T> withQuietKeyboard(wasOpen: Boolean, block: suspend () -> T): T = block()

    override suspend fun tap(x: Int, y: Int): Boolean = acting { input.tap(x, y) }

    override suspend fun longPress(x: Int, y: Int): Boolean = acting { input.longPress(x, y, PhoneGestures.LONG_PRESS_MS) }

    override suspend fun doubleTap(x: Int, y: Int): Boolean = acting { input.tap(x, y, times = 2) }

    override suspend fun swipe(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean = acting { input.swipe(from, to, durationMs) }

    override suspend fun swipeAndHold(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean =
        acting { input.stroke(listOf(from, to), durationMs, PhoneGestures.HOLD_MS) }

    override suspend fun drag(points: List<ScreenPoint>, durationMs: Long): Boolean = acting { input.stroke(points, durationMs, 0) }

    override suspend fun press(key: GlobalKey): String? = acting {
        when {
            !isOwnScreen -> if (server.global(globalAction(key))) null else refused(key)
            key == GlobalKey.BACK -> if (server.key(displayId, KeyEvent.KEYCODE_BACK)) null else refused(key)
            else -> OWN_SCREEN_KEYS
        }
    }

    override suspend fun returnTo(packageName: String): Boolean = own != null && acting { runInterruptible(Dispatchers.IO) { own.returnTo(packageName) } }

    override suspend fun showUser(): String? {
        if (own == null) return ALREADY_SHOWN
        return acting { if (runInterruptible(Dispatchers.IO) { own.giveToUser() }) null else "Your background screen has no app to show" }
    }

    override suspend fun start(intent: Intent) = acting {
        runInterruptible(Dispatchers.IO) { server.start(displayId, intent.toUri(Intent.URI_INTENT_SCHEME)) }?.let { error(it) }
        Unit
    }

    override suspend fun holderOf(packageName: String): AppHolder? {
        if (!isOwnScreen) return null
        val displays = runInterruptible(Dispatchers.IO) { server.displaysShowing(packageName) }.filter { it != displayId }
        return when {
            displays.isEmpty() -> null
            Display.DEFAULT_DISPLAY in displays -> AppHolder.USER
            else -> AppHolder.OTHER_AGENT
        }
    }

    override suspend fun grab(): Grab {
        if (own != null) return own.picture()?.let(Grab::Image) ?: Grab.Error("Your own screen is empty, open an app on it first")
        val bitmap = runInterruptible(Dispatchers.IO) { server.screenshot() }
        return bitmap?.let(Grab::Image) ?: Grab.Error("The system could not take a screenshot, the app on screen may block it")
    }

    private suspend fun <T> acting(block: suspend () -> T): T = try {
        block()
    } finally {
        forget()
    }

    private companion object {
        const val FRESH_MS = 50L
        const val OWN_SCREEN_KEYS = "Your own screen has only the back button. Use open_app to switch apps, or pass screen=phone to work on the user's screen"
    }
}

package dev.huecoder.md3agent.system.server

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.view.Surface
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
internal class PrivateDisplays {
    private val open = ConcurrentHashMap<Int, VirtualDisplay>()
    private val manager: DisplayManager by lazy {
        DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ShellContext(systemContext()))
    }

    fun open(surface: Surface, width: Int, height: Int, dpi: Int): Int {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { "A separate screen needs Android 13 or newer" }
        val display = manager.createVirtualDisplay(NAME, width, height, dpi, surface, flags()) ?: error("The system did not create the screen")
        val id = display.display.displayId
        open[id] = display
        keyboard(id, onDisplay = false)
        return id
    }

    fun close(displayId: Int) {
        open.remove(displayId)?.release()
    }

    val ids: List<Int> get() = open.keys.toList()

    fun keyboard(displayId: Int, onDisplay: Boolean) {
        runCatching {
            val windows = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null)!!
            Class.forName("android.view.IWindowManager")
                .getMethod("setDisplayImePolicy", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(windows, displayId, if (onDisplay) IME_ON_DISPLAY else IME_HIDDEN)
        }
    }

    private fun flags(): Int {
        val base = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
            SUPPORTS_TOUCH or DESTROY_CONTENT_ON_REMOVAL or TRUSTED or OWN_DISPLAY_GROUP or ALWAYS_UNLOCKED or TOUCH_FEEDBACK_DISABLED
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) base or OWN_FOCUS or KEEP_TOP_FOCUS else base
    }

    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName(): String = SHELL_PACKAGE

        override fun getOpPackageName(): String = SHELL_PACKAGE
    }

    companion object {
        fun systemContext(): Context {
            val threads = Class.forName("android.app.ActivityThread")
            val thread = threads.getMethod("currentActivityThread").invoke(null) ?: threads.getMethod("systemMain").invoke(null)
            return threads.getMethod("getSystemContext").invoke(thread) as Context
        }

        private const val NAME = "agent-screen"
        private const val SHELL_PACKAGE = "com.android.shell"
        private const val SUPPORTS_TOUCH = 1 shl 6
        private const val DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        private const val TRUSTED = 1 shl 10
        private const val OWN_DISPLAY_GROUP = 1 shl 11
        private const val ALWAYS_UNLOCKED = 1 shl 12
        private const val TOUCH_FEEDBACK_DISABLED = 1 shl 13
        private const val OWN_FOCUS = 1 shl 14
        private const val KEEP_TOP_FOCUS = 1 shl 16
        private const val IME_ON_DISPLAY = 0
        private const val IME_HIDDEN = 2
    }
}

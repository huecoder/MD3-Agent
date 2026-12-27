package dev.huecoder.md3agent.system.control

import android.view.Display
import android.view.KeyEvent
import dev.huecoder.md3agent.system.server.IPhoneServer
import dev.huecoder.md3agent.system.server.PhoneServerLink
import dev.huecoder.md3agent.system.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal class ServerInput(private val server: IPhoneServer, private val displayId: Int) : InputInjector {
    override suspend fun tap(x: Int, y: Int): Boolean = tap(x, y, times = 1)

    suspend fun tap(x: Int, y: Int, times: Int): Boolean = stroke(listOf(ScreenPoint(x, y)), 0, PhoneGestures.TAP_MS, times)

    override suspend fun longPress(x: Int, y: Int, durationMs: Long): Boolean = stroke(listOf(ScreenPoint(x, y)), 0, durationMs)

    override suspend fun swipe(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean = stroke(listOf(from, to), durationMs, 0)

    override suspend fun enter(): Boolean = runInterruptible(Dispatchers.IO) { server.key(displayId, KeyEvent.KEYCODE_ENTER) }

    suspend fun stroke(points: List<ScreenPoint>, durationMs: Long, holdMs: Long, times: Int = 1): Boolean = runInterruptible(Dispatchers.IO) {
        server.stroke(displayId, points.flatMap { listOf(it.x, it.y) }.toIntArray(), durationMs, holdMs, times)
    }
}

internal class FallbackInput(private val link: PhoneServerLink, private val shell: suspend () -> Shell?) : InputInjector {
    override suspend fun tap(x: Int, y: Int): Boolean = send("input tap $x $y") { it.tap(x, y) }

    override suspend fun longPress(x: Int, y: Int, durationMs: Long): Boolean =
        send("input swipe $x $y $x $y $durationMs") { it.longPress(x, y, durationMs) }

    override suspend fun swipe(from: ScreenPoint, to: ScreenPoint, durationMs: Long): Boolean =
        send("input swipe ${from.x} ${from.y} ${to.x} ${to.y} $durationMs") { it.swipe(from, to, durationMs) }

    override suspend fun enter(): Boolean = send("input keyevent ${KeyEvent.KEYCODE_ENTER}") { it.enter() }

    private suspend fun send(command: String, direct: suspend (ServerInput) -> Boolean): Boolean {
        val server = link.connectOrNull()
        if (server != null && runCatching { direct(ServerInput(server, Display.DEFAULT_DISPLAY)) }.getOrDefault(false)) return true
        val active = shell() ?: return false
        return runCatching { active.run(command, TIMEOUT_MS).exitCode == 0 }.getOrDefault(false)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}

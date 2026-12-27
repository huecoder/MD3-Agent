package dev.huecoder.md3agent.system.server

import android.graphics.Bitmap
import android.os.IBinder
import android.view.Display
import android.view.Surface
import dev.huecoder.md3agent.system.shell.ProcessRunner
import java.util.concurrent.ConcurrentHashMap
import kotlin.system.exitProcess

class PhoneServer : IPhoneServer.Stub() {
    private val screens = ScreenWatcher()
    private val input by lazy { TouchInput() }
    private val displays = PrivateDisplays()
    private val apps by lazy { AppTasks() }
    private val userTasks = ConcurrentHashMap.newKeySet<Int>()

    override fun destroy() {
        displays.ids.forEach(::closeReturning)
        screens.close()
        exitProcess(0)
    }

    override fun own(owner: IBinder) = owner.linkToDeath({ destroy() }, 0)

    override fun read(displayId: Int, everything: Boolean): ByteArray = answering { screens.read(displayId, everything) }

    override fun node(id: Int): ByteArray? = answering { screens.refresh(id) }

    override fun act(id: Int, action: Int, text: String?): Boolean = answering { screens.act(id, action, text) }

    override fun stroke(displayId: Int, points: IntArray, durationMs: Long, holdMs: Long, times: Int): Boolean =
        answering { input.stroke(displayId, points, durationMs, holdMs, times) }

    override fun pointer(displayId: Int, action: Int, x: Float, y: Float) = answering { input.pointer(displayId, action, x, y) }

    override fun key(displayId: Int, code: Int): Boolean = answering { input.key(displayId, code) }

    override fun global(action: Int): Boolean = answering { screens.global(action) }

    override fun start(displayId: Int, intentUri: String): String? = answering {
        if (displayId != Display.DEFAULT_DISPLAY) userTasks += apps.on(Display.DEFAULT_DISPLAY).map { it.id }
        val result = ProcessRunner.run(listOf("/system/bin/cmd", "activity", "start-activity", "--display", displayId.toString(), intentUri), START_TIMEOUT_MS)
        val output = "${result.stdout}\n${result.stderr}".trim()
        val problem = output.lineSequence().firstOrNull { it.startsWith("Error") || it.contains("Exception:") }
        when {
            problem != null -> problem.trim()
            result.exitCode != 0 -> output.ifEmpty { "the system refused to start it" }
            else -> null
        }
    }

    override fun displaysShowing(packageName: String): IntArray = answering { screens.displaysShowing(packageName) }

    override fun tasks(displayId: Int): List<String> = answering { apps.on(displayId).map(AppTask::encode) }

    override fun moveTask(taskId: Int, displayId: Int) = answering {
        if (displayId != Display.DEFAULT_DISPLAY) userTasks += taskId
        apps.move(taskId, displayId)
    }

    override fun focusTask(taskId: Int) = answering { apps.focus(taskId) }

    override fun screenshot(): Bitmap? = answering { screens.screenshot() }

    override fun openDisplay(surface: Surface, width: Int, height: Int, dpi: Int): Int = answering { displays.open(surface, width, height, dpi) }

    override fun closeDisplay(displayId: Int) = answering { closeReturning(displayId) }

    override fun keyboard(displayId: Int, onDisplay: Boolean) = answering { displays.keyboard(displayId, onDisplay) }

    private fun closeReturning(displayId: Int) {
        runCatching {
            val borrowed = apps.on(displayId).filter { it.id in userTasks }
            if (borrowed.isNotEmpty()) {
                val current = apps.on(Display.DEFAULT_DISPLAY).firstOrNull { it.isVisible }
                borrowed.asReversed().forEach { apps.move(it.id, Display.DEFAULT_DISPLAY) }
                current?.let { apps.focus(it.id) }
            }
        }
        displays.close(displayId)
    }

    private fun <T> answering(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        val cause = generateSequence<Throwable>(e) { it.cause }.last()
        throw IllegalStateException("${cause.javaClass.simpleName}: ${cause.message}")
    }

    private companion object {
        const val START_TIMEOUT_MS = 10_000L
    }
}

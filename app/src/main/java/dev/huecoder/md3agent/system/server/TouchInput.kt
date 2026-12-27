package dev.huecoder.md3agent.system.server

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import java.util.concurrent.ConcurrentHashMap

internal class TouchInput {
    private val manager: Any = runCatching { Class.forName("android.hardware.input.InputManagerGlobal") }
        .getOrElse { Class.forName("android.hardware.input.InputManager") }
        .getMethod("getInstance").invoke(null)!!
    private val injectMethod = manager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    private val displayMethod = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
    private val pressedSince = ConcurrentHashMap<Int, Long>()

    fun stroke(displayId: Int, points: IntArray, durationMs: Long, holdMs: Long, times: Int): Boolean {
        val route = TouchRoute(points)
        repeat(times) { round ->
            if (round > 0) Thread.sleep(REPEAT_GAP_MS)
            if (!strokeOnce(displayId, route, durationMs, holdMs)) return false
        }
        return true
    }

    private fun strokeOnce(displayId: Int, route: TouchRoute, durationMs: Long, holdMs: Long): Boolean {
        val downAt = SystemClock.uptimeMillis()
        val (startX, startY) = route.at(0f)
        if (!touch(displayId, MotionEvent.ACTION_DOWN, downAt, startX, startY, WAIT_FOR_RESULT)) return false
        var lifted = false
        try {
            while (true) {
                val elapsed = SystemClock.uptimeMillis() - downAt
                if (elapsed >= durationMs + holdMs) break
                val (x, y) = route.at(if (durationMs == 0L) 1f else elapsed.toFloat() / durationMs)
                touch(displayId, MotionEvent.ACTION_MOVE, downAt, x, y, ASYNC)
                Thread.sleep(FRAME_MS)
            }
            val (endX, endY) = route.at(1f)
            touch(displayId, MotionEvent.ACTION_MOVE, downAt, endX, endY, ASYNC)
            lifted = touch(displayId, MotionEvent.ACTION_UP, downAt, endX, endY, WAIT_FOR_RESULT)
            return lifted
        } finally {
            if (!lifted) touch(displayId, MotionEvent.ACTION_CANCEL, downAt, startX, startY, ASYNC)
        }
    }

    fun pointer(displayId: Int, action: Int, x: Float, y: Float) {
        val downAt = if (action == MotionEvent.ACTION_DOWN) {
            SystemClock.uptimeMillis().also { pressedSince[displayId] = it }
        } else {
            pressedSince[displayId] ?: return
        }
        touch(displayId, action, downAt, x, y, ASYNC)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) pressedSince.remove(displayId)
    }

    fun key(displayId: Int, code: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        return listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).all { action ->
            val event = KeyEvent(now, SystemClock.uptimeMillis(), action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD)
            inject(displayId, event, WAIT_FOR_RESULT)
        }
    }

    private fun touch(displayId: Int, action: Int, downAt: Long, x: Float, y: Float, mode: Int): Boolean {
        val finger = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_FINGER
        }
        val spot = MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f
            size = 1f
        }
        val event = MotionEvent.obtain(
            downAt, SystemClock.uptimeMillis(), action, 1, arrayOf(finger), arrayOf(spot),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        try {
            return inject(displayId, event, mode)
        } finally {
            event.recycle()
        }
    }

    private fun inject(displayId: Int, event: InputEvent, mode: Int): Boolean {
        displayMethod.invoke(event, displayId)
        return injectMethod.invoke(manager, event, mode) == true
    }

    private companion object {
        const val ASYNC = 0
        const val WAIT_FOR_RESULT = 1
        const val FRAME_MS = 8L
        const val REPEAT_GAP_MS = 110L
    }
}

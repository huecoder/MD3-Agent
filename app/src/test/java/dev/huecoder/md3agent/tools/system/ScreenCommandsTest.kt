package dev.huecoder.md3agent.tools.system

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenCommandsTest {
    @Test
    fun `commands that act on the user's screen are refused`() {
        listOf(
            "am start -n com.sec.android.app.popupcalculator/.Calculator",
            "sleep 1 && cmd activity start-activity -a android.intent.action.VIEW",
            "monkey -p com.android.chrome 1",
            "input tap 100 200",
            "input -d 0 swipe 1 2 3 4",
            "input touchscreen tap 1 2",
        ).forEach { assertNotNull(it, ScreenCommands.refusal(it, isSubagent = true)) }
    }

    @Test
    fun `ordinary commands go through`() {
        listOf("pm list packages", "am force-stop com.example", "dumpsys battery", "cat input.txt", "echo start am")
            .forEach { assertNull(it, ScreenCommands.refusal(it, isSubagent = true)) }
    }

    @Test
    fun `only the main agent may name the display itself`() {
        val command = "am start --display 0 -n com.example/.Main"
        assertNull(ScreenCommands.refusal(command, isSubagent = false))
        assertNotNull(ScreenCommands.refusal(command, isSubagent = true))
    }
}

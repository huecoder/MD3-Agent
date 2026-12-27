package dev.huecoder.md3agent.system.control

import dev.huecoder.md3agent.system.server.AppTask
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemWindowsTest {
    @Test
    fun `subagents may not press in system windows`() = runTest {
        assertNotNull(SystemWindows.forSubagents.refusal("android", "tap"))
        assertNotNull(SystemWindows.forSubagents.refusal("com.android.settings", "tap"))
        assertNull(SystemWindows.forSubagents.refusal("com.example.shop", "tap"))
    }

    @Test
    fun `the main agent works in settings without asking but not in permission windows`() {
        assertFalse(SystemWindows.needsConsent("com.android.settings"))
        assertTrue(SystemWindows.needsConsent("com.google.android.permissioncontroller"))
    }

    @Test
    fun `only acting in place is guarded`() {
        assertTrue(PhoneAction.TapAt(1, 2).pressesInPlace())
        assertFalse(PhoneAction.Press(GlobalKey.BACK).pressesInPlace())
        assertFalse(PhoneAction.OpenApp("Clock").pressesInPlace())
    }

    @Test
    fun `a task survives the trip`() {
        val task = AppTask(42, "com.example", isHome = false, isVisible = true)
        assertEquals(task, AppTask.decode(task.encode()))
    }
}

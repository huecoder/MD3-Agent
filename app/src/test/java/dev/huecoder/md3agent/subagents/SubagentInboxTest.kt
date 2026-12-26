package dev.huecoder.md3agent.subagents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubagentInboxTest {
    private val inbox = SubagentInbox()

    private fun report(id: String, status: SubagentStatus = SubagentStatus.DONE) = SubagentReport(id, "Title $id", status, "text $id")

    @Test
    fun `an idle chat hears everything at once when the last one is done`() {
        repeat(3) { inbox.started("c") }
        assertNull(inbox.finished("c", listOf(report("a")), chatIsBusy = false))
        assertNull(inbox.finished("c", listOf(report("b")), chatIsBusy = false))
        val delivery = inbox.finished("c", listOf(report("d")), chatIsBusy = false)!!
        assertEquals("Title a, Title b, Title d", delivery.title)
        assertEquals(listOf("a", "b", "d"), SubagentReport.idsIn(delivery.note))
        assertNull(inbox.take("c"))
    }

    @Test
    fun `a working chat gets each report right away`() {
        repeat(2) { inbox.started("c") }
        assertEquals("Title a", inbox.finished("c", listOf(report("a")), chatIsBusy = true)?.title)
        assertEquals("Title b", inbox.finished("c", listOf(report("b")), chatIsBusy = true)?.title)
    }

    @Test
    fun `stopped ones do not wake the chat but are told later`() {
        inbox.started("c")
        assertNull(inbox.finished("c", listOf(report("a", SubagentStatus.STOPPED)), chatIsBusy = false))
        assertTrue(inbox.take("c")!!.note.contains("stopped by the user"))
    }

    @Test
    fun `a stopped last one still releases the reports that wait`() {
        repeat(2) { inbox.started("c") }
        assertNull(inbox.finished("c", listOf(report("a")), chatIsBusy = false))
        assertEquals(2, inbox.finished("c", listOf(report("b", SubagentStatus.STOPPED)), chatIsBusy = false)?.reports?.size)
    }

    @Test
    fun `chats do not mix`() {
        inbox.started("c")
        inbox.started("d")
        assertEquals("Title a", inbox.finished("c", listOf(report("a")), chatIsBusy = false)?.title)
        assertNull(inbox.take("d"))
    }
}

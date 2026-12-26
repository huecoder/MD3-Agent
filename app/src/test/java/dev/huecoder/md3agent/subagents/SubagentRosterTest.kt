package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.chat.ChatTint
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubagentRosterTest {
    private val chef = AgentProfile(id = "a1", name = "Chef", systemPromptTemplate = "You are {agent_name}, a cook.\nBe brief.")
    private val agents = AgentSettings(listOf(AgentProfile(), chef))

    @Test
    fun `no name means the general helper`() = assertEquals(SubagentRole.GENERAL, SubagentRoster.find(null, agents)?.role)

    @Test
    fun `finds roles and the user's agents by name in any case`() {
        assertTrue(SubagentRoster.find("Researcher", agents)!!.readOnly)
        assertEquals("a1", SubagentRoster.find(" chef ", agents)?.agent?.id)
        assertNull(SubagentRoster.find("nobody", agents))
    }

    @Test
    fun `a stored id brings back the same helper`() {
        assertEquals(SubagentRole.REVIEWER, SubagentRoster.resolve(SubagentRole.REVIEWER.agentId, agents).role)
        assertEquals("Chef", SubagentRoster.resolve("a1", agents).agent.name)
        assertEquals(SubagentRole.GENERAL, SubagentRoster.resolve("deleted", agents).role)
    }

    @Test
    fun `the list shows own agents with a one line summary and skips the plain default`() {
        val listed = SubagentRoster.available(agents)
        assertEquals("You are Chef, a cook. Be brief.", listed.single { it.name == "Chef" }.summary)
        assertFalse(listed.any { it.name == AgentProfile.DEFAULT_AGENT_NAME })
    }

    @Test
    fun `colors do not repeat until all are used and own colors stay`() {
        val used = mutableListOf<ChatTint>()
        repeat(SubagentColors.palette.size) { used += SubagentColors.next(AgentProfile(), used) }
        assertEquals(SubagentColors.palette.toSet(), used.toSet())
        assertNotEquals(used.last(), SubagentColors.next(AgentProfile(), used))
        assertEquals(ChatTint.RED, SubagentColors.next(chef.copy(tint = ChatTint.RED), used))
    }
}

package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentSettings

class SubagentProfile(val agent: AgentProfile, val role: SubagentRole?) {
    val readOnly: Boolean get() = role?.readOnly == true
}

object SubagentRoster {
    class Entry(val name: String, val summary: String)

    private const val SUMMARY_CHARS = 160
    private const val ENVIRONMENT = "Today is {weekday}, {date} ({timezone}). Device: {device}, Android {android}, language {locale}."
    private const val NAME_PLACEHOLDER = "{agent_name}"
    private val WHITESPACE = Regex("""\s+""")

    fun available(agents: AgentSettings): List<Entry> =
        SubagentRole.entries.map { Entry(it.key, it.summary) } +
            agents.agents.filter { it.systemPromptTemplate != AgentProfile.DEFAULT_SYSTEM_PROMPT }.map { Entry(it.name, summaryOf(it)) }

    fun find(name: String?, agents: AgentSettings): SubagentProfile? {
        val wanted = name?.trim()?.ifEmpty { null } ?: return profileOf(SubagentRole.GENERAL)
        SubagentRole.named(wanted)?.let { return profileOf(it) }
        val own = agents.agents.firstOrNull { it.name.trim().equals(wanted, ignoreCase = true) } ?: agents.find(wanted)
        return own?.let { SubagentProfile(it, role = null) }
    }

    fun resolve(agentId: String?, agents: AgentSettings): SubagentProfile {
        SubagentRole.ofAgentId(agentId)?.let { return profileOf(it) }
        return agents.find(agentId)?.let { SubagentProfile(it, role = null) } ?: profileOf(SubagentRole.GENERAL)
    }

    private fun profileOf(role: SubagentRole) = SubagentProfile(
        AgentProfile(id = role.agentId, name = role.title, systemPromptTemplate = "${role.instructions}\n$ENVIRONMENT"),
        role,
    )

    private fun summaryOf(agent: AgentProfile): String {
        val text = agent.systemPromptTemplate.replace(NAME_PLACEHOLDER, agent.name).replace(WHITESPACE, " ").trim()
        return if (text.length <= SUMMARY_CHARS) text else text.take(SUMMARY_CHARS).trimEnd() + "…"
    }
}

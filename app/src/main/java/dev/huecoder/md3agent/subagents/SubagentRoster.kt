package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentSettings
import dev.huecoder.md3agent.data.settings.SubagentSettings
import dev.huecoder.md3agent.data.settings.SubagentType
import dev.huecoder.md3agent.data.settings.ToolFilter
import dev.huecoder.md3agent.data.settings.ToolSettings

class SubagentProfile(val agent: AgentProfile, val role: SubagentRole? = null, val type: SubagentType? = null) {
    val readOnly: Boolean get() = role?.readOnly == true
    val filter: ToolFilter? get() = type?.filter ?: role?.filter
    val ownsTools: Boolean get() = role == null && type == null
}

object SubagentRoster {
    class Entry(val name: String, val summary: String)

    private const val SUMMARY_CHARS = 160
    private const val ENVIRONMENT = "Today is {weekday}, {date} ({timezone}). Device: {device}, Android {android}, language {locale}."
    private const val NAME_PLACEHOLDER = "{agent_name}"
    private const val TYPE_PREFIX = "subagent-type:"
    private val WHITESPACE = Regex("""\s+""")

    fun available(agents: AgentSettings, tools: ToolSettings = ToolSettings()): List<Entry> =
        SubagentRole.entries.filter { it != SubagentRole.OPERATOR || tools.phoneUse.hasBackground }.map { Entry(it.key, it.summary) } +
            tools.subagents.types.map { Entry(it.name, it.purpose.ifBlank { it.instructions }.shortened()) } +
            agents.agents.filter { it.systemPromptTemplate != AgentProfile.DEFAULT_SYSTEM_PROMPT }.map { Entry(it.name, summaryOf(it)) }

    fun find(name: String?, agents: AgentSettings, settings: SubagentSettings = SubagentSettings()): SubagentProfile? {
        val wanted = name?.trim()?.ifEmpty { null } ?: return profileOf(SubagentRole.GENERAL)
        SubagentRole.named(wanted)?.let { return profileOf(it) }
        settings.types.firstOrNull { it.name.trim().equals(wanted, ignoreCase = true) }?.let { return profileOf(it) }
        val own = agents.agents.firstOrNull { it.name.trim().equals(wanted, ignoreCase = true) } ?: agents.find(wanted)
        return own?.let { SubagentProfile(it) }
    }

    fun resolve(agentId: String?, agents: AgentSettings, settings: SubagentSettings = SubagentSettings()): SubagentProfile {
        SubagentRole.ofAgentId(agentId)?.let { return profileOf(it) }
        settings.types.firstOrNull { TYPE_PREFIX + it.id == agentId }?.let { return profileOf(it) }
        return agents.find(agentId)?.let { SubagentProfile(it) } ?: profileOf(SubagentRole.GENERAL)
    }

    private fun profileOf(role: SubagentRole) = SubagentProfile(
        AgentProfile(id = role.agentId, name = role.title, systemPromptTemplate = "${role.instructions}\n$ENVIRONMENT"),
        role = role,
    )

    private fun profileOf(type: SubagentType) = SubagentProfile(
        AgentProfile(
            id = TYPE_PREFIX + type.id,
            name = type.name,
            systemPromptTemplate = "${type.instructions.ifBlank { SubagentRole.GENERAL.instructions }}\n$ENVIRONMENT",
        ),
        type = type,
    )

    private fun summaryOf(agent: AgentProfile): String = agent.systemPromptTemplate.replace(NAME_PLACEHOLDER, agent.name).shortened()

    private fun String.shortened(): String {
        val text = replace(WHITESPACE, " ").trim()
        return if (text.length <= SUMMARY_CHARS) text else text.take(SUMMARY_CHARS).trimEnd() + "…"
    }
}

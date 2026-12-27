package dev.huecoder.md3agent.data.settings

import kotlinx.serialization.Serializable

@Serializable
enum class SubagentCalls { ON_REQUEST, PROACTIVE }

@Serializable
enum class SubagentContext { TASK, CHAT }

@Serializable
enum class ToolListMode { EXCEPT, ONLY }

@Serializable
data class ToolFilter(val mode: ToolListMode = ToolListMode.EXCEPT, val tools: Set<String> = emptySet()) {
    fun allows(toolName: String): Boolean = tools.any { matches(it, toolName) } == (mode == ToolListMode.ONLY)

    private fun matches(entry: String, toolName: String): Boolean =
        if (entry.endsWith(WILDCARD)) toolName.startsWith(entry.dropLast(1)) else entry == toolName

    companion object {
        const val WILDCARD = '*'
    }
}

@Serializable
data class SubagentType(
    val id: String,
    val name: String,
    val purpose: String = "",
    val instructions: String = "",
    val filter: ToolFilter = ToolFilter(),
    val model: ModelSelection? = null,
)

@Serializable
data class SubagentSettings(
    val calls: SubagentCalls = SubagentCalls.ON_REQUEST,
    val model: ModelSelection? = null,
    val enabled: Boolean = true,
    val context: SubagentContext = SubagentContext.TASK,
    val atOnce: Int = DEFAULT_AT_ONCE,
    val steps: Int = DEFAULT_STEPS,
    val minutes: Int = DEFAULT_MINUTES,
    val types: List<SubagentType> = emptyList(),
) {
    fun withType(type: SubagentType): SubagentSettings =
        copy(types = if (types.any { it.id == type.id }) types.map { if (it.id == type.id) type else it } else types + type)

    fun withoutType(id: String): SubagentSettings = copy(types = types.filterNot { it.id == id })

    companion object {
        const val DEFAULT_AT_ONCE = 4
        const val MAX_AT_ONCE = 8
        const val DEFAULT_STEPS = 40
        const val MIN_STEPS = 10
        const val MAX_STEPS = 100
        const val DEFAULT_MINUTES = 30
        const val MIN_MINUTES = 5
        const val MAX_MINUTES = 120
        val TOOLS = setOf("run_subagent", "run_swarm", "check_subagents", "stop_subagent")
    }
}

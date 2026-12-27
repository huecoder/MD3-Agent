package dev.huecoder.md3agent.tools.agents

import dev.huecoder.md3agent.data.settings.ToolPermission
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.subagents.SubagentRequest
import dev.huecoder.md3agent.tools.ContextualTool
import dev.huecoder.md3agent.tools.ToolArgumentException
import dev.huecoder.md3agent.tools.ToolContext
import dev.huecoder.md3agent.tools.ToolOutcome
import dev.huecoder.md3agent.tools.objectSchema
import dev.huecoder.md3agent.tools.optionalArray
import dev.huecoder.md3agent.tools.optionalString
import dev.huecoder.md3agent.tools.requireString
import dev.huecoder.md3agent.tools.stringArrayProperty
import dev.huecoder.md3agent.tools.stringProperty
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class RunSwarmTool(private val toolNames: () -> List<String> = { emptyList() }) : ContextualTool {
    override val spec: ToolSpec get() = spec(ToolSettings())

    override fun spec(settings: ToolSettings) = ToolSpec(
        name = NAME,
        description = "Runs the same task over a list: one subagent per item, up to $MAX_ITEMS items, ${settings.subagents.atOnce} at a time, the rest wait in a queue. " +
            "It works in the background: the call returns at once, and all reports come together in one message when the last one is done. The user confirms the start. Call it only when the user asks for a swarm or for the same work over many things, and load the swarm skill first. " +
            "For a few different tasks make several ${RunSubagentTool.NAME} calls instead.\n" + RunSubagentTool.BRIEF_RULES,
        parameters = objectSchema(required = listOf("title", "task", "items")) {
            stringProperty("title", "What the swarm does in 2 to 5 words, in the user's language", maxLength = RunSubagentTool.MAX_TITLE_CHARS)
            stringProperty("task", "The brief every subagent gets, with $PLACEHOLDER where its item goes. End it with the exact form of the report, the same for all")
            stringArrayProperty("items", "The list, one short entry per subagent, from $MIN_ITEMS to $MAX_ITEMS, without repeats")
            stringProperty("agent", "Agent to use for every item: general, researcher, reviewer or one of the user's agents. Default researcher")
            stringProperty("model", "Only when the user asks for a certain model: its name or id")
            toolLimitProperties()
        },
    )

    override val runsAlongside = true

    override val defaultPermission = ToolPermission.ASK

    override val timeoutMs = SUBAGENT_TOOL_TIMEOUT_MS

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        val launcher = context.subagents ?: return ToolOutcome.error(RunSubagentTool.UNAVAILABLE)
        val task = arguments.requireString("task")
        val items = itemsOf(arguments)
        if (PLACEHOLDER !in task) throw ToolArgumentException("task must contain $PLACEHOLDER, it is replaced with each item")
        if (items.size !in MIN_ITEMS..MAX_ITEMS) {
            throw ToolArgumentException("items must hold $MIN_ITEMS to $MAX_ITEMS different entries, got ${items.size}. Split a longer list into several calls")
        }
        val agent = arguments.optionalString("agent") ?: DEFAULT_AGENT
        val model = arguments.optionalString("model")
        val limits = toolLimits(arguments, toolNames())
        val started = launcher.launch(items.map { SubagentRequest(title = it.take(RunSubagentTool.MAX_TITLE_CHARS), task = task.replace(PLACEHOLDER, it), agent = agent, model = model, limits = limits) })
        return ToolOutcome(
            "Swarm started, ${started.size} subagents:\n" + started.joinToString("\n") { "- ${it.id} \"${it.title}\"" } +
                "\nAll reports come to you in one message when the last one is done. Go on with other parts of the task, or tell the user in one line that it is running and end your reply.",
        )
    }

    companion object {
        const val NAME = "run_swarm"
        const val PLACEHOLDER = "{{item}}"
        const val MIN_ITEMS = 2
        const val MAX_ITEMS = 20
        private const val DEFAULT_AGENT = "researcher"

        fun itemsOf(arguments: JsonObject): List<String> =
            arguments.optionalArray("items").mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }.distinct()
    }
}

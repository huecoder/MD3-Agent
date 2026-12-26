package dev.huecoder.md3agent.tools.agents

import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.subagents.SubagentProgress
import dev.huecoder.md3agent.tools.ContextualTool
import dev.huecoder.md3agent.tools.ToolContext
import dev.huecoder.md3agent.tools.ToolOutcome
import dev.huecoder.md3agent.tools.integerProperty
import dev.huecoder.md3agent.tools.objectSchema
import dev.huecoder.md3agent.tools.optionalInt
import dev.huecoder.md3agent.tools.optionalString
import dev.huecoder.md3agent.tools.stringProperty
import kotlinx.serialization.json.JsonObject

class CheckSubagentsTool : ContextualTool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Shows how the subagents of this chat are doing: state, time, number of tool calls and what each does right now. " +
            "With id it opens the work of one: its task, its latest steps with results and its last words. " +
            "Use it when the user asks how it goes, or to decide whether to steer one with ${RunSubagentTool.NAME} and resume, or to stop it. " +
            "It is not for waiting: reports come to you by themselves. A second check in the same reply waits up to a minute for news.",
        parameters = objectSchema(required = emptyList()) {
            stringProperty("id", "Id of one subagent to look into, leave out for all")
            integerProperty("steps", "With id: how many of its latest steps to show, default ${SubagentProgress.DEFAULT_STEPS}", minimum = 1, maximum = SubagentProgress.MAX_STEPS)
        },
    )

    override val timeoutMs = TIMEOUT_MS

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        val launcher = context.subagents ?: return ToolOutcome.error(RunSubagentTool.UNAVAILABLE)
        val steps = (arguments.optionalInt("steps") ?: SubagentProgress.DEFAULT_STEPS).coerceIn(1, SubagentProgress.MAX_STEPS)
        val report = launcher.check(arguments.optionalString("id"), steps) ?: return ToolOutcome.error("No subagent with this id in this chat. Call $NAME without id to list them")
        return ToolOutcome(report)
    }

    companion object {
        const val NAME = "check_subagents"
        private const val TIMEOUT_MS = 90_000L
    }
}

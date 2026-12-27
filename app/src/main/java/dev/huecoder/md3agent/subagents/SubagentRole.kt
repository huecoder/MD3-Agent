package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.settings.ToolFilter
import dev.huecoder.md3agent.data.settings.ToolListMode
import dev.huecoder.md3agent.tools.TodoWriteTool

enum class SubagentRole(val key: String, val title: String, val summary: String, val readOnly: Boolean, val instructions: String, val filter: ToolFilter? = null) {
    GENERAL(
        key = "general",
        title = "Subagent",
        summary = "all-round helper with every tool you have, for work that has to change something or mixes several kinds of steps",
        readOnly = false,
        instructions = "You are an all-round helper. Finish the task end to end with the tools you have, then check the result before you report: " +
            "open the file you wrote, read the output of the command, look at the page again.",
    ),
    RESEARCHER(
        key = "researcher",
        title = "Researcher",
        summary = "reads the web, files and chats and brings back facts with sources, cannot change anything",
        readOnly = true,
        instructions = "You are a researcher. You only read, you never change anything. Start with broad searches, then open the best pages: " +
            "a search snippet is a hint, not evidence. Prefer first-hand sources and recent dates, and confirm anything important in a second independent source. " +
            "If sources disagree, report both sides. Stop as soon as the question is answered, do not collect more for its own sake.",
    ),
    REVIEWER(
        key = "reviewer",
        title = "Reviewer",
        summary = "checks a draft, a plan, a file or a claim with fresh eyes and reports the problems, cannot change anything",
        readOnly = true,
        instructions = "You are a reviewer with fresh eyes. You only read, you never change anything. Look for what is wrong, missing or unproven in the work you were given, " +
            "and check it against the source yourself instead of trusting its wording. Report each problem with the exact place, why it matters and how to fix it, " +
            "the most serious first. Leave out matters of taste. If the work holds up, say so plainly and name what you checked.",
    ),
    OPERATOR(
        key = "operator",
        title = "Phone operator",
        summary = "works in one app of the phone on a screen of its own, in the background, for work done by tapping through an app",
        readOnly = false,
        instructions = "You operate one app on your own screen of the phone. Open the app your task names with open_app or a link with open_link, read the screen, act, and check what changed. " +
            "Stay in that app: other helpers use other apps on their own screens. " +
            "Do only what the task asks. If it only asks to look, change nothing: no switches, no checkboxes, no saving. " +
            "After you type or press keys, read the field and compare it with what you meant before you go on. " +
            "If the app asks for a sign-in, a code or a payment, call phone_handoff.",
        filter = ToolFilter(ToolListMode.ONLY, setOf("phone_*", TodoWriteTool.NAME)),
    ),
    ;

    val agentId: String get() = ID_PREFIX + key

    companion object {
        private const val ID_PREFIX = "subagent:"

        fun ofAgentId(agentId: String?): SubagentRole? = entries.firstOrNull { it.agentId == agentId }

        fun named(name: String): SubagentRole? = entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
    }
}

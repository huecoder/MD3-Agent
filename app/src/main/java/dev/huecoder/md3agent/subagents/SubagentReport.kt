package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.attachments.Attachment

enum class SubagentStatus(val wire: String) {
    DONE("done"),
    PARTIAL("not finished"),
    STOPPED("stopped by the user"),
    FAILED("failed"),
    RUNNING("running"),
}

class SubagentRequest(
    val title: String,
    val task: String,
    val agent: String? = null,
    val model: String? = null,
    val resumeId: String? = null,
    val limits: ToolLimits = ToolLimits(),
)

class SubagentReport(
    val id: String,
    val title: String,
    val status: SubagentStatus,
    val text: String,
    val toolCalls: Int = 0,
    val seconds: Long = 0,
    val attachments: List<Attachment> = emptyList(),
) {
    fun render(): String = buildString {
        append(OPEN).append(" id=\"").append(id).append("\" title=\"").append(title.replace('"', '\'')).append("\" status=\"").append(status.wire)
            .append("\" tool_calls=\"").append(toolCalls).append("\" seconds=\"").append(seconds).append("\">\n")
        note()?.let { append(it).append('\n') }
        append(text.trim().ifEmpty { "It wrote no report. ${if (toolCalls > 0) "See its work with check_subagents and this id." else ""}".trim() })
        append('\n').append(CLOSE)
    }

    private fun note(): String? = when (status) {
        SubagentStatus.PARTIAL -> "It ran out of steps or time, so this is only what it had. Start it again with resume if the rest is needed."
        SubagentStatus.STOPPED -> "The user stopped it. Do not start it again unless they ask. What it had so far:"
        SubagentStatus.FAILED -> "It failed before finishing. What is known:"
        SubagentStatus.DONE, SubagentStatus.RUNNING -> null
    }

    companion object {
        const val OPEN = "<subagent"
        const val CLOSE = "</subagent>"
        private val TAG = Regex("""</?subagent[^>]*>\n?""")
        private val ID = Regex("""<subagent id="([^"]+)"""")

        fun readable(rendered: String): String = rendered.replace(TAG, "").trim()

        fun idsIn(note: String?): List<String> = if (note == null) emptyList() else ID.findAll(note).map { it.groupValues[1] }.distinct().toList()
    }
}

interface SubagentLauncher {
    suspend fun run(requests: List<SubagentRequest>): List<SubagentReport>

    suspend fun launch(requests: List<SubagentRequest>): List<SubagentReport>

    suspend fun check(id: String?, steps: Int): String?

    suspend fun picture(id: String): Attachment?

    fun stop(id: String): Boolean
}

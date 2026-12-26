package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.data.attachments.Attachment

class SubagentDelivery(val reports: List<SubagentReport>) {
    val title: String get() = reports.joinToString { it.title }
    val note: String get() = HEADER + "\n" + reports.joinToString("\n\n", transform = SubagentReport::render)
    val attachments: List<Attachment> get() = reports.flatMap { it.attachments }

    private companion object {
        const val HEADER = "Reports of the subagents you started, sent by the app and not by the user. Use them to go on with the task and answer the user."
    }
}

class SubagentInbox {
    private val held = HashMap<String, MutableList<SubagentReport>>()
    private val running = HashMap<String, Int>()

    @Synchronized
    fun started(chatId: String) {
        running[chatId] = (running[chatId] ?: 0) + 1
    }

    @Synchronized
    fun finished(chatId: String, reports: List<SubagentReport>, chatIsBusy: Boolean): SubagentDelivery? {
        if (reports.isNotEmpty()) held.getOrPut(chatId) { mutableListOf() } += reports
        val others = (running[chatId] ?: 0) - 1
        if (others > 0) running[chatId] = others else running.remove(chatId)
        val worthAnAnswer = held[chatId].orEmpty().any { it.status != SubagentStatus.STOPPED }
        return if (worthAnAnswer && (chatIsBusy || others <= 0)) take(chatId) else null
    }

    @Synchronized
    fun take(chatId: String): SubagentDelivery? = held.remove(chatId)?.takeIf { it.isNotEmpty() }?.let(::SubagentDelivery)
}

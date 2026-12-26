package dev.huecoder.md3agent.subagents

class PhoneTurn(private val isBusy: (String) -> Boolean, private val family: (String) -> Member?) {
    class Member(val parentId: String, val background: Boolean)

    private var holder: String? = null

    @Synchronized
    fun claim(chatId: String): Boolean {
        val current = holder
        val free = current == null || current == chatId || !isBusy(current) || rootOf(current) != rootOf(chatId) || isWaitingFor(current, chatId)
        if (free) holder = chatId
        return free
    }

    private fun rootOf(chatId: String): String = family(chatId)?.parentId ?: chatId

    private fun isWaitingFor(parentId: String, chatId: String): Boolean = family(chatId)?.let { it.parentId == parentId && !it.background } == true

    companion object {
        const val REFUSAL = "Another agent of this task is using the phone screen right now, and only one can at a time. " +
            "Go on with work that does not need the screen, or finish and say in your answer what is left to do on the phone."
    }
}

package dev.huecoder.md3agent.feature.chat

import dev.huecoder.md3agent.data.db.MessageEntity

class RoundCache {
    private class Entry(val row: MessageEntity, val answers: List<Pair<String, MessageEntity?>>, val round: ChatTimeline.Round)

    private var previous = emptyMap<String, Entry>()
    private var current = HashMap<String, Entry>()

    internal fun startPass() {
        previous = current
        current = HashMap()
    }

    internal fun of(row: MessageEntity, results: Map<String?, MessageEntity>, build: () -> ChatTimeline.Round): ChatTimeline.Round {
        val entry = previous[row.id]?.takeIf { known -> known.row == row && known.answers.all { (callId, answer) -> results[callId] == answer } }
            ?: build().let { round -> Entry(row, round.storedCalls.map { it.id to results[it.id] }, round) }
        current[row.id] = entry
        return entry.round
    }
}

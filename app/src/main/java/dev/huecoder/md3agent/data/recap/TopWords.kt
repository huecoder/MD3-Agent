package dev.huecoder.md3agent.data.recap

import java.text.BreakIterator
import java.util.Locale

class TopWords(private val stopWords: Set<String>) {
    fun of(texts: List<RecapText>, count: Int): List<String> {
        if (texts.isEmpty()) return emptyList()
        val messages = HashMap<String, Int>()
        val chats = HashMap<String, MutableSet<String>>()
        texts.forEach { text ->
            words(text.content).forEach { word ->
                messages.merge(word, 1, Int::plus)
                chats.getOrPut(word) { HashSet() }.add(text.chatId)
            }
        }
        val allChats = texts.mapTo(HashSet()) { it.chatId }.size
        val ranked = messages.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        val distinctive = ranked.filter { allChats < ENOUGH_CHATS || chats.getValue(it.key).size <= allChats * FILLER_SHARE }
        val picked = ArrayList<String>()
        for (entry in distinctive.filter { it.value > 1 } + distinctive.filter { it.value == 1 }) {
            if (picked.size == count) break
            if (picked.none { sameStem(it, entry.key) }) picked += entry.key
        }
        return picked
    }

    internal fun words(text: String): Set<String> {
        val prose = NOISE.replace(text, " ")
        val found = HashSet<String>()
        val breaks = BreakIterator.getWordInstance(Locale.ROOT)
        breaks.setText(prose)
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            val word = prose.substring(start, end).lowercase().trim('\'', '’', '-')
            if (word.length in shortest(word)..LONGEST && word.all(Char::isLetter) && word !in stopWords) found += word
            start = end
            end = breaks.next()
        }
        return found
    }

    private fun shortest(word: String): Int = if (word.any { it.code >= EAST_ASIAN }) SHORTEST_EAST_ASIAN else SHORTEST

    private fun sameStem(a: String, b: String): Boolean {
        val shared = a.commonPrefixWith(b).length
        return shared >= STEM && maxOf(a.length, b.length) - shared <= ENDING
    }

    private companion object {
        val NOISE = Regex("```[\\s\\S]*?(```|$)|`[^`]*`|https?://\\S+|\\S*[/\\\\_@#]\\S*|<[^>]{1,200}>")
        const val SHORTEST = 4
        const val SHORTEST_EAST_ASIAN = 2
        const val EAST_ASIAN = 0x2E80
        const val LONGEST = 18
        const val ENOUGH_CHATS = 12
        const val FILLER_SHARE = 0.4
        const val STEM = 4
        const val ENDING = 3
    }
}

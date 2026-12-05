package dev.huecoder.md3agent.assistant

import java.text.Normalizer

/** Pure matching for the "Jarvis" wake phrase, kept separate so it is easy to test. */
object WakePhrase {
    const val DEFAULT = "jarvis"

    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val marks = Regex("\\p{M}+")

    fun words(text: String): List<String> {
        val folded = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(marks, "")
        return folded.split(separators).filter { it.isNotEmpty() }
    }

    fun matches(text: String, phrase: String = DEFAULT): Boolean {
        val wanted = words(phrase).firstOrNull() ?: return false
        return words(text).contains(wanted)
    }

    /** Everything the user said after the wake phrase, or null when nothing follows it. */
    fun command(text: String, phrase: String = DEFAULT): String? {
        val tokens = text.split(separators).filter { it.isNotEmpty() }
        val wanted = words(phrase).firstOrNull() ?: return null
        val index = tokens.indexOfFirst { it.lowercase() == wanted }
        if (index < 0) return null
        return tokens.drop(index + 1).joinToString(" ").ifBlank { null }
    }
}

package dev.huecoder.md3agent.data.recap

import java.util.Locale
import kotlin.math.roundToLong

object RecapNumbers {
    private val UNITS = listOf(1e9 to "B", 1e6 to "M", 1e3 to "K")
    private const val PLAIN_LIMIT = 10_000L
    private const val ROUNDS_UP = 0.9995
    private const val ONE_DIGIT = 9.95

    fun short(value: Long): String {
        if (value < PLAIN_LIMIT) return value.toString()
        for ((size, letter) in UNITS) {
            val scaled = value / size
            if (scaled < ROUNDS_UP) continue
            return if (scaled < ONE_DIGIT) String.format(Locale.ROOT, "%.1f", scaled).removeSuffix(".0") + letter else "${scaled.roundToLong()}$letter"
        }
        return value.toString()
    }

    fun short(value: Int): String = short(value.toLong())
}

sealed interface RecapBook {
    data class WarAndPeace(val copies: Long) : RecapBook
    data class LittlePrince(val copies: Long) : RecapBook
    data object Page : RecapBook

    companion object {
        private const val WAR_AND_PEACE_TOKENS = 780_000.0
        private const val LITTLE_PRINCE_TOKENS = 22_000.0

        fun of(tokens: Long): RecapBook = when {
            tokens >= WAR_AND_PEACE_TOKENS -> WarAndPeace((tokens / WAR_AND_PEACE_TOKENS).roundToLong())
            tokens >= LITTLE_PRINCE_TOKENS -> LittlePrince((tokens / LITTLE_PRINCE_TOKENS).roundToLong())
            else -> Page
        }
    }
}

object RecapModelName {
    private val TAG = Regex(":.*$")
    private val VERSION_DATE = Regex("[-_@](20\\d{6}|20\\d{2}-\\d{2}-\\d{2}|2[4-9](0[1-9]|1[0-2])|preview|latest|instruct|exp)(?=$|[-_])", RegexOption.IGNORE_CASE)
    private val SPLITTED_VERSION = Regex("(?<=[-_\\s])(\\d{1,2})-(\\d{1,2})(?=$|[-_])")
    private val SEPARATORS = Regex("[-_\\s]+")
    private val CLAUDE_PREFIX = Regex("^claude[-_](?=\\D)", RegexOption.IGNORE_CASE)

    fun plain(id: String): String {
        val name = id.substringAfterLast('/').replace(TAG, "")
        return name.replace(VERSION_DATE, "").ifBlank { name }
    }

    fun words(id: String): List<String> =
        plain(id).replace(CLAUDE_PREFIX, "").replace(SPLITTED_VERSION, "$1.$2").split(SEPARATORS).filter(String::isNotBlank).map(String::uppercase)
}

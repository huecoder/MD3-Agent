package dev.huecoder.md3agent.skills

data class ParsedSkill(val name: String, val description: String, val body: String)

object SkillFrontmatter {
    const val MAX_NAME_CHARS = 64
    const val MAX_DESCRIPTION_CHARS = 1024
    private const val DELIMITER = "---"
    private const val BYTE_ORDER_MARK = "\uFEFF"
    private val NAME_PATTERN = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
    private val KEY_LINE = Regex("^([A-Za-z0-9_-]+):\\s*(.*)$")

    fun isValidName(name: String): Boolean = name.length <= MAX_NAME_CHARS && NAME_PATTERN.matches(name)

    fun parse(raw: String): ParsedSkill? {
        val lines = raw.removePrefix(BYTE_ORDER_MARK).replace("\r\n", "\n").lines()
        if (lines.firstOrNull()?.trim() != DELIMITER) return null
        val closing = lines.drop(1).indexOfFirst { it.trim() == DELIMITER }
        if (closing < 0) return null
        val fields = fieldsOf(lines.subList(1, closing + 1))
        val name = fields["name"].orEmpty()
        val description = fields["description"].orEmpty()
        if (!isValidName(name) || description.isEmpty()) return null
        val body = lines.drop(closing + 2).joinToString("\n").trim()
        return ParsedSkill(name, description.take(MAX_DESCRIPTION_CHARS), body)
    }

    private fun fieldsOf(lines: List<String>): Map<String, String> {
        val fields = mutableMapOf<String, String>()
        var index = 0
        while (index < lines.size) {
            val match = KEY_LINE.matchEntire(lines[index])
            index++
            if (match == null) continue
            val continuation = mutableListOf<String>()
            while (index < lines.size && (lines[index].isBlank() || lines[index].first().isWhitespace())) {
                continuation += lines[index]
                index++
            }
            fields[match.groupValues[1]] = scalar(match.groupValues[2].trim(), continuation.map(String::trim))
        }
        return fields
    }

    private fun scalar(inline: String, continuation: List<String>): String {
        val extra = continuation.filter(String::isNotEmpty)
        return when {
            inline.startsWith(">") || inline.isEmpty() -> extra.joinToString(" ")
            inline.startsWith("|") -> continuation.joinToString("\n").trim()
            else -> (listOf(unquoted(inline)) + extra).joinToString(" ")
        }
    }

    private fun unquoted(value: String): String {
        val quoted = value.length >= 2 && value.first() == value.last() && value.first() in QUOTES
        return if (quoted) value.substring(1, value.length - 1) else value
    }

    private val QUOTES = setOf('"', '\'')
}

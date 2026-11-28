package dev.huecoder.md3agent.ui.markdown

import java.net.URLDecoder

sealed interface Reference {
    data class Path(val path: String, val isFolder: Boolean) : Reference

    data class Chat(val chatId: String) : Reference
}

data class ReferenceLink(val destination: String, val label: String, val reference: Reference)

object ReferenceLinks {
    const val FILE_SCHEME = "file://"
    const val CHAT_SCHEME = "chat://"
    private const val PATH_SEPARATOR = '/'
    private val LINK = Regex("""(?<!!)\[([^\]\n]*)]\(\s*(<[^>\n]+>|[^)\s]+)\s*\)""")
    private val CHAT_ID = Regex("""[A-Za-z0-9_\-]+""")

    fun normalized(destination: String): String = destination.trim().removeSurrounding("<", ">").trim()

    fun parse(destination: String): Reference? {
        val raw = normalized(destination)
        return when {
            raw.startsWith(CHAT_SCHEME) -> raw.removePrefix(CHAT_SCHEME).trimEnd(PATH_SEPARATOR).takeIf(CHAT_ID::matches)?.let(Reference::Chat)
            raw.startsWith(FILE_SCHEME) -> pathOf(decoded(raw.removePrefix(FILE_SCHEME)))
            raw.startsWith(PATH_SEPARATOR) && !raw.startsWith("//") -> pathOf(decoded(raw))
            else -> null
        }
    }

    fun findAll(markdown: String): List<ReferenceLink> =
        LINK.findAll(markdown)
            .mapNotNull { match ->
                val destination = match.groupValues[2]
                parse(destination)?.let { ReferenceLink(normalized(destination), match.groupValues[1].trim(), it) }
            }
            .distinctBy { it.destination }
            .toList()

    fun displayName(reference: Reference.Path): String =
        reference.path.trimEnd(PATH_SEPARATOR).substringAfterLast(PATH_SEPARATOR).ifEmpty { reference.path }

    private fun pathOf(path: String): Reference.Path? {
        if (!path.startsWith(PATH_SEPARATOR)) return null
        val isFolder = path.length > 1 && path.endsWith(PATH_SEPARATOR)
        return Reference.Path(if (isFolder) path.trimEnd(PATH_SEPARATOR) else path, isFolder)
    }

    private fun decoded(text: String): String =
        runCatching { URLDecoder.decode(text.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(text)
}

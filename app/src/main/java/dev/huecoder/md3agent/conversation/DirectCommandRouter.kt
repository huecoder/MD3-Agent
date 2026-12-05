package dev.huecoder.md3agent.conversation

/**
 * Recognizes a plain "open X" request so it can run as a native intent without
 * asking the model. Anything that asks for more than opening a target is left
 * to the assistant, which can use the accessibility flow.
 */
object DirectCommandRouter {
    private val openVerb = Regex(
        "^(?:por\\s+favor[,\\s]+)?(?:abre|abrí|abrime|abreme|abrir|lanza|lanza me|inicia|open|launch|start)\\b[\\s,]*",
        RegexOption.IGNORE_CASE,
    )
    private val articles = Regex(
        "^(?:la\\s+app\\s+de|la\\s+aplicaci[oó]n\\s+de|el\\s+app\\s+de|the\\s+app\\s+|la\\s+|el\\s+|los\\s+|las\\s+|the\\s+|app\\s+|aplicaci[oó]n\\s+)",
        RegexOption.IGNORE_CASE,
    )
    private val trailing = Regex("[\\s.!?¡¿,]+$")
    private val trailingPolite = Regex("\\s+(por\\s+favor|please)$", RegexOption.IGNORE_CASE)
    private val moreWork = Regex(
        "\\b(y|e|luego|despues|después|then|and|busca|buscá|manda|mandá|envia|envía|envíe|reproduce|reproducí|pon|poné|haz|hacé|escribe|escribí|comparte|compartí)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** The app name or URL to open, or null when the message is not a plain open request. */
    fun target(text: String): String? {
        val cleaned = text.trim().replace(trailing, "")
        val verb = openVerb.find(cleaned) ?: return null
        val rest = cleaned.substring(verb.range.last + 1).trim().replace(trailingPolite, "").trim()
        if (rest.isEmpty() || moreWork.containsMatchIn(rest)) return null
        val withoutArticle = rest.replace(articles, "").trim().replace(trailing, "")
        if (withoutArticle.isEmpty()) return null
        return withoutArticle
    }
}

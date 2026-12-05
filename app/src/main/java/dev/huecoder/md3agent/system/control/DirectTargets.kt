package dev.huecoder.md3agent.system.control

/** Recognizes requests that can be launched with a plain Android intent. */
object DirectTargets {
    private val domain = Regex("^[\\w-]+(\\.[\\w-]+)+([/?#].*)?$")

    /** Returns a normalized URL for a web address, or null when the text names an app. */
    fun urlOf(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return null
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        return if (domain.matches(trimmed)) "https://$trimmed" else null
    }
}

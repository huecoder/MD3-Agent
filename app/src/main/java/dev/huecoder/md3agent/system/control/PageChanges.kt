package dev.huecoder.md3agent.system.control

object PageChanges {
    private const val MAX_CHARS = 60
    private const val WEB_CLASS = "WebView"
    private val ADDRESS_IDS = listOf("url", "location", "address")

    fun address(elements: List<ScreenElement>): String? =
        elements.firstOrNull { element -> element.editable && ADDRESS_IDS.any { element.viewId?.contains(it, ignoreCase = true) == true } }
            ?.label?.takeIf { it.isNotBlank() }

    fun title(elements: List<ScreenElement>): String? =
        elements.firstOrNull { it.className.endsWith(WEB_CLASS) }?.label?.takeIf { it.isNotBlank() }

    fun note(before: ScreenSnapshot?, after: ScreenSnapshot): String? {
        if (before == null) return null
        val parts = listOfNotNull(
            change("address bar", before.address, after.address),
            change("page title", before.pageTitle, after.pageTitle),
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString("; ", prefix = "The page changed: ", postfix = ".")
    }

    private fun change(what: String, old: String?, new: String?): String? =
        if (old != null && new != null && !same(old, new)) "$what \"${old.take(MAX_CHARS)}\" → \"${new.take(MAX_CHARS)}\"" else null

    private fun same(first: String, second: String): Boolean = first.trim().trimEnd('/').equals(second.trim().trimEnd('/'), ignoreCase = true)
}

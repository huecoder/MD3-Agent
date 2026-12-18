package dev.huecoder.md3agent.system.control

object ScreenText {
    fun describe(
        packageName: String?,
        screenWidth: Int,
        screenHeight: Int,
        cutouts: List<ScreenBox>,
        elements: List<ScreenElement>,
        hidden: Int,
        detailed: Boolean = false,
        find: ElementSelector? = null,
        appLabel: String? = null,
        keyboardTop: Int? = null,
    ): String = buildString {
        append("App: ${appName(packageName, appLabel)}, screen ${screenWidth}x$screenHeight")
        if (cutouts.isNotEmpty()) append(", cutouts ").append(cutouts.joinToString(" ") { "${it.left},${it.top}-${it.right},${it.bottom}" })
        appendLine()
        val shown = if (find == null || find.isBlank) elements else ElementPicker.filter(find, elements)
        if (find != null && !find.isBlank) {
            appendLine("Found ${shown.size} of ${elements.size + hidden} elements for ${find.describe()}:")
        }
        if (elements.isEmpty()) {
            append("No readable elements: the app hides its content from phone control, as games, canvases and some web pages do. Look with phone_screenshot and use tap_at, scroll or swipe, or read again in a moment if a page is still loading.")
            return@buildString
        }
        shown.forEach { appendLine(line(it, detailed || find != null, keyboardTop = keyboardTop)) }
        if (shown.isEmpty()) appendLine("Nothing matches, read the whole screen without find or scroll to look further.")
        if (hidden > 0 && (find == null || find.isBlank)) {
            appendLine("+$hidden more elements are not shown, scroll or use find to look for something specific.")
        }
    }.trimEnd()

    fun appName(packageName: String?, appLabel: String?): String = when {
        packageName == null -> "unknown"
        appLabel.isNullOrBlank() || appLabel == packageName -> packageName
        else -> "$appLabel ($packageName)"
    }

    fun line(element: ScreenElement, detailed: Boolean, numbered: Boolean = true, keyboardTop: Int? = null): String = buildString {
        if (numbered) append('[').append(element.number).append("] ")
        append(element.role)
        if (element.label.isNotEmpty()) append(" \"").append(element.label).append('"')
        val traits = listOfNotNull(
            "tap".takeIf { element.clickable },
            "input".takeIf { element.editable },
            "scroll ${element.scrollMoves}".trim().takeIf { element.scrollable },
            element.checked?.let { if (it) "checked" else "unchecked" },
            "focused".takeIf { element.focused },
            "partly visible".takeIf { element.partial },
            "behind the keyboard".takeIf { keyboardTop != null && element.bounds.centerY >= keyboardTop },
        )
        if (traits.isNotEmpty()) append(" (").append(traits.joinToString()).append(')')
        append(" @").append(element.bounds.centerX).append(',').append(element.bounds.centerY)
        if (!detailed && element.label.isEmpty()) element.viewId?.let { append(" id=").append(it) }
        if (detailed) {
            val bounds = element.bounds
            append(" bounds=[").append(bounds.left).append(',').append(bounds.top).append("][").append(bounds.right).append(',').append(bounds.bottom).append(']')
            append(" class=").append(element.className)
            element.viewId?.let { append(" id=").append(it) }
        }
    }
}

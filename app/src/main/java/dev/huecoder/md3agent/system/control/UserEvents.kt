package dev.huecoder.md3agent.system.control

import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

internal object UserEvents {
    private const val MAX_LABEL_CHARS = 40
    private const val ID_SEPARATOR = ":id/"

    fun describe(event: AccessibilityEvent): String? {
        val type = event.eventType
        if (type !in WATCHED) return null
        val source = event.source
        if (source?.window?.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return null
        if (type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && source?.isEditable != true) return null
        return when (type) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> "tapped ${subject(event)}"
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> "long-pressed ${subject(event)}"
            else -> if (event.isPassword || source?.isPassword == true) "typed in a password field" else "typed in ${field(event)}"
        }
    }

    private val WATCHED = setOf(
        AccessibilityEvent.TYPE_VIEW_CLICKED,
        AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
    )

    private fun subject(event: AccessibilityEvent): String {
        val text = event.text.joinToString(" ") { it.toString().trim() }.trim()
        val label = text.ifEmpty { event.contentDescription?.toString()?.trim().orEmpty() }
            .ifEmpty { event.source?.let { it.text?.toString() ?: it.contentDescription?.toString() }?.trim().orEmpty() }
        return if (label.isEmpty()) "an element" else "\"${label.take(MAX_LABEL_CHARS)}\""
    }

    private fun field(event: AccessibilityEvent): String {
        val source = event.source ?: return "a text field"
        val name = source.hintText?.toString() ?: source.contentDescription?.toString() ?: source.viewIdResourceName?.substringAfter(ID_SEPARATOR)
        return if (name.isNullOrBlank()) "a text field" else "the field \"${name.trim().take(MAX_LABEL_CHARS)}\""
    }
}

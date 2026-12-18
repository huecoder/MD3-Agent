package dev.huecoder.md3agent.system.control

sealed interface LinkTarget {
    data class Address(val uri: String, val mode: Mode) : LinkTarget
    data class SettingsPage(val name: String, val action: String) : LinkTarget
    data class AppInfo(val app: String) : LinkTarget

    enum class Mode { VIEW, DIAL, SEND }
}

object LinkTargets {
    val SETTINGS_PAGES: Map<String, String> = linkedMapOf(
        "main" to "android.settings.SETTINGS",
        "wifi" to "android.settings.WIFI_SETTINGS",
        "bluetooth" to "android.settings.BLUETOOTH_SETTINGS",
        "network" to "android.settings.WIRELESS_SETTINGS",
        "airplane" to "android.settings.AIRPLANE_MODE_SETTINGS",
        "nfc" to "android.settings.NFC_SETTINGS",
        "display" to "android.settings.DISPLAY_SETTINGS",
        "sound" to "android.settings.SOUND_SETTINGS",
        "battery" to "android.intent.action.POWER_USAGE_SUMMARY",
        "storage" to "android.settings.INTERNAL_STORAGE_SETTINGS",
        "location" to "android.settings.LOCATION_SOURCE_SETTINGS",
        "apps" to "android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS",
        "accessibility" to "android.settings.ACCESSIBILITY_SETTINGS",
        "language" to "android.settings.LOCALE_SETTINGS",
        "keyboard" to "android.settings.INPUT_METHOD_SETTINGS",
        "date" to "android.settings.DATE_SETTINGS",
        "security" to "android.settings.SECURITY_SETTINGS",
        "privacy" to "android.settings.PRIVACY_SETTINGS",
        "about" to "android.settings.DEVICE_INFO_SETTINGS",
    )

    val HELP: String = "open_link takes a web address, a link such as tel:+123, mailto:a@b.c, geo:0,0?q=cafe or an app deep link, " +
        "or $SETTINGS_PREFIX<page> with a page from ${SETTINGS_PAGES.keys.joinToString()}, or ${SETTINGS_PREFIX}app:<app name> for an app's info page"

    private const val SETTINGS_PREFIX = "settings:"
    private const val APP_PREFIX = "app:"
    private val SCHEME = Regex("""^([a-zA-Z][a-zA-Z0-9+.\-]*):""")
    private val HOST = Regex("""^(?=[^/?#]*[.:])[\p{L}\p{N}.\-]+(:\d+)?([/?#]\S*)?$""")
    private val KNOWN_SCHEMES = setOf("tel", "sms", "smsto", "mms", "mmsto", "mailto", "geo", "market", "google.navigation")
    private val BLOCKED_SCHEMES = setOf("file", "content", "intent", "javascript", "data", "about", "blob")
    private val SEND_SCHEMES = setOf("sms", "smsto", "mms", "mmsto", "mailto")

    fun parse(raw: String): LinkTarget? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.startsWith(SETTINGS_PREFIX, ignoreCase = true)) return settings(text.substring(SETTINGS_PREFIX.length).trim())
        val scheme = SCHEME.find(text)?.groupValues?.get(1)?.lowercase()
        val explicit = scheme != null && (text.contains("://") || scheme in KNOWN_SCHEMES)
        if (!explicit && HOST.matches(text)) return LinkTarget.Address("https://$text", LinkTarget.Mode.VIEW)
        if (scheme == null || scheme in BLOCKED_SCHEMES) return null
        val mode = when (scheme) {
            "tel" -> LinkTarget.Mode.DIAL
            in SEND_SCHEMES -> LinkTarget.Mode.SEND
            else -> LinkTarget.Mode.VIEW
        }
        return LinkTarget.Address(text, mode)
    }

    private fun settings(rest: String): LinkTarget? {
        if (rest.startsWith(APP_PREFIX, ignoreCase = true)) {
            return rest.substring(APP_PREFIX.length).trim().takeIf { it.isNotEmpty() }?.let(LinkTarget::AppInfo)
        }
        val key = rest.lowercase().ifEmpty { "main" }
        return SETTINGS_PAGES[key]?.let { LinkTarget.SettingsPage(key, it) }
    }
}

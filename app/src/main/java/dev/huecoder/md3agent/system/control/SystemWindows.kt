package dev.huecoder.md3agent.system.control

fun interface ActionGuard {
    suspend fun refusal(packageName: String, step: String): String?
}

object SystemWindows {
    private val CONSENT = setOf(
        "android",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.samsung.android.lool",
        "com.samsung.android.sm",
        "com.samsung.android.sm_cn",
        "com.samsung.android.forest",
    )
    private val SYSTEM = CONSENT + setOf("com.android.settings", "com.samsung.android.app.telephonyui", "com.android.systemui")

    fun needsConsent(packageName: String): Boolean = packageName in CONSENT

    fun isClosedToSubagents(packageName: String): Boolean = packageName in SYSTEM

    val forSubagents = ActionGuard { packageName, _ -> SUBAGENT_REFUSAL.takeIf { isClosedToSubagents(packageName) } }

    private const val SUBAGENT_REFUSAL = "Not done: a system window is in front (permission, power saving, settings or an install), and subagents may only read those. " +
        "Press back to leave it, or stop here and say in your report what it asks for."
}

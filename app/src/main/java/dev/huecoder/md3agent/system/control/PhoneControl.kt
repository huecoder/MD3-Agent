package dev.huecoder.md3agent.system.control

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.assistant.AssistantPresence
import dev.huecoder.md3agent.system.shell.Shell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FrontScreen(val packageName: String?, val text: String)

class PhoneControl(private val context: Context, private val assistant: AssistantPresence, shell: suspend () -> Shell?) : ScriptPhone {
    private val service = MutableStateFlow<AccessibilityService?>(null)
    private val screenshots = PhoneScreenshots()
    private val reader = ScreenReader(context, assistant)
    val session = PhoneUseSession()
    private val executor = PhoneExecutor(context, session, assistant, reader, PhoneGestures(), InputInjector(shell))

    val connected: StateFlow<AccessibilityService?> = service.asStateFlow()

    fun attach(connected: AccessibilityService) {
        service.value = connected
    }

    fun detach(disconnected: AccessibilityService) {
        service.compareAndSet(disconnected, null)
    }

    fun isEnabledInSettings(): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val component = ComponentName(context, PhoneControlService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == component }
    }

    fun isReady(): Boolean = service.value != null

    fun describeFrontScreen(maxChars: Int): FrontScreen? {
        val active = service.value ?: return null
        val snapshot = reader.snapshot(active)
        if (snapshot.packageName == context.packageName) return null
        return FrontScreen(snapshot.packageName, snapshot.describe().linesWithin(maxChars))
    }

    fun isLocked(): Boolean = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    suspend fun awaitCondition(condition: WaitCondition, timeoutMs: Long): WaitOutcome? {
        val active = service.value ?: return null
        return executor.awaitCondition(active, condition, timeoutMs)
    }

    override fun begin(chatId: String) = session.begin(chatId)

    override fun say(caption: String) = session.say(caption)

    override suspend fun read(say: String?, detailed: Boolean, find: ElementSelector?): ScreenReading? {
        val active = service.value ?: return null
        session.say(say ?: context.getString(R.string.phone_use_looking))
        return executor.read(active, detailed, find)
    }

    suspend fun screenshot(region: ScreenRegion, marks: Boolean, say: String? = null): ScreenshotResult {
        val active = service.value ?: return ScreenshotResult.Failed(NOT_CONNECTED)
        session.say(say ?: context.getString(R.string.phone_use_screenshot))
        val numbered = if (marks) reader.snapshot(active).elements else emptyList()
        val area = when (region) {
            ScreenRegion.Full -> null
            is ScreenRegion.Area -> Rect(region.x, region.y, region.x + region.width, region.y + region.height)
            is ScreenRegion.Element -> {
                val element = reader.last?.elements?.getOrNull(region.number - 1)
                    ?: return ScreenshotResult.Failed("No element [${region.number}] on the last screen, read it again with phone_screen")
                element.bounds.toRect().apply { inset(-ELEMENT_CROP_PADDING_PX, -ELEMENT_CROP_PADDING_PX) }
            }
        }
        return session.withOverlayHidden { screenshots.capture(active, area, numbered) }
    }

    override suspend fun run(request: PhoneRequest): PhoneReport? {
        val active = service.value ?: return null
        return executor.run(active, request)
    }

    /** Launches an app or a web page with a plain Android intent, without needing the accessibility service. */
    fun openAppDirect(name: String): PhoneReport? {
        val url = DirectTargets.urlOf(name)
        val app = if (url == null) InstalledApps.find(context.packageManager, name) else null
        if (url == null && app == null) return null
        val intent = if (url != null) {
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
        } else {
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(app!!.component)
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val label = url?.toString() ?: app!!.label
        val result = runCatching { context.startActivity(intent) }.fold(
            onSuccess = { ActionResult.Done("Opened $label") },
            onFailure = { ActionResult.Failed("Could not open $label: ${it.message}") },
        )
        val step = PhoneStep(PhoneAction.OpenApp(name))
        return PhoneReport(
            steps = listOf(StepReport(step.action.title(), result)),
            screenChanged = null,
            observed = null,
            hint = null,
            observe = Observe.NONE,
        )
    }

    companion object {
        private const val ELEMENT_CROP_PADDING_PX = 16
        const val NOT_CONNECTED = "Phone control is off. Ask the user to enable MD3 Agent in Settings > Accessibility."
    }
}

private fun String.linesWithin(limit: Int): String {
    var used = 0
    return lineSequence().takeWhile { line ->
        used += line.length + 1
        used <= limit
    }.joinToString("\n")
}

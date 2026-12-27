package dev.huecoder.md3agent.system.control

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import dev.huecoder.md3agent.assistant.AssistantPresence
import dev.huecoder.md3agent.system.server.PhoneServerLink
import dev.huecoder.md3agent.system.shell.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class FrontScreen(val packageName: String?, val text: String)

class PhoneControl(
    private val context: Context,
    private val assistant: AssistantPresence,
    private val link: PhoneServerLink,
    scope: CoroutineScope,
    shell: suspend () -> Shell?,
) {
    private val service = MutableStateFlow<AccessibilityService?>(null)
    private val fallback = FallbackInput(link, shell)
    private val desks = ConcurrentHashMap<OwnScreen, PhoneDesk>()
    private val sentToBackground = ConcurrentHashMap.newKeySet<String>()
    val session = PhoneUseSession()
    val screens = OwnScreens(context, link, scope)
    val main = PhoneDesk(context, session, assistant, ::mainHost)
    private val reader = main.reader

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

    fun hasOverlay(): Boolean = service.value != null

    fun isReady(): Boolean = hasOverlay() || link.isOn

    suspend fun ownDesk(chatId: String): PhoneDesk {
        val screen = screens.screen(chatId)
        desks.keys.removeAll { it !in screens.open.value.values }
        return desks.getOrPut(screen) { PhoneDesk(context, screen.session, assistant) { ServerHost(context, screen.connection, screen) } }
    }

    fun scripted(chatId: String, ownScreen: Boolean, isSubagent: Boolean): ScriptPhone =
        if (ownScreen || isSentToBackground(chatId)) OwnScreenScript(chatId, SystemWindows.forSubagents.takeIf { isSubagent }) else main

    fun isSentToBackground(chatId: String): Boolean = chatId in sentToBackground

    fun forgetSentToBackground(keep: Set<String>) = sentToBackground.retainAll(keep)

    suspend fun sendToBackground(chatId: String) {
        val screen = screens.screen(chatId)
        val moved = withContext(Dispatchers.IO) { screen.takeFromUser(context.packageName) }
        sentToBackground += chatId
        screen.session.noteUser("sent your work to the background screen${moved?.let { " together with $it" }.orEmpty()}, pass screen=background from now on")
        session.openChatWhenDone(false)
        session.end()
    }

    suspend fun showUser(chatId: String) {
        val screen = screens.open.value[chatId] ?: return
        if (withContext(Dispatchers.IO) { screen.giveToUser() }) screen.session.noteUser("moved your app from the background screen to their own screen")
    }

    private suspend fun mainHost(): PhoneHost? {
        service.value?.let { return ServiceHost(it, fallback) }
        return if (link.isOn) ServerHost(context, link.connect()) else null
    }

    private inner class OwnScreenScript(private val chatId: String, private val guard: ActionGuard?) : ScriptPhone {
        private var caption: String? = null

        override fun begin(chatId: String) = Unit

        override fun say(caption: String) {
            val session = screens.open.value[chatId]?.session
            if (session != null) session.say(caption) else this.caption = caption
        }

        override suspend fun run(request: PhoneRequest): PhoneReport? = desk().run(request, guard)

        override suspend fun read(say: String?, detailed: Boolean, find: ElementSelector?): ScreenReading? = desk().read(say, detailed, find)

        private suspend fun desk(): PhoneDesk = ownDesk(chatId).also { desk ->
            caption?.let(desk::say)
            caption = null
        }
    }

    fun describeFrontScreen(maxChars: Int): FrontScreen? {
        val active = service.value?.let { ServiceHost(it, fallback) } ?: return null
        val snapshot = reader.snapshot(active)
        if (snapshot.packageName == context.packageName) return null
        reader.markShown(snapshot, null)
        return FrontScreen(snapshot.packageName, snapshot.describe().linesWithin(maxChars))
    }

    fun noteTouch(x: Float, y: Float) {
        val column = x.roundToInt()
        val row = y.roundToInt()
        val near = reader.shown?.elements?.let { ElementPicker.at(column, row, it) }?.let { " near ${label(it)}" }.orEmpty()
        session.noteUser("touched the screen$near at $column,$row (the touch guard blocked it)")
    }

    fun onUserEvent(event: AccessibilityEvent) {
        if (session.isAgentBusy || session.chatId.value == null || event.packageName?.toString() == context.packageName) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && event.displayId != Display.DEFAULT_DISPLAY) return
        UserEvents.describe(event)?.let(session::noteUser)
    }

    private fun label(element: ScreenElement): String = element.label.ifEmpty { element.role }.take(NOTE_LABEL_CHARS).let { "\"$it\"" }

    fun isLocked(): Boolean = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    companion object {
        private const val NOTE_LABEL_CHARS = 40
        const val NOT_CONNECTED = "Phone control is off. Ask the user to enable MD3 Agent in Settings > Accessibility, or to turn on Shizuku or root in the app settings, Phone use."
    }
}

private fun String.linesWithin(limit: Int): String {
    var used = 0
    return lineSequence().takeWhile { line ->
        used += line.length + 1
        used <= limit
    }.joinToString("\n")
}

package dev.huecoder.md3agent.system.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.feature.phoneuse.ApprovalOverlay
import dev.huecoder.md3agent.feature.phoneuse.PhoneUseOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PhoneControlService : AccessibilityService() {
    private val container get() = (application as App).container
    private val control: PhoneControl get() = container.phoneControl
    private var overlay: PhoneUseOverlay? = null
    private var approvals: ApprovalOverlay? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var eventWatch: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        control.attach(this)
        overlay = PhoneUseOverlay(this, container).also { it.start() }
        approvals = ApprovalOverlay(this, container).also { it.start() }
        eventWatch?.cancel()
        eventWatch = scope.launch { control.session.chatId.map { it != null }.distinctUntilChanged().collect(::listenWhileWorking) }
    }

    private fun listenWhileWorking(working: Boolean) {
        val info = serviceInfo ?: return
        info.eventTypes = if (working) WORKING_EVENTS else IDLE_EVENTS
        serviceInfo = info
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onDisplayChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let(control::onUserEvent)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        releaseOverlay()
        control.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        releaseOverlay()
        control.detach(this)
        scope.cancel()
        super.onDestroy()
    }

    private fun releaseOverlay() {
        eventWatch?.cancel()
        eventWatch = null
        overlay?.stop()
        overlay = null
        approvals?.stop()
        approvals = null
    }

    private companion object {
        const val IDLE_EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        const val WORKING_EVENTS = IDLE_EVENTS or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_CLICKED or
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_VIEW_FOCUSED
    }
}

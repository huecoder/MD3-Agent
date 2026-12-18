package dev.huecoder.md3agent.system.control

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import dev.huecoder.md3agent.assistant.AssistantPresence
import java.util.concurrent.ConcurrentHashMap

internal class ScreenReader(private val context: Context, private val assistant: AssistantPresence) {
    @Volatile
    var shown: ScreenSnapshot? = null
        private set

    private val labels = ConcurrentHashMap<String, String>()

    private companion object {
        const val LOCKED_NOTE = "the phone is locked."
        const val KEYBOARD_NOTE = "the keyboard is open and covers the bottom of the screen."
    }

    fun screenSize(service: AccessibilityService): Point = service.getSystemService(WindowManager::class.java).realDisplaySize()

    fun frontRoot(service: AccessibilityService): AccessibilityNodeInfo? {
        val covered = assistant.isShowing.value
        val focused = service.rootInActiveWindow
        if (!covered && focused?.window?.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return focused
        return appBelowOverlays(service, skipOwnOverlay = covered)
    }

    private fun appBelowOverlays(service: AccessibilityService, skipOwnOverlay: Boolean): AccessibilityNodeInfo? {
        var ownOverlayPending = skipOwnOverlay
        var fallback: AccessibilityNodeInfo? = null
        for (window in service.windows) {
            if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY || window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            val root = window.root ?: continue
            if (ownOverlayPending && root.packageName == context.packageName) {
                ownOverlayPending = false
                continue
            }
            if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION) return root
            if (fallback == null) fallback = root
        }
        return fallback
    }

    fun state(service: AccessibilityService): String? {
        val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val keyboardTop = keyboardTop(service)
        val keyboard = service.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val keyboardNote = if (keyboardTop != null) "the keyboard is open and covers the screen below y=$keyboardTop." else KEYBOARD_NOTE
        val notes = listOfNotNull(LOCKED_NOTE.takeIf { locked }, keyboardNote.takeIf { keyboard })
        return notes.takeIf { it.isNotEmpty() }?.joinToString(" ", prefix = "State: ")
    }

    fun isOwnAppInFront(service: AccessibilityService): Boolean = frontRoot(service)?.packageName == context.packageName

    @Volatile
    var shownChat: String? = null
        private set

    fun snapshotFresh(service: AccessibilityService): ScreenSnapshot {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) service.clearCache() else frontRoot(service)?.refresh()
        return snapshot(service)
    }

    fun windowsSummary(service: AccessibilityService): String = service.windows.joinToString("; ") { window ->
        val root = window.root
        val kind = when (window.type) {
            AccessibilityWindowInfo.TYPE_APPLICATION -> "app"
            AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "keyboard"
            AccessibilityWindowInfo.TYPE_SYSTEM -> "system"
            AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> "overlay"
            else -> "other"
        }
        "${root?.packageName ?: "no root"} ($kind${if (window.isActive) ", active" else ""}, ${root?.childCount ?: 0} children)"
    }.ifEmpty { "none" }

    fun keyboardTop(service: AccessibilityService): Int? {
        val keyboard = service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return null
        val bounds = Rect().also(keyboard::getBoundsInScreen)
        return bounds.top.takeIf { it > 0 }
    }

    fun ownInputFocused(service: AccessibilityService): Boolean =
        service.windows.any { it.isFocused && it.root?.packageName == context.packageName }

    fun markShown(snapshot: ScreenSnapshot, chat: String?) {
        shown = snapshot
        shownChat = chat
    }

    fun frontPackage(service: AccessibilityService): String? = frontRoot(service)?.packageName?.toString()

    fun snapshot(service: AccessibilityService): ScreenSnapshot {
        val size = screenSize(service)
        val root = frontRoot(service)
        return ScreenTree.capture(root, size.x, size.y, cutouts(service), appLabel(root?.packageName?.toString()), keyboardTop(service))
    }

    private fun appLabel(packageName: String?): String? {
        if (packageName == null) return null
        labels[packageName]?.let { return it.ifEmpty { null } }
        val label = runCatching {
            val packages = context.packageManager
            packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault("")
        labels[packageName] = label
        return label.ifEmpty { null }
    }

    fun probe(service: AccessibilityService): ScreenProbe {
        val size = screenSize(service)
        return ScreenTree.probe(frontRoot(service), size.x, size.y)
    }

    private fun cutouts(service: AccessibilityService): List<ScreenBox> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val cutout = service.getSystemService(WindowManager::class.java).maximumWindowMetrics.windowInsets.displayCutout
        return cutout?.boundingRects.orEmpty().map(ScreenBox::of)
    }
}

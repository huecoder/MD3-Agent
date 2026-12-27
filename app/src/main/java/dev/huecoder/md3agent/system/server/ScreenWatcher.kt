package dev.huecoder.md3agent.system.server

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.HandlerThread
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo

@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
internal class ScreenWatcher {
    private var automation: UiAutomation? = null
    private val known = LinkedHashMap<Int, AccessibilityNodeInfo>()
    private val batches = ArrayDeque<List<Int>>()
    private var lastId = 0

    fun read(displayId: Int, everything: Boolean): ByteArray = try {
        readNow(displayId, everything)
    } catch (e: IllegalStateException) {
        close()
        readNow(displayId, everything)
    }

    private fun readNow(displayId: Int, everything: Boolean): ByteArray {
        val active = connect()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) active.clearCache()
        val ids = mutableListOf<Int>()
        val windows = windowsOn(active, displayId).map { describe(it, everything, ids) }
        synchronized(known) {
            batches.addLast(ids)
            while (batches.size > KEPT_READS) batches.removeFirst().forEach(known::remove)
        }
        return WireScreen.encode(windows)
    }

    fun displaysShowing(packageName: String): IntArray {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return IntArray(0)
        val displays = connect().windowsOnAllDisplays
        return (0 until displays.size()).filter { index -> displays.valueAt(index).any { it.root?.packageName == packageName } }.map(displays::keyAt).toIntArray()
    }

    fun refresh(id: Int): ByteArray? {
        val node = remembered(id) ?: return null
        return if (node.refresh()) WireScreen.encodeNode(record(node, id, WireNode.NONE)) else null
    }

    fun act(id: Int, action: Int, text: String?): Boolean {
        val node = remembered(id) ?: return false
        val arguments = text?.let { Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, it) } }
        return node.performAction(action, arguments)
    }

    fun global(action: Int): Boolean = connect().performGlobalAction(action)

    fun screenshot(): Bitmap? = connect().takeScreenshot()

    fun close() = synchronized(this) {
        automation?.let { runCatching { UiAutomation::class.java.getMethod("disconnect").invoke(it) } }
        automation = null
    }

    private fun connect(): UiAutomation = synchronized(this) {
        automation?.let { return it }
        val thread = HandlerThread("screen-watcher").apply { start() }
        val connectionClass = Class.forName("android.app.UiAutomationConnection")
        val connection = connectionClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val created = UiAutomation::class.java
            .getDeclaredConstructor(Looper::class.java, Class.forName("android.app.IUiAutomationConnection"))
            .apply { isAccessible = true }
            .newInstance(thread.looper, connection)
        UiAutomation::class.java.getMethod("connect", Int::class.javaPrimitiveType).invoke(created, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        created.serviceInfo = created.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
        automation = created
        created
    }

    private fun windowsOn(active: UiAutomation, displayId: Int): List<AccessibilityWindowInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) active.windowsOnAllDisplays[displayId].orEmpty()
        else active.windows.takeIf { displayId == Display.DEFAULT_DISPLAY }.orEmpty()

    private fun describe(window: AccessibilityWindowInfo, everything: Boolean, ids: MutableList<Int>): WireWindow {
        val bounds = Rect().also(window::getBoundsInScreen)
        val nodes = mutableListOf<WireNode>()
        val whole = window.isActive || window.isFocused || window.type == AccessibilityWindowInfo.TYPE_APPLICATION
        fun visit(node: AccessibilityNodeInfo, parent: Int, depth: Int) {
            if (nodes.size >= MAX_NODES || depth > MAX_DEPTH) return
            val id = remember(node).also(ids::add)
            nodes += record(node, id, parent)
            if (!whole || (!everything && !node.isVisibleToUser)) return
            for (index in 0 until node.childCount) node.getChild(index)?.let { visit(it, id, depth + 1) }
        }
        window.root?.let { visit(it, WireNode.NONE, 0) }
        return WireWindow(window.type, window.isActive, window.isFocused, bounds.left, bounds.top, bounds.right, bounds.bottom, nodes)
    }

    private fun remember(node: AccessibilityNodeInfo): Int = synchronized(known) {
        lastId++
        known[lastId] = node
        lastId
    }

    private fun remembered(id: Int): AccessibilityNodeInfo? = synchronized(known) { known[id] }

    private fun record(node: AccessibilityNodeInfo, id: Int, parent: Int): WireNode {
        val bounds = Rect().also(node::getBoundsInScreen)
        val grid = node.collectionInfo
        val cell = node.collectionItemInfo
        return WireNode(
            id, parent, flagsOf(node), bounds.left, bounds.top, bounds.right, bounds.bottom, NodeActions.pack(node.actionList.map { it.id }),
            grid?.rowCount ?: WireNode.NONE, grid?.columnCount ?: WireNode.NONE, cell?.rowIndex ?: WireNode.NONE, cell?.columnIndex ?: WireNode.NONE,
            node.className?.toString(), node.packageName?.toString(), node.text?.toString()?.take(MAX_TEXT),
            node.contentDescription?.toString()?.take(MAX_TEXT), node.hintText?.toString()?.take(MAX_TEXT), node.viewIdResourceName,
        )
    }

    @Suppress("DEPRECATION")
    private fun flagsOf(node: AccessibilityNodeInfo): Int = listOf(
        WireNode.VISIBLE to node.isVisibleToUser,
        WireNode.CLICKABLE to node.isClickable,
        WireNode.LONG_CLICKABLE to node.isLongClickable,
        WireNode.EDITABLE to node.isEditable,
        WireNode.SCROLLABLE to node.isScrollable,
        WireNode.CHECKABLE to node.isCheckable,
        WireNode.CHECKED to node.isChecked,
        WireNode.FOCUSED to node.isFocused,
        WireNode.SELECTED to node.isSelected,
        WireNode.ENABLED to node.isEnabled,
        WireNode.PASSWORD to node.isPassword,
    ).fold(0) { flags, (flag, on) -> if (on) flags or flag else flags }

    private companion object {
        const val KEPT_READS = 12
        const val MAX_NODES = 6_000
        const val MAX_DEPTH = 120
        const val MAX_TEXT = 4_000
    }
}

object NodeActions {
    private val PACKED = listOf(
        AccessibilityAction.ACTION_SCROLL_UP.id,
        AccessibilityAction.ACTION_SCROLL_DOWN.id,
        AccessibilityAction.ACTION_SCROLL_LEFT.id,
        AccessibilityAction.ACTION_SCROLL_RIGHT.id,
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
    )

    fun pack(ids: List<Int>): Int = PACKED.foldIndexed(0) { index, packed, id -> if (id in ids) packed or (1 shl index) else packed }

    fun unpack(packed: Int): Set<Int> = PACKED.filterIndexed { index, _ -> packed and (1 shl index) != 0 }.toSet()
}

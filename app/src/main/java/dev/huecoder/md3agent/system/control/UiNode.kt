package dev.huecoder.md3agent.system.control

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import dev.huecoder.md3agent.system.server.NodeActions
import dev.huecoder.md3agent.system.server.WireNode

data class GridSize(val rows: Int, val columns: Int)

data class GridCell(val row: Int, val column: Int)

internal interface UiNode {
    val packageName: String?
    val className: String
    val text: String?
    val contentDescription: String?
    val hintText: String?
    val viewId: String?
    val isVisible: Boolean
    val isClickable: Boolean
    val isLongClickable: Boolean
    val isEditable: Boolean
    val isScrollable: Boolean
    val isCheckable: Boolean
    val isChecked: Boolean
    val isFocused: Boolean
    val isSelected: Boolean
    val isEnabled: Boolean
    val isPassword: Boolean
    val bounds: Rect
    val actions: Set<Int>
    val grid: GridSize?
    val cell: GridCell?
    val childCount: Int
    val children: List<UiNode>
    val parent: UiNode?

    fun refresh(): Boolean

    fun perform(action: Int, text: String? = null): Boolean

    fun inputFocus(): UiNode?

    fun findText(text: String): List<UiNode>
}

internal class ServiceNode(private val info: AccessibilityNodeInfo) : UiNode {
    override val packageName: String? get() = info.packageName?.toString()
    override val className: String get() = info.className?.toString().orEmpty()
    override val text: String? get() = info.text?.toString()
    override val contentDescription: String? get() = info.contentDescription?.toString()
    override val hintText: String? get() = info.hintText?.toString()
    override val viewId: String? get() = info.viewIdResourceName
    override val isVisible: Boolean get() = info.isVisibleToUser
    override val isClickable: Boolean get() = info.isClickable
    override val isLongClickable: Boolean get() = info.isLongClickable
    override val isEditable: Boolean get() = info.isEditable
    override val isScrollable: Boolean get() = info.isScrollable
    override val isCheckable: Boolean get() = info.isCheckable

    @Suppress("DEPRECATION")
    override val isChecked: Boolean get() = info.isChecked
    override val isFocused: Boolean get() = info.isFocused
    override val isSelected: Boolean get() = info.isSelected
    override val isEnabled: Boolean get() = info.isEnabled
    override val isPassword: Boolean get() = info.isPassword
    override val bounds: Rect get() = Rect().also(info::getBoundsInScreen)
    override val actions: Set<Int> get() = info.actionList.mapTo(mutableSetOf()) { it.id }
    override val grid: GridSize? get() = info.collectionInfo?.let { GridSize(it.rowCount, it.columnCount) }
    override val cell: GridCell? get() = info.collectionItemInfo?.let { GridCell(it.rowIndex, it.columnIndex) }
    override val childCount: Int get() = info.childCount
    override val children: List<UiNode> get() = (0 until info.childCount).mapNotNull { index -> info.getChild(index)?.let(::ServiceNode) }
    override val parent: UiNode? get() = info.parent?.let(::ServiceNode)

    override fun refresh(): Boolean = info.refresh()

    override fun perform(action: Int, text: String?): Boolean =
        info.performAction(action, text?.let { Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, it) } })

    override fun inputFocus(): UiNode? = info.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let(::ServiceNode)

    override fun findText(text: String): List<UiNode> = info.findAccessibilityNodeInfosByText(text).orEmpty().map(::ServiceNode)

    override fun equals(other: Any?): Boolean = other is ServiceNode && other.info == info

    override fun hashCode(): Int = info.hashCode()
}

internal class ServerNode(
    private var wire: WireNode,
    override val parent: ServerNode?,
    private val reload: (Int) -> WireNode?,
    private val act: (Int, Int, String?) -> Boolean,
) : UiNode {
    override val children = mutableListOf<ServerNode>()
    override val packageName: String? get() = wire.packageName
    override val className: String get() = wire.className.orEmpty()
    override val text: String? get() = wire.text
    override val contentDescription: String? get() = wire.description
    override val hintText: String? get() = wire.hint
    override val viewId: String? get() = wire.viewId
    override val isVisible: Boolean get() = wire.has(WireNode.VISIBLE)
    override val isClickable: Boolean get() = wire.has(WireNode.CLICKABLE)
    override val isLongClickable: Boolean get() = wire.has(WireNode.LONG_CLICKABLE)
    override val isEditable: Boolean get() = wire.has(WireNode.EDITABLE)
    override val isScrollable: Boolean get() = wire.has(WireNode.SCROLLABLE)
    override val isCheckable: Boolean get() = wire.has(WireNode.CHECKABLE)
    override val isChecked: Boolean get() = wire.has(WireNode.CHECKED)
    override val isFocused: Boolean get() = wire.has(WireNode.FOCUSED)
    override val isSelected: Boolean get() = wire.has(WireNode.SELECTED)
    override val isEnabled: Boolean get() = wire.has(WireNode.ENABLED)
    override val isPassword: Boolean get() = wire.has(WireNode.PASSWORD)
    override val bounds: Rect get() = Rect(wire.left, wire.top, wire.right, wire.bottom)
    override val actions: Set<Int> get() = NodeActions.unpack(wire.actions)
    override val grid: GridSize? get() = if (wire.rows < 0) null else GridSize(wire.rows, wire.columns)
    override val cell: GridCell? get() = if (wire.row < 0) null else GridCell(wire.row, wire.column)
    override val childCount: Int get() = children.size

    override fun refresh(): Boolean {
        wire = reload(wire.id) ?: return false
        return true
    }

    override fun perform(action: Int, text: String?): Boolean = act(wire.id, action, text)

    override fun inputFocus(): UiNode? = subtree().filter { it.isFocused }.lastOrNull()

    override fun findText(text: String): List<UiNode> = subtree().filter { node ->
        node.text?.contains(text, ignoreCase = true) == true || node.contentDescription?.contains(text, ignoreCase = true) == true
    }.toList()

    private fun subtree(): Sequence<ServerNode> = sequence {
        yield(this@ServerNode)
        children.forEach { yieldAll(it.subtree()) }
    }

    companion object {
        fun tree(nodes: List<WireNode>, reload: (Int) -> WireNode?, act: (Int, Int, String?) -> Boolean): ServerNode? {
            val built = HashMap<Int, ServerNode>(nodes.size)
            var root: ServerNode? = null
            nodes.forEach { wire ->
                val parent = built[wire.parent]
                val node = ServerNode(wire, parent, reload, act)
                built[wire.id] = node
                if (parent != null) parent.children += node else if (root == null) root = node
            }
            return root
        }
    }
}

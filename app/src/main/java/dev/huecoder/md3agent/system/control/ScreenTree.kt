package dev.huecoder.md3agent.system.control

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction

class ScreenSnapshot internal constructor(
    val packageName: String?,
    val elements: List<ScreenElement>,
    val hidden: Int,
    val screenWidth: Int,
    val screenHeight: Int,
    val cutouts: List<ScreenBox>,
    val probe: ScreenProbe,
    internal val nodes: Map<Int, UiNode>,
    val appLabel: String? = null,
    val webEmpty: Boolean = false,
    val keyboardTop: Int? = null,
) {
    val address: String? by lazy(LazyThreadSafetyMode.NONE) { PageChanges.address(elements) }

    val pageTitle: String? by lazy(LazyThreadSafetyMode.NONE) { PageChanges.title(elements) }

    val isSparse: Boolean get() = elements.size < SPARSE_ELEMENTS

    val needsRetry: Boolean get() = isSparse || webEmpty

    val appName: String get() = ScreenText.appName(packageName, appLabel)

    fun describe(detailed: Boolean = false, find: ElementSelector? = null): String =
        ScreenText.describe(packageName, screenWidth, screenHeight, cutouts, elements, hidden, detailed, find, appLabel, keyboardTop)
}

private const val SPARSE_ELEMENTS = 3

object ScreenTree {
    private const val MAX_ELEMENTS = 160
    private const val MAX_LABEL_CHARS = 120
    private const val MAX_PAGE_DEPTH = 80
    private const val MAX_WEB_SEARCH = 400
    private const val MOVES_SEPARATOR = "/"
    private const val PROGRESS_CLASS = "ProgressBar"
    private const val WEB_CLASS = "WebView"
    private const val GECKO_CLASS = "GeckoView"
    private const val FINGERPRINT_SEED = 1125899906842597L
    private const val FINGERPRINT_PRIME = 31L
    private val WHITESPACE = Regex("""\s+""")

    internal fun capture(root: UiNode?, screenWidth: Int, screenHeight: Int, cutouts: List<ScreenBox> = emptyList(), appLabel: String? = null, keyboardTop: Int? = null): ScreenSnapshot {
        val elements = mutableListOf<ScreenElement>()
        val nodes = mutableMapOf<Int, UiNode>()
        val labels = mutableListOf<String>()
        var hidden = 0
        var loading = false
        var webEmpty = false
        var fingerprint = FINGERPRINT_SEED
        walk(root, Rect(0, 0, screenWidth, screenHeight)) { node, full, clipped ->
            if (isProgress(node)) loading = true
            if (isWebHost(node) && node.childCount == 0) webEmpty = true
            val label = labelOf(node)
            if (label.isNotEmpty()) labels += label
            fingerprint = mix(fingerprint, label.hashCode(), clipped.left, clipped.top, clipped.right, clipped.bottom, flagsOf(node))
            val interactive = node.isClickable || node.isLongClickable || node.isEditable || node.isScrollable || node.isCheckable
            if (label.isEmpty() && !interactive) return@walk
            if (elements.size >= MAX_ELEMENTS) {
                hidden++
                return@walk
            }
            val number = elements.size + 1
            elements += ScreenElement(
                number = number,
                role = roleOf(node),
                label = label,
                bounds = ScreenBox.of(clipped),
                clickable = node.isClickable || node.isLongClickable,
                editable = node.isEditable,
                scrollable = node.isScrollable,
                checked = if (node.isCheckable) node.isChecked else null,
                focused = node.isFocused,
                viewId = node.viewId?.substringAfter(":id/"),
                className = node.className,
                partial = clipped != full,
                scrollMoves = if (node.isScrollable) scrollMovesOf(node) else "",
            )
            nodes[number] = node
        }
        val packageName = root?.packageName
        return ScreenSnapshot(packageName, elements, hidden, screenWidth, screenHeight, cutouts, ScreenProbe(packageName, fingerprint, labels, loading), nodes, appLabel, webEmpty, keyboardTop)
    }

    internal fun probe(root: UiNode?, screenWidth: Int, screenHeight: Int): ScreenProbe {
        val labels = mutableListOf<String>()
        var loading = false
        var fingerprint = FINGERPRINT_SEED
        walk(root, Rect(0, 0, screenWidth, screenHeight)) { node, _, clipped ->
            if (isProgress(node)) loading = true
            val label = labelOf(node)
            if (label.isNotEmpty()) labels += label
            fingerprint = mix(fingerprint, label.hashCode(), clipped.left, clipped.top, clipped.right, clipped.bottom, flagsOf(node))
        }
        return ScreenProbe(root?.packageName, fingerprint, labels, loading)
    }

    internal fun insideWeb(node: UiNode): Boolean {
        var current: UiNode? = node
        var depth = 0
        while (current != null && depth < MAX_PAGE_DEPTH) {
            if (isWebHost(current)) return true
            current = current.parent
            depth++
        }
        return false
    }

    internal fun pageText(root: UiNode?): String {
        val page = root?.let(::webHostIn) ?: root ?: return ""
        val lines = mutableListOf<StringBuilder>()
        var lastTop = Int.MIN_VALUE
        var lastBottom = Int.MIN_VALUE
        var lastPiece = ""
        fun add(node: UiNode) {
            val text = labelOf(node, Int.MAX_VALUE)
            if (text.isEmpty() || text == lastPiece) return
            val bounds = node.bounds
            val sameRow = lines.isNotEmpty() && bounds.top < lastBottom && bounds.bottom > lastTop
            if (sameRow) lines.last().append(' ').append(text) else lines += StringBuilder(text)
            lastTop = bounds.top
            lastBottom = bounds.bottom
            lastPiece = text
        }
        fun go(node: UiNode, depth: Int) {
            if (depth > MAX_PAGE_DEPTH) return
            tableRows(node)?.let { rows ->
                rows.forEach { lines += StringBuilder(it) }
                lastTop = Int.MIN_VALUE
                lastBottom = Int.MIN_VALUE
                lastPiece = ""
                return
            }
            val children = node.children
            if (children.isEmpty()) add(node) else children.forEach { go(it, depth + 1) }
        }
        go(page, 0)
        return lines.joinToString("\n")
    }

    private fun tableRows(table: UiNode): List<String>? {
        val info = table.grid ?: return null
        if (info.rows < 2 || info.columns < 2) return null
        val cells = sortedMapOf<Int, MutableMap<Int, String>>()
        fun visit(node: UiNode, depth: Int) {
            if (depth > MAX_PAGE_DEPTH) return
            val item = node.cell
            if (item != null && depth > 0) {
                val text = leafText(node, depth)
                if (text.isNotEmpty()) cells.getOrPut(item.row) { mutableMapOf() }.merge(item.column, text) { old, new -> "$old $new" }
                return
            }
            node.children.forEach { visit(it, depth + 1) }
        }
        visit(table, 0)
        if (cells.isEmpty()) return null
        val columns = maxOf(info.columns, cells.values.maxOf { row -> row.keys.max() + 1 })
        return cells.values.map { row -> (0 until columns).joinToString(" | ") { row[it].orEmpty() }.trimEnd(' ', '|') }
    }

    private fun leafText(node: UiNode, depth: Int): String {
        val pieces = mutableListOf<String>()
        fun go(current: UiNode, level: Int) {
            if (level > MAX_PAGE_DEPTH) return
            if (current.childCount == 0) {
                labelOf(current, Int.MAX_VALUE).takeIf { it.isNotEmpty() && it != pieces.lastOrNull() }?.let(pieces::add)
                return
            }
            current.children.forEach { go(it, level + 1) }
        }
        go(node, depth)
        return pieces.joinToString(" ")
    }

    private fun webHostIn(root: UiNode): UiNode? {
        val queue = ArrayDeque(listOf(root))
        var seen = 0
        while (queue.isNotEmpty() && seen < MAX_WEB_SEARCH) {
            val node = queue.removeFirst()
            seen++
            if (isWebHost(node) && node.childCount > 0) return node
            queue.addAll(node.children)
        }
        return null
    }

    internal fun findAnywhere(root: UiNode?, text: String): List<UiNode> =
        root?.findText(text).orEmpty()

    private fun walk(root: UiNode?, screen: Rect, visit: (UiNode, Rect, Rect) -> Unit) {
        fun go(node: UiNode) {
            if (!node.isVisible) return
            val full = node.bounds
            val clipped = Rect(full)
            if (!clipped.intersect(screen) || clipped.isEmpty) return
            visit(node, full, clipped)
            node.children.forEach(::go)
        }
        root?.let(::go)
    }

    private fun isProgress(node: UiNode): Boolean = node.className.endsWith(PROGRESS_CLASS)

    private fun isWebHost(node: UiNode): Boolean {
        val name = node.className
        return name.endsWith(WEB_CLASS) || name.endsWith(GECKO_CLASS)
    }

    private fun mix(seed: Long, vararg parts: Int): Long = parts.fold(seed) { acc, part -> acc * FINGERPRINT_PRIME + part }

    private fun flagsOf(node: UiNode): Int =
        (if (node.isChecked) 1 else 0) or (if (node.isFocused) 2 else 0) or (if (node.isSelected) 4 else 0) or (if (node.isEnabled) 8 else 0)

    private fun scrollMovesOf(node: UiNode): String {
        val ids = node.actions
        val moves = listOfNotNull(
            "down".takeIf { AccessibilityAction.ACTION_SCROLL_DOWN.id in ids },
            "up".takeIf { AccessibilityAction.ACTION_SCROLL_UP.id in ids },
            "right".takeIf { AccessibilityAction.ACTION_SCROLL_RIGHT.id in ids },
            "left".takeIf { AccessibilityAction.ACTION_SCROLL_LEFT.id in ids },
        )
        if (moves.isNotEmpty()) return moves.joinToString(MOVES_SEPARATOR)
        return listOfNotNull(
            "down".takeIf { AccessibilityNodeInfo.ACTION_SCROLL_FORWARD in ids },
            "up".takeIf { AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD in ids },
        ).joinToString(MOVES_SEPARATOR)
    }

    internal fun labelOf(node: UiNode, limit: Int = MAX_LABEL_CHARS): String {
        val parts = listOfNotNull(node.text, node.contentDescription, node.hintText.takeIf { node.text.isNullOrEmpty() })
            .map(String::trim)
            .filter { it.isNotEmpty() }
            .distinct()
        return parts.joinToString(ScreenElement.LABEL_SEPARATOR).replace(WHITESPACE, " ").take(limit)
    }

    private fun roleOf(node: UiNode): String {
        val className = node.className.substringAfterLast('.')
        return when {
            node.isEditable -> "Input"
            node.isCheckable && className.contains("Switch", ignoreCase = true) -> "Switch"
            node.isCheckable -> "Checkbox"
            className.contains("Button", ignoreCase = true) -> "Button"
            className.contains("Image", ignoreCase = true) -> "Image"
            node.isScrollable -> "List"
            className.isEmpty() || className == "View" || className == "ViewGroup" -> if (node.isClickable) "Item" else "Text"
            className == "TextView" -> if (node.isClickable) "Item" else "Text"
            else -> className
        }
    }
}

package dev.huecoder.md3agent.system.server

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

data class WireNode(
    val id: Int,
    val parent: Int,
    val flags: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val actions: Int,
    val rows: Int,
    val columns: Int,
    val row: Int,
    val column: Int,
    val className: String?,
    val packageName: String?,
    val text: String?,
    val description: String?,
    val hint: String?,
    val viewId: String?,
) {
    fun has(flag: Int): Boolean = flags and flag != 0

    companion object {
        const val NONE = -1
        const val VISIBLE = 1
        const val CLICKABLE = 1 shl 1
        const val LONG_CLICKABLE = 1 shl 2
        const val EDITABLE = 1 shl 3
        const val SCROLLABLE = 1 shl 4
        const val CHECKABLE = 1 shl 5
        const val CHECKED = 1 shl 6
        const val FOCUSED = 1 shl 7
        const val SELECTED = 1 shl 8
        const val ENABLED = 1 shl 9
        const val PASSWORD = 1 shl 10
    }
}

data class WireWindow(
    val type: Int,
    val active: Boolean,
    val focused: Boolean,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val nodes: List<WireNode>,
)

object WireScreen {
    fun encode(windows: List<WireWindow>): ByteArray = packed { out ->
        out.writeInt(windows.size)
        windows.forEach { window ->
            out.writeInt(window.type)
            out.writeBoolean(window.active)
            out.writeBoolean(window.focused)
            out.writeInt(window.left)
            out.writeInt(window.top)
            out.writeInt(window.right)
            out.writeInt(window.bottom)
            out.writeInt(window.nodes.size)
            window.nodes.forEach { write(out, it) }
        }
    }

    fun decode(bytes: ByteArray): List<WireWindow> = unpacked(bytes) { input ->
        List(input.readInt()) {
            WireWindow(
                input.readInt(), input.readBoolean(), input.readBoolean(),
                input.readInt(), input.readInt(), input.readInt(), input.readInt(),
                List(input.readInt()) { read(input) },
            )
        }
    }

    fun encodeNode(node: WireNode): ByteArray = packed { write(it, node) }

    fun decodeNode(bytes: ByteArray): WireNode = unpacked(bytes, ::read)

    private fun write(out: DataOutputStream, node: WireNode) {
        intArrayOf(
            node.id, node.parent, node.flags, node.left, node.top, node.right, node.bottom,
            node.actions, node.rows, node.columns, node.row, node.column,
        ).forEach(out::writeInt)
        listOf(node.className, node.packageName, node.text, node.description, node.hint, node.viewId).forEach { writeText(out, it) }
    }

    private fun read(input: DataInputStream): WireNode = WireNode(
        input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readInt(),
        input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readInt(),
        readText(input), readText(input), readText(input), readText(input), readText(input), readText(input),
    )

    private fun writeText(out: DataOutputStream, text: String?) {
        if (text == null) return out.writeInt(WireNode.NONE)
        val bytes = text.toByteArray()
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readText(input: DataInputStream): String? {
        val size = input.readInt()
        if (size < 0) return null
        return ByteArray(size).also(input::readFully).decodeToString()
    }

    private fun packed(write: (DataOutputStream) -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.BEST_SPEED)
        DataOutputStream(DeflaterOutputStream(bytes, deflater).buffered()).use(write)
        deflater.end()
        return bytes.toByteArray()
    }

    private fun <T> unpacked(bytes: ByteArray, read: (DataInputStream) -> T): T =
        DataInputStream(InflaterInputStream(ByteArrayInputStream(bytes)).buffered()).use(read)
}

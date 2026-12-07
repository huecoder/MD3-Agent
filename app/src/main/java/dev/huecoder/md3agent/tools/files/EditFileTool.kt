package dev.huecoder.md3agent.tools.files

import dev.huecoder.md3agent.data.changes.ChangeSource
import dev.huecoder.md3agent.data.changes.FileHistory
import dev.huecoder.md3agent.data.settings.ToolPermission
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.system.files.DeviceFiles
import dev.huecoder.md3agent.tools.Tool
import dev.huecoder.md3agent.tools.ToolArgumentException
import dev.huecoder.md3agent.tools.ToolContext
import dev.huecoder.md3agent.tools.ToolOutcome
import dev.huecoder.md3agent.tools.booleanProperty
import dev.huecoder.md3agent.tools.objectSchema
import dev.huecoder.md3agent.tools.optionalBoolean
import dev.huecoder.md3agent.tools.requireString
import dev.huecoder.md3agent.tools.stringProperty
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class EditFileTool(private val files: DeviceFiles, private val history: FileHistory? = null) : Tool {
    override val defaultPermission = ToolPermission.ASK

    override val spec = ToolSpec(
        name = NAME,
        description = "Replaces a piece of text inside an existing text file, so you do not have to rewrite the whole file. " +
            "old_text must match the file exactly once; include a few surrounding lines when it could appear more than once, " +
            "or set replace_all to change every occurrence. Read the file first so old_text is copied from its current content.",
        parameters = objectSchema(required = listOf("path", "old_text", "new_text")) {
            stringProperty("path", "File path")
            stringProperty("old_text", "Exact text to replace, copied from the file")
            stringProperty("new_text", "Text to put in its place, empty to delete it")
            booleanProperty("replace_all", "Replace every occurrence instead of exactly one")
        },
    )

    override fun promptNote(settings: ToolSettings) = fileScopeNote(files, settings)

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings): ToolOutcome = edit(arguments, settings, null)

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome =
        edit(arguments, settings, changeSource(context))

    private suspend fun edit(arguments: JsonObject, settings: ToolSettings, source: ChangeSource?): ToolOutcome {
        val file = files.resolve(arguments.requireString("path"))
        val oldText = rawString(arguments, "old_text").ifEmpty { throw ToolArgumentException("old_text must not be empty") }
        val newText = rawString(arguments, "new_text")
        val replaceAll = arguments.optionalBoolean("replace_all") ?: false
        val original = files.withLocalCopy(file, settings.access.files, MAX_TEXT_BYTES) { it.readText() }
        val edit = TextEdits.replace(original, oldText, newText, replaceAll)
        history.record(source, file, settings.access.files) { files.write(file, settings.access.files, edit.text.encodeToByteArray(), append = false) }
        val how = if (edit.loose) " (matched ignoring indentation)" else ""
        return ToolOutcome("Replaced ${edit.count} occurrence${if (edit.count == 1) "" else "s"} in ${file.path}$how")
    }

    private fun rawString(arguments: JsonObject, name: String): String =
        (arguments[name] as? JsonPrimitive)?.contentOrNull ?: throw ToolArgumentException("A string parameter '$name' is required")

    companion object {
        const val NAME = "edit_file"
        private const val MAX_TEXT_BYTES = 4L * 1024 * 1024
    }
}

data class TextEdit(val text: String, val count: Int, val loose: Boolean)

object TextEdits {
    fun replace(original: String, oldText: String, newText: String, replaceAll: Boolean): TextEdit {
        val exact = original.occurrencesOf(oldText)
        if (exact.isNotEmpty()) {
            requireSingle(exact.size, replaceAll)
            return if (replaceAll) TextEdit(original.replace(oldText, newText), exact.size, loose = false)
            else TextEdit(original.replaceRange(exact.first(), exact.first() + oldText.length, newText), 1, loose = false)
        }
        val spans = trimmedLineSpans(original, oldText)
        if (spans.isEmpty()) throw ToolArgumentException("old_text was not found in the file. Read the file again and copy the text exactly")
        requireSingle(spans.size, replaceAll)
        val chosen = if (replaceAll) spans else spans.take(1)
        val text = chosen.asReversed().fold(original) { text, span -> text.replaceRange(span, newText) }
        return TextEdit(text, chosen.size, loose = true)
    }

    private fun requireSingle(count: Int, replaceAll: Boolean) {
        if (count > 1 && !replaceAll) {
            throw ToolArgumentException("old_text appears $count times. Add surrounding lines to make it unique, or set replace_all")
        }
    }

    private fun String.occurrencesOf(needle: String): List<Int> =
        generateSequence(indexOf(needle).takeIf { it >= 0 }) { previous -> indexOf(needle, previous + needle.length).takeIf { it >= 0 } }.toList()

    private fun trimmedLineSpans(original: String, oldText: String): List<IntRange> {
        val wanted = oldText.trim('\n').lines().map { it.trim() }
        if (wanted.isEmpty() || wanted.all { it.isEmpty() }) return emptyList()
        val lines = original.lines()
        val starts = lines.runningFold(0) { offset, line -> offset + line.length + 1 }
        return (0..lines.size - wanted.size).filter { first ->
            wanted.indices.all { lines[first + it].trim() == wanted[it] }
        }.fold(mutableListOf<IntRange>()) { spans, first ->
            val range = starts[first] until starts[first] + lines.subList(first, first + wanted.size).joinToString("\n").length
            if (spans.none { it.last >= range.first }) spans += range
            spans
        }
    }
}

package dev.huecoder.md3agent.tools

import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class TodoWriteTool : Tool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Keeps your working plan as a checklist the user can see. Use it when a task has three or more distinct steps " +
            "or the user gives several tasks at once; skip it for a single simple request or plain conversation. " +
            "Send the whole list on every call, it replaces the previous one. Mark an item in_progress when you start it and " +
            "completed as soon as it is really done. Call it only when the list changes.",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("todos") {
                    put("type", "array")
                    put("description", "The full checklist in order")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            stringProperty("content", "What the step is, in a few words")
                            putJsonObject("status") {
                                put("type", "string")
                                putJsonArray("enum") { TodoStatus.entries.forEach { add(it.wire) } }
                            }
                        }
                        putJsonArray("required") { add("content"); add("status") }
                    }
                }
            }
            putJsonArray("required") { add("todos") }
        },
    )

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings): ToolOutcome {
        val items = arguments.optionalArray("todos").mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val content = (item["content"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            content to TodoStatus.fromWire((item["status"] as? JsonPrimitive)?.contentOrNull)
        }
        if (items.isEmpty()) throw ToolArgumentException("todos must hold at least one item with content and status")
        val done = items.count { it.second == TodoStatus.COMPLETED }
        val lines = items.map { (content, status) -> "${status.mark} $content" }
        return ToolOutcome((listOf("Plan, $done of ${items.size} done:") + lines).joinToString("\n"))
    }

    companion object {
        const val NAME = "todo_write"
    }
}

enum class TodoStatus(val wire: String, val mark: String) {
    PENDING("pending", "[ ]"),
    IN_PROGRESS("in_progress", "[~]"),
    COMPLETED("completed", "[x]"),
    ;

    companion object {
        fun fromWire(value: String?): TodoStatus = entries.firstOrNull { it.wire == value } ?: PENDING
    }
}

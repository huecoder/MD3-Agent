package dev.huecoder.md3agent.tools.phone

import dev.huecoder.md3agent.llm.ToolCall
import dev.huecoder.md3agent.tools.system.RunPythonTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private val PHONE_TOOLS = setOf(PhoneScreenTool.NAME, PhoneScreenshotTool.NAME, PhoneActionTool.NAME, PhoneHandoffTool.NAME)

fun ToolCall.drivesPhone(): Boolean =
    name in PHONE_TOOLS || (name == RunPythonTool.NAME && runCatching { RunPythonTool.usesPhone(Json.parseToJsonElement(arguments).jsonObject) }.getOrDefault(false))

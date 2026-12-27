package dev.huecoder.md3agent.tools.phone

import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.llm.ToolCall
import dev.huecoder.md3agent.tools.ToolArgumentException
import dev.huecoder.md3agent.tools.optionalString
import dev.huecoder.md3agent.tools.system.RunPythonTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal const val SCREEN = "screen"
internal const val USER_SCREEN = "phone"
internal const val OWN_SCREEN = "background"

private val PHONE_TOOLS = setOf(PhoneScreenTool.NAME, PhoneScreenshotTool.NAME, PhoneActionTool.NAME, PhoneHandoffTool.NAME)

internal const val SCREEN_CHOICE = "Where to work. $OWN_SCREEN: your own hidden screen, the user goes on using the phone. $USER_SCREEN: the screen the user is looking at. " +
    "$USER_SCREEN when they say open, show, turn on, do it here or in front of me, or mean what is on the screen now. " +
    "$OWN_SCREEN when they want something checked, collected, compared or a routine of many steps done, or are busy. Their own words decide first, and when unclear choose $OWN_SCREEN"

internal fun PhoneUseSettings.picksOwnScreen(arguments: JsonObject): Boolean {
    val wanted = arguments.optionalString(SCREEN)
    if (wanted != null && wanted != OWN_SCREEN && wanted != USER_SCREEN) throw ToolArgumentException("screen must be $OWN_SCREEN or $USER_SCREEN, not \"$wanted\"")
    return when {
        backgroundOnly && wanted == USER_SCREEN -> throw ToolArgumentException("The user's screen is not for subagents. Leave screen out and work on your own, or say in your report what has to be done on the user's screen")
        backgroundOnly -> true
        !hasBackground && wanted == OWN_SCREEN -> throw ToolArgumentException("There is no background screen on this phone now, pass screen=$USER_SCREEN")
        !hasBackground -> false
        wanted == null -> throw ToolArgumentException("Pass screen: $OWN_SCREEN or $USER_SCREEN. $SCREEN_CHOICE")
        else -> wanted == OWN_SCREEN
    }
}

fun ToolCall.drivesPhone(settings: PhoneUseSettings): Boolean {
    val parsed = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull() ?: return name in PHONE_TOOLS
    val usesPhone = name in PHONE_TOOLS || (name == RunPythonTool.NAME && RunPythonTool.usesPhone(parsed))
    return usesPhone && runCatching { !settings.picksOwnScreen(parsed) }.getOrDefault(false)
}

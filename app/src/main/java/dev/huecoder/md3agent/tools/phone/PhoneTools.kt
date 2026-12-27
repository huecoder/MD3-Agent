package dev.huecoder.md3agent.tools.phone

import android.content.Context
import android.os.RemoteException
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.conversation.PromptAnswer
import dev.huecoder.md3agent.conversation.QuestionOption
import dev.huecoder.md3agent.conversation.UserPrompts
import dev.huecoder.md3agent.conversation.UserQuestion
import dev.huecoder.md3agent.data.attachments.AttachmentStore
import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.data.settings.ToolPermission
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.system.control.ActionGuard
import dev.huecoder.md3agent.system.control.Observe
import dev.huecoder.md3agent.system.control.PhoneControl
import dev.huecoder.md3agent.system.control.PhoneDesk
import dev.huecoder.md3agent.system.control.PhoneSay
import dev.huecoder.md3agent.system.control.ScreenRegion
import dev.huecoder.md3agent.system.control.ScreenshotResult
import dev.huecoder.md3agent.system.control.SystemWindows
import dev.huecoder.md3agent.tools.ContextualTool
import dev.huecoder.md3agent.tools.ToolContext
import dev.huecoder.md3agent.tools.ToolArgumentException
import dev.huecoder.md3agent.tools.ToolOutcome
import dev.huecoder.md3agent.tools.booleanProperty
import dev.huecoder.md3agent.tools.integerProperty
import dev.huecoder.md3agent.tools.objectSchema
import dev.huecoder.md3agent.tools.optionalBoolean
import dev.huecoder.md3agent.tools.optionalInt
import dev.huecoder.md3agent.tools.optionalString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

abstract class PhoneTool(protected val control: PhoneControl) : ContextualTool {
    override fun spec(settings: ToolSettings): ToolSpec = spec.withScreenChoice(settings.phoneUse)

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome = try {
        execute(desk(arguments, settings, context), arguments, settings, context)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalStateException) {
        ToolOutcome.error("Phone control failed: ${e.message}")
    } catch (e: RemoteException) {
        ToolOutcome.error("The phone control service stopped, try once more")
    }

    protected abstract suspend fun execute(desk: PhoneDesk, arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome

    private suspend fun desk(arguments: JsonObject, settings: ToolSettings, context: ToolContext): PhoneDesk {
        val ownScreen = settings.phoneUse.picksOwnScreen(arguments)
        if (ownScreen || control.isSentToBackground(context.chatId)) return control.ownDesk(context.chatId)
        control.session.begin(context.chatId)
        arguments.optionalBoolean(RETURN_TO_CHAT)?.let(control.session::openChatWhenDone)
        return control.main
    }
}

internal fun ToolSpec.withScreenChoice(phoneUse: PhoneUseSettings, isRequired: Boolean = true): ToolSpec {
    if (!phoneUse.hasBackground || phoneUse.backgroundOnly) return this
    val choice = buildJsonObject {
        put("type", "string")
        put("description", SCREEN_CHOICE)
        putJsonArray("enum") {
            add(OWN_SCREEN)
            add(USER_SCREEN)
        }
    }
    val properties = JsonObject(parameters["properties"]?.jsonObject.orEmpty() + (SCREEN to choice))
    val required = JsonArray(parameters["required"]?.jsonArray.orEmpty() + listOfNotNull(JsonPrimitive(SCREEN).takeIf { isRequired }))
    return copy(parameters = JsonObject(parameters + mapOf("properties" to properties, "required" to required)))
}

class PhoneScreenTool(control: PhoneControl, private val attachments: AttachmentStore) : PhoneTool(control) {
    override val spec = ToolSpec(
        name = NAME,
        description = "Reads what is on the phone screen right now as a numbered list of elements with their role, text, state and center coordinates, " +
            "and marks each list with the directions it can still scroll, like 'scroll down/up'; pass such a word as the direction of a scroll. Pass find to list only the elements that match, with their ids and bounds. " +
            "Call it when you need element numbers, text or the state of the screen; open_app and open_link already return the screen they land on.",
        parameters = objectSchema(required = emptyList()) {
            booleanProperty("detailed", "Also list each element's exact bounds, view class and resource id, like a trimmed UI hierarchy dump")
            booleanProperty(WHOLE_PAGE, "Return the plain text of the whole page instead, including what is above and below the screen, with no element numbers. Use it to read a long web page, article or table in one call instead of scrolling through it. In app lists it adds only the few rows the app keeps loaded")
            selectorProperty(FIND, "List only elements that match {text, id, role}, optional exact and index, instead of the whole screen")
            sayProperty(required = false)
            returnProperty()
        },
    )

    override fun promptNote(settings: ToolSettings) = listOfNotNull(
        "You can operate the phone. Work in a loop: look with $NAME, act with ${PhoneActionTool.NAME}, read what it returns, repeat until the goal is reached. " +
            "An action returns only what changed (new, changed and gone elements, '+N changed' when more changed than is listed), or the whole screen after open_app, home, back or any move to another screen: do not call $NAME again to check the result. " +
            "Call $NAME only when you see '+N changed', 'numbers moved' or need the elements you cannot see in the result. Pass observe=screenshot to get a picture with the result, it also arrives by itself when the app exposes almost no elements (games, maps, canvases), and with ${NAME} when the screen reads as empty or a browser page is not exposed yet: then act on the picture with tap_at, scroll or swipe, or read again in a moment.",
        "Every call costs seconds, so make as few as you can. Do not read the screen before open_app or open_link, their result already holds the new screen. " +
            "Put the steps you are sure of into one ${PhoneActionTool.NAME} with 'steps', for example tap the search field, then type with submit, in a single call. " +
            "To reach a web page, an app deep link, a phone number, a place on the map or a system settings page use open_link (settings:wifi, settings:app:<app name>) instead of tapping through menus.",
        "Apps differ, so read what the screen says before you act in an app you have not used yet. The header names the app in front, and 'Moved from A to B' means the action left the app you were in: go back if that was not the plan. " +
            "If open_app does not find an app, the error lists the installed apps, use the exact name from it. " +
            "An element number means the screen you were last shown: if the screen moved on, the tool finds the element again by its text or tells you it is gone, then read the screen again.",
        "The phone panel with the log floats over the lower part of the screen: taps and swipes pass through it and screenshots hide it, so what lies under it is still reachable. " +
            "Typing never needs the keyboard: ${PhoneActionTool.NAME} type sets the text directly and keeps the keyboard closed while you work, so do not tap a field just to focus it first. " +
            "The result says what the field now reads, and if that differs from what you typed the page changed it. " +
            "'The page changed: address bar ... or page title ...' means you are on another page even when the list of elements looks alike. A line 'behind the keyboard' marks elements the open keyboard hides.",
        "A result can open with 'The user did this since you last looked: ...' or 'The screen changed since you last looked ...': the user touched the phone, or the app moved on by itself. " +
            "Take it into account and do not redo what the user already did. If it says the user pressed Stop or the front app changed, look at the screen again before you continue.",
        "Every phone call carries a 'say' phrase that the user sees next to the cursor: one short sentence, first person, in the user's language, about what you do right now, like \"Opening Settings\" or \"Scrolling to find Wi-Fi\". Plain text, no markdown, at most ${PhoneSay.MAX_CHARS} characters.",
        "Element numbers go stale as soon as the screen changes, so take them from the screen the last action returned, or address elements by 'target' (text, id or role). " +
            "To read a long page, article or table, call $NAME with whole_page=true once instead of scrolling through it. " +
            "Use scroll_to with a target to reach something off screen instead of scrolling blindly, wait_for with an explicit timeout_ms after anything that loads instead of guessing a pause, and 'steps' to batch a sequence you are sure about.",
        "Directions: scroll and scroll_to take where you want to look, 'down' shows what is further down the page or list and 'up' goes back toward the top. swipe takes where the finger moves, so swipe 'up' shows what is below and swipe 'down' shows what is above: scroll down and swipe up do the same thing. " +
            "Use scroll or scroll_to for lists and pages, and swipe only for gestures like pulling a shade or paging a carousel. A list marked 'scroll down/up' has more content in both of those directions. After a scroll read the new screen: if it looks the same you reached the end, so do not repeat it.",
        "When you finish, the user stays on the screen you left and is not taken back to this chat unless you pass return_to_chat=true on a phone call (the latest value you pass counts). " +
            "Pass it after a long task with many steps, when you collected something the user has to read, when you could not finish, or when you need an answer or a decision. " +
            "Do not pass it when the screen you reached is the point of the request, like opening Settings, the gallery, an app, a contact or a page, or flipping a switch: then stay there and keep your reply to one short line.",
        "If the context block says the user opened you over an app, that app is already on screen: act in it, and do not close it, go home or open it again unless the user asks.",
        "If an action fails or changes nothing, do not repeat it more than twice: pick another element, scroll, or look at the pixels with ${PhoneScreenshotTool.NAME} (games, canvases and custom views have no text list).",
        "Never enter passwords or payment details, and never confirm purchases or deletions, unless the user said so in this chat.",
        CHOICE_NOTE.takeIf { settings.phoneUse.hasBackground && !settings.phoneUse.backgroundOnly },
        OWN_SCREEN_NOTE.takeIf { settings.phoneUse.hasBackground },
    ).joinToString("\n")

    override suspend fun execute(desk: PhoneDesk, arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        if (arguments.optionalBoolean(WHOLE_PAGE) == true) {
            return desk.readPage(arguments.sayOrNull())?.let { ToolOutcome(it) } ?: ToolOutcome.error(PhoneControl.NOT_CONNECTED)
        }
        val find = PhoneRequestParser.selector(arguments, FIND)
        val reading = desk.read(arguments.sayOrNull(), arguments.optionalBoolean("detailed") ?: false, find)
            ?: return ToolOutcome.error(PhoneControl.NOT_CONNECTED)
        return if (reading.snapshot.needsRetry && find == null && !reading.isBlank) desk.withPicture(reading.text, attachments) else ToolOutcome(reading.text)
    }

    companion object {
        const val NAME = "phone_screen"
        private const val FIND = "find"
        private const val WHOLE_PAGE = "whole_page"
    }
}

class PhoneScreenshotTool(control: PhoneControl, private val attachments: AttachmentStore) : PhoneTool(control) {
    override val spec = ToolSpec(
        name = NAME,
        description = "Takes a picture of the phone screen so you can see it, not only read its text. " +
            "Without parameters it captures the whole screen. Pass element (a number from ${PhoneScreenTool.NAME}) or x, y, width, height " +
            "in screen pixels to capture only that part. Set marks to draw the element numbers of tappable things over the picture. " +
            "Apps that block screenshots (banking, passwords) cannot be captured.",
        parameters = objectSchema(required = emptyList()) {
            integerProperty("element", "Capture only this element of the latest ${PhoneScreenTool.NAME} result", minimum = 1, maximum = MAX_ELEMENT)
            integerProperty("x", "Left edge of the area in screen pixels", minimum = 0, maximum = MAX_COORDINATE)
            integerProperty("y", "Top edge of the area in screen pixels", minimum = 0, maximum = MAX_COORDINATE)
            integerProperty("width", "Area width in screen pixels", minimum = 1, maximum = MAX_COORDINATE)
            integerProperty("height", "Area height in screen pixels", minimum = 1, maximum = MAX_COORDINATE)
            booleanProperty("marks", "Draw the element numbers over tappable elements")
            sayProperty(required = false)
            returnProperty()
        },
    )

    override suspend fun execute(desk: PhoneDesk, arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        if (!control.isReady()) return ToolOutcome.error(PhoneControl.NOT_CONNECTED)
        val result = desk.screenshot(region(arguments), arguments.optionalBoolean("marks") ?: false, arguments.sayOrNull())
        val captured = when (result) {
            is ScreenshotResult.Failed -> return ToolOutcome.error(result.reason)
            is ScreenshotResult.Captured -> result
        }
        val file = attachments.importBytes(FILE_NAME, captured.jpeg, forModel = true)
        return ToolOutcome(describeScreenshot(captured), attachments = listOf(file))
    }

    private fun region(arguments: JsonObject): ScreenRegion {
        arguments.optionalInt("element")?.let { return ScreenRegion.Element(it) }
        val width = arguments.optionalInt("width") ?: return ScreenRegion.Full
        val height = arguments.optionalInt("height") ?: throw ToolArgumentException("An area needs both 'width' and 'height'")
        return ScreenRegion.Area(arguments.optionalInt("x") ?: 0, arguments.optionalInt("y") ?: 0, width, height)
    }

    companion object {
        const val NAME = "phone_screenshot"
        private const val FILE_NAME = "screenshot.jpg"
        private const val MAX_ELEMENT = 500
        private const val MAX_COORDINATE = 10_000
    }
}

class PhoneActionTool(control: PhoneControl, private val attachments: AttachmentStore, private val prompts: UserPrompts, private val texts: Context) : PhoneTool(control) {
    override val spec = ToolSpec(
        name = NAME,
        description = "Performs actions on the phone, then reports what changed on the screen: new, changed and gone elements, with '+N changed' when more changed than fits. " +
            "After open_app, home, back or any action that moves to another screen it returns the whole screen like ${PhoneScreenTool.NAME}, so you do not need to read it again. " +
            "Actions: ${PhoneRequestParser.ACTIONS}. Pass one with 'action', or up to ${PhoneRequestParser.MAX_STEPS} in a batch with 'steps'. " +
            "Element numbers come from the latest ${PhoneScreenTool.NAME} or $NAME result; 'target' finds an element by its text, id or role instead. " +
            "Prefer elements and targets over coordinates. To move through a list or a page use scroll or scroll_to, and keep swipe for gestures like pulling a shade or paging a carousel. " +
            "open_link opens a web address, deep link or system settings page in one step, so use it instead of opening a browser or Settings and tapping through.",
        parameters = PhoneActionSchema.parameters(),
    )

    override val defaultPermission = ToolPermission.ASK

    override val timeoutMs = TIMEOUT_MS

    override suspend fun execute(desk: PhoneDesk, arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        if (!control.isReady()) return ToolOutcome.error(PhoneControl.NOT_CONNECTED)
        val request = PhoneRequestParser.parse(arguments)
        val report = desk.run(request, guard(settings, context)) ?: return ToolOutcome.error(PhoneControl.NOT_CONNECTED)
        val text = report.render()
        if (report.failed) return ToolOutcome.error(text)
        val wantsPicture = request.observe == Observe.SCREENSHOT || (report.sparseScreen && request.observe != Observe.NONE)
        return if (wantsPicture) desk.withPicture(text, attachments) else ToolOutcome(text)
    }

    private fun guard(settings: ToolSettings, context: ToolContext): ActionGuard? = when {
        settings.phoneUse.backgroundOnly || context.isSubagent -> SystemWindows.forSubagents
        settings.permission(NAME, defaultPermission) != ToolPermission.AUTO -> null
        else -> {
            val allowed = mutableSetOf<String>()
            ActionGuard { packageName, step ->
                val refusal = if (!SystemWindows.needsConsent(packageName) || packageName in allowed) null else ask(context.chatId, step)
                if (refusal == null) allowed += packageName
                refusal
            }
        }
    }

    private suspend fun ask(chatId: String, step: String): String? {
        val allow = texts.getString(R.string.system_window_allow)
        val question = UserQuestion(
            question = texts.getString(R.string.system_window_question, step),
            header = texts.getString(R.string.system_window_header),
            options = listOf(QuestionOption(allow, null), QuestionOption(texts.getString(R.string.system_window_deny), null)),
            multiSelect = false,
            allowCustom = false,
        )
        val answer = withTimeoutOrNull(CONSENT_TIMEOUT_MS) { prompts.ask(chatId, question) }
        return CONSENT_REFUSAL.takeUnless { answer is PromptAnswer.Chosen && allow in answer.chosen }
    }

    companion object {
        const val NAME = "phone_action"
        private const val CONSENT_TIMEOUT_MS = 90_000L
        private const val CONSENT_REFUSAL = "Not done: this is a system window (permission, power saving or an install) and the user did not allow the press. Do not try it another way, tell them what the window asks for."
        private const val TIMEOUT_MS = 240_000L
    }
}

private suspend fun PhoneDesk.withPicture(text: String, attachments: AttachmentStore): ToolOutcome = when (val result = screenshot(ScreenRegion.Full, marks = true)) {
    is ScreenshotResult.Failed -> ToolOutcome("$text\n\nNo screenshot: ${result.reason}")
    is ScreenshotResult.Captured -> {
        val file = attachments.importBytes("screenshot.jpg", result.jpeg, forModel = true)
        ToolOutcome("$text\n\n${describeScreenshot(result)}", attachments = listOf(file))
    }
}

private fun describeScreenshot(captured: ScreenshotResult.Captured): String {
    val area = captured.region
    val scaleNote = if (captured.scale < 1f) {
        " The picture is scaled to ${"%.0f".format(captured.scale * SHOT_PERCENT)}%: a point at (px, py) in it is at (${area.left} + px / ${"%.3f".format(captured.scale)}, ${area.top} + py / ${"%.3f".format(captured.scale)}) on the screen."
    } else {
        " A point at (px, py) in the picture is at (${area.left} + px, ${area.top} + py) on the screen."
    }
    return "Screenshot of the area ${area.left},${area.top} to ${area.right},${area.bottom}.$scaleNote"
}

private const val SHOT_PERCENT = 100

private const val CHOICE_NOTE = "You decide where each phone task runs with the screen parameter: $SCREEN_CHOICE. " +
    "Say once, in a few words, where you work, like \"doing it in the background\", and keep one task on one screen. " +
    "When the user has to see the result of background work, finish with phone_action show_user, it puts your app in front of them."

private const val OWN_SCREEN_NOTE = "The background screen starts empty and has only the back button, so begin with open_app or open_link. " +
    "Apps open there as a separate copy that the user does not see. Some apps exist only once: one that the user or another agent has on screen will not open there. Never start apps with a shell command. " +
    "Element numbers and coordinates belong to the screen you read them from. The user can watch and touch the background screen from this chat, so for a sign-in, a code or a CAPTCHA there call phone_handoff. " +
    "The phone panel, the cursor and return_to_chat exist only on the user's screen. The background screen closes by itself after the work, do not close apps yourself."

private fun JsonObject.sayOrNull(): String? = PhoneSay.clean(optionalString(SAY))

package dev.huecoder.md3agent.system.control

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.annotation.StringRes
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.assistant.AssistantPresence
import kotlinx.coroutines.delay

internal class PhoneExecutor(
    private val context: Context,
    private val session: PhoneUseSession,
    private val assistant: AssistantPresence,
    private val reader: ScreenReader,
    private val gestures: PhoneGestures,
    private val injector: InputInjector,
) {
    private val repeats = RepeatGuard()

    suspend fun run(service: AccessibilityService, request: PhoneRequest): PhoneReport {
        session.agentBusy(true)
        try {
            return withQuietKeyboard(service) { runSteps(service, request) }
        } finally {
            session.agentBusy(false)
        }
    }

    private suspend fun <T> withQuietKeyboard(service: AccessibilityService, block: suspend () -> T): T {
        if (reader.ownInputFocused(service)) return block()
        val controller = service.softKeyboardController
        val previous = controller.showMode
        val wasOpen = reader.keyboardTop(service) != null
        if (!controller.setShowMode(AccessibilityService.SHOW_MODE_HIDDEN)) return block()
        if (wasOpen) delay(KEYBOARD_HIDE_MS)
        try {
            return block()
        } finally {
            controller.setShowMode(previous)
        }
    }

    private suspend fun runSteps(service: AccessibilityService, request: PhoneRequest): PhoneReport {
        val reports = mutableListOf<StepReport>()
        val chat = session.chatId.value
        val seen = reader.shown.takeIf { chat != null && reader.shownChat == chat }
        val beforeScreen = if (request.observe == Observe.NONE) null else reader.snapshot(service)
        val before = beforeScreen?.probe ?: reader.probe(service)
        val stale = staleness(seen, beforeScreen)
        val notice = notice(session.takeUserNotes(chat), stale)
        val first = request.steps.first()
        val abort = when {
            stale?.appChanged == true && first.action.dependsOnLook() -> STALE_ABORT
            stale?.layoutMoved == true && first.action.usesCoordinates() -> MOVED_ABORT
            else -> null
        }
        if (abort != null && beforeScreen != null) {
            reader.markShown(beforeScreen, chat)
            val failure = StepReport(first.action.title(), ActionResult.Failed(abort))
            return PhoneReport(listOf(failure), true, withState(service, beforeScreen.describe()), null, request.observe, beforeScreen.isSparse, notice)
        }
        for ((index, step) in request.steps.withIndex()) {
            val result = runStep(service, step)
            reports += StepReport(step.action.title(), result)
            if (result is ActionResult.Failed && request.stopOnError) break
            if (index < request.steps.lastIndex && step.action.mayChangeScreen()) settle(service, SETTLE_BETWEEN_MS)
        }
        if (request.steps.any { it.action.mayChangeScreen() }) settle(service, SETTLE_MAX_MS, before.fingerprint)
        val snapshot = if (request.observe == Observe.NONE) null else reader.snapshot(service)
        snapshot?.let { reader.markShown(it, chat) }
        val after = snapshot?.probe ?: reader.probe(service)
        val changed = after.fingerprint != before.fingerprint
        val hint = LOOP_HINT.takeIf { repeats.record(request.steps.joinToString("|") { it.action.title() }, changed) }
        val observed = snapshot?.let { observation(service, request, it, beforeScreen, changed) }
        return PhoneReport(reports, changed, observed, hint, request.observe, snapshot?.isSparse == true, notice)
    }

    suspend fun read(service: AccessibilityService, detailed: Boolean, find: ElementSelector?): ScreenReading {
        val leftOwnApp = reader.isOwnAppInFront(service)
        if (leftOwnApp) leaveOwnApp(service)
        var snapshot = reader.snapshotFresh(service)
        var attempt = 0
        while (snapshot.needsRetry && attempt < RECOVERY_ATTEMPTS) {
            attempt++
            delay(RECOVERY_WAIT_MS)
            snapshot = reader.snapshotFresh(service)
        }
        reader.markShown(snapshot, session.chatId.value)
        val description = withState(service, snapshot.describe(detailed, find) + unreadableNote(service, snapshot) + offScreenNote(service, snapshot, find))
        val notes = notice(session.takeUserNotes(session.chatId.value), null)
        return ScreenReading(snapshot, listOfNotNull(HOME_FIRST_NOTE.takeIf { leftOwnApp }, notes, description).joinToString("\n"))
    }

    suspend fun page(service: AccessibilityService): String {
        val leftOwnApp = reader.isOwnAppInFront(service)
        if (leftOwnApp) leaveOwnApp(service)
        val snapshot = reader.snapshotFresh(service)
        val text = ScreenTree.pageText(reader.frontRoot(service))
        val shown = if (text.length > MAX_PAGE_CHARS) text.take(MAX_PAGE_CHARS) + "\n$PAGE_CUT_NOTE" else text
        val body = shown.ifEmpty { NO_PAGE_TEXT }
        return listOfNotNull(HOME_FIRST_NOTE.takeIf { leftOwnApp }, "App: ${snapshot.appName}\n$PAGE_HEADER\n$body").joinToString("\n")
    }

    private fun observation(service: AccessibilityService, request: PhoneRequest, snapshot: ScreenSnapshot, before: ScreenSnapshot?, changed: Boolean): String {
        val moved = movedNote(before, snapshot) + (PageChanges.note(before, snapshot)?.let { "$it\n" }.orEmpty())
        if (request.observe == Observe.SCREEN) return withState(service, moved + snapshot.describe())
        val changes = ScreenChanges.between(before?.elements.orEmpty(), snapshot.elements)
        val navigated = before?.packageName != snapshot.packageName ||
            request.steps.any { it.action.opensScreen() } ||
            changes.replacesScreen(before?.elements?.size ?: 0, snapshot.elements.size)
        if (navigated) return withState(service, moved + snapshot.describe())
        val summary = moved + "App: ${snapshot.appName}\n" + when {
            !changes.isEmpty -> changes.describe()
            changed -> NOTHING_NEW
            else -> NOTHING_CHANGED
        }
        return withState(service, summary)
    }

    private fun offScreenNote(service: AccessibilityService, snapshot: ScreenSnapshot, find: ElementSelector?): String {
        val text = find?.text ?: return ""
        if (ElementPicker.pick(find, snapshot.elements) !is Pick.Missing) return ""
        val hidden = ScreenTree.findAnywhere(reader.frontRoot(service), text).count { !it.isVisibleToUser }
        return if (hidden > 0) "\n$hidden more match \"$text\" above or below the screen: scroll_to this text to bring one into view." else ""
    }

    private fun unreadableNote(service: AccessibilityService, snapshot: ScreenSnapshot): String = when {
        snapshot.elements.isEmpty() -> "\nWindows: ${reader.windowsSummary(service)}"
        snapshot.webEmpty -> "\n$WEB_EMPTY_NOTE"
        else -> ""
    }

    private class Staleness(val appChanged: Boolean, val layoutMoved: Boolean, val text: String)

    private fun staleness(seen: ScreenSnapshot?, now: ScreenSnapshot?): Staleness? {
        if (seen == null || now == null) return null
        val from = seen.packageName
        val to = now.packageName
        if (from != null && to != null && from != to) {
            return Staleness(true, true, "The front app changed since you last looked: it was ${seen.appName}, now ${now.appName}.")
        }
        val layoutMoved = (seen.keyboardTop != null) != (now.keyboardTop != null)
        val page = PageChanges.note(seen, now)
        if (seen.probe.fingerprint == now.probe.fingerprint && !layoutMoved) return null
        val changes = ScreenChanges.between(seen.elements, now.elements)
        if (changes.isEmpty && !layoutMoved && page == null) return null
        val keyboard = if (layoutMoved) (if (now.keyboardTop != null) KEYBOARD_OPENED else KEYBOARD_CLOSED) else null
        val lines = changes.takeUnless { it.isEmpty }?.let { "The screen changed since you last looked, not by this call:\n${it.describe(STALE_LINES, numbered = false)}" }
        return Staleness(false, layoutMoved, listOfNotNull(page, keyboard, lines).joinToString("\n"))
    }

    private fun notice(notes: List<String>, stale: Staleness?): String? {
        val parts = listOfNotNull(
            notes.takeIf { it.isNotEmpty() }?.let { "The user did this since you last looked: ${it.joinToString("; ")}." },
            stale?.text,
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun movedNote(before: ScreenSnapshot?, after: ScreenSnapshot): String {
        val from = before?.packageName ?: return ""
        if (after.packageName == null || from == after.packageName) return ""
        return "Moved from ${before.appName} to ${after.appName}.\n"
    }

    private fun withState(service: AccessibilityService, text: String): String = reader.state(service)?.let { "$text\n$it" } ?: text

    private suspend fun runStep(service: AccessibilityService, step: PhoneStep): ActionResult {
        val action = step.action
        val say = step.say
        if (action.mayChangeScreen()) stepAsideForAssistant(service)
        val leftOwnApp = action.touchesScreen() && reader.isOwnAppInFront(service)
        if (leftOwnApp) {
            leaveOwnApp(service)
            if (action.usesNumbers()) return ActionResult.Failed("The assistant's own app was in front, so I went to the home screen. Read the screen again before using element numbers.")
        }
        val result = perform(service, action, say)
        return if (leftOwnApp) result.withNote(HOME_FIRST_NOTE) else result
    }

    private suspend fun perform(service: AccessibilityService, action: PhoneAction, say: String?): ActionResult {
        return when (action) {
            is PhoneAction.Tap -> tap(service, action.target, say, Press.TAP)
            is PhoneAction.LongPress -> tap(service, action.target, say, Press.LONG)
            is PhoneAction.DoubleTap -> tap(service, action.target, say, Press.DOUBLE)
            is PhoneAction.TapAt -> tapPoint(service, action.x, action.y, say)
            is PhoneAction.Type -> type(service, action, say)
            is PhoneAction.Scroll -> scroll(service, action, say)
            is PhoneAction.ScrollTo -> scrollTo(service, action, say)
            is PhoneAction.Swipe -> swipe(service, action.spec, say)
            is PhoneAction.Drag -> drag(service, action, say)
            is PhoneAction.Press -> press(service, action.key, say)
            is PhoneAction.OpenApp -> openApp(service, action.name, say)
            is PhoneAction.OpenLink -> openLink(service, action.url, say)
            is PhoneAction.Wait -> pause(action.millis, say)
            is PhoneAction.WaitFor -> waitFor(service, action, say)
        }
    }

    private enum class Press { TAP, LONG, DOUBLE }

    private sealed interface Located {
        class Ready(val element: ScreenElement, val node: AccessibilityNodeInfo?, val box: ScreenBox) : Located
        class Problem(val message: String) : Located
    }

    private fun locate(service: AccessibilityService, target: Target): Located = when (target) {
        is Target.Numbered -> {
            val snapshot = reader.shown
            val element = snapshot?.elements?.getOrNull(target.number - 1)
            when {
                snapshot == null -> Located.Problem("Read the screen first with phone_screen")
                element == null -> Located.Problem("No element [${target.number}] on the last screen, read it again")
                else -> shownElement(service, snapshot, element)
            }
        }
        is Target.Selected -> {
            val snapshot = reader.snapshot(service)
            when (val pick = ElementPicker.pick(target.selector, snapshot.elements)) {
                is Pick.Found -> ready(service, snapshot, pick.element)
                is Pick.Ambiguous -> Located.Problem(ambiguity(target.selector, pick.candidates))
                is Pick.Missing -> Located.Problem(missing(target.selector, pick.matches, snapshot))
            }
        }
    }

    private fun shownElement(service: AccessibilityService, snapshot: ScreenSnapshot, element: ScreenElement): Located {
        val node = snapshot.nodes[element.number]
        if (node == null || (node.refresh() && (element.label.isEmpty() || ScreenTree.labelOf(node) == element.label))) return ready(service, snapshot, element)
        val fresh = reader.snapshot(service)
        val moved = ElementPicker.relocate(element, fresh.elements)
            ?: return Located.Problem("Element [${element.number}] ${label(element)} is gone, the screen changed since you read it. Read the screen again.")
        return ready(service, fresh, moved)
    }

    private fun ready(service: AccessibilityService, snapshot: ScreenSnapshot, element: ScreenElement): Located.Ready {
        val node = snapshot.nodes[element.number]
        val screen = reader.screenSize(service)
        val fresh = node?.refresh() == true
        val live = if (fresh) Rect().also { node.getBoundsInScreen(it) }.takeUnless { it.isEmpty }?.let(ScreenBox::of) else null
        val box = (live ?: element.bounds).clippedTo(screen)
        return Located.Ready(element, node, box)
    }

    private fun ScreenBox.clippedTo(screen: Point): ScreenBox {
        val clipped = ScreenBox(left.coerceAtLeast(0), top.coerceAtLeast(0), right.coerceAtMost(screen.x), bottom.coerceAtMost(screen.y))
        return if (clipped.isEmpty) this else clipped
    }

    private fun ambiguity(selector: ElementSelector, candidates: List<ScreenElement>): String =
        "Several elements match ${selector.describe()}, nothing was done. Add index (counting from 1) or a more specific target:\n" +
            candidates.joinToString("\n") { ScreenText.line(it, detailed = false) }

    private fun missing(selector: ElementSelector, matches: Int, snapshot: ScreenSnapshot): String {
        val prefix = if (selector.index != null && matches > 0) "Only $matches elements match ${selector.describe().substringBefore(" #")}, there is no #${selector.index}"
        else "No element matches ${selector.describe()}"
        val scrollable = snapshot.elements.any { it.scrollable }
        val advice = if (scrollable) "Try scroll_to, or read the screen to see what is there." else "Read the screen to see what is there."
        return "$prefix (${snapshot.elements.size + snapshot.hidden} elements on the screen). $advice"
    }

    private fun label(element: ScreenElement): String = element.label.ifEmpty { element.role }.take(CAPTION_LABEL_CHARS)

    private fun name(element: ScreenElement): String = "[${element.number}] ${label(element)}"

    private suspend fun tap(service: AccessibilityService, target: Target, say: String?, kind: Press): ActionResult {
        val located = locate(service, target)
        if (located !is Located.Ready) return ActionResult.Failed((located as Located.Problem).message)
        val x = located.box.centerX
        val y = located.box.centerY
        val (automatic, verb, noun) = when (kind) {
            Press.TAP -> Triple(R.string.phone_use_tap, "Tapped", "tap")
            Press.LONG -> Triple(R.string.phone_use_long_press, "Long-pressed", "long press")
            Press.DOUBLE -> Triple(R.string.phone_use_double_tap, "Double-tapped", "double tap")
        }
        val caption = caption(say, automatic, label(located.element))
        val perform: suspend () -> ActionResult = {
            if (pressElement(service, located, kind)) ActionResult.Done("$verb ${name(located.element)}")
            else ActionResult.Failed("The $noun on ${name(located.element)} did not go through, the system cancelled the gesture")
        }
        return if (kind == Press.DOUBLE) session.doubleClick(x, y, caption, perform) else session.click(x, y, caption, perform)
    }

    private suspend fun tapPoint(service: AccessibilityService, x: Int, y: Int, say: String?): ActionResult =
        session.click(x, y, caption(say, R.string.phone_use_tap_point)) {
            if (retrying { gestures.tap(service, x, y) } || injector.tap(x, y)) ActionResult.Done("Tapped at $x,$y") else ActionResult.Failed("The system cancelled the gesture")
        }

    private suspend fun pressElement(service: AccessibilityService, target: Located.Ready, kind: Press): Boolean {
        val x = target.box.centerX
        val y = target.box.centerY
        val gesture: suspend () -> Boolean = when (kind) {
            Press.TAP -> { { gestures.tap(service, x, y) } }
            Press.LONG -> { { gestures.longPress(service, x, y) } }
            Press.DOUBLE -> { { gestures.doubleTap(service, x, y) } }
        }
        if (retrying(gesture)) return true
        val semantic = target.node?.let(::clickableAncestor)
        val viaNode = when (kind) {
            Press.TAP -> semantic?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Press.LONG -> semantic?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            Press.DOUBLE -> semantic?.let { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) && it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        }
        if (viaNode == true) return true
        return when (kind) {
            Press.TAP -> injector.tap(x, y)
            Press.LONG -> injector.longPress(x, y, PhoneGestures.LONG_PRESS_MS)
            Press.DOUBLE -> injector.tap(x, y) && injector.tap(x, y)
        }
    }

    private suspend fun retrying(gesture: suspend () -> Boolean): Boolean {
        repeat(GESTURE_ATTEMPTS) { attempt ->
            if (gesture()) return true
            if (attempt < GESTURE_ATTEMPTS - 1) delay(GESTURE_RETRY_MS)
        }
        return false
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        generateSequence(node) { it.parent }.firstOrNull { it.isClickable || it.isLongClickable }

    private suspend fun type(service: AccessibilityService, action: PhoneAction.Type, say: String?): ActionResult {
        val caption = caption(say, R.string.phone_use_type, action.text.take(CAPTION_LABEL_CHARS))
        val field = action.target?.let { target ->
            val located = locate(service, target)
            if (located !is Located.Ready) return ActionResult.Failed((located as Located.Problem).message)
            located
        }
        var input = reader.frontRoot(service)?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (field != null && !isSameField(input, field)) {
            field.node?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            input = reader.frontRoot(service)?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (!isSameField(input, field)) {
                session.click(field.box.centerX, field.box.centerY, caption) { pressElement(service, field, Press.TAP) }
                input = awaitEditableFocus(service) ?: field.node
            }
        }
        val editable = input ?: return ActionResult.Failed("No input field is focused, tap one first or pass its element number or target")
        if (!editable.isEditable) return ActionResult.Failed("That element is not a text field")
        val bounds = Rect().also(editable::getBoundsInScreen)
        if (field == null) session.aim(bounds.centerX(), bounds.centerY(), caption)
        val reads = setText(editable, action.text) ?: return ActionResult.Failed("The field refused the text")
        val typed = if (editable.isPassword || reads == action.text) "Typed the text" else "Typed the text, but the field now reads \"${reads.take(TYPED_ECHO_CHARS)}\""
        if (!action.submit) return ActionResult.Done(typed)
        return ActionResult.Done("$typed and " + submit(service, editable, ScreenBox.of(bounds), caption))
    }

    private suspend fun awaitEditableFocus(service: AccessibilityService): AccessibilityNodeInfo? {
        var waited = 0L
        while (true) {
            delay(FOCUS_SETTLE_MS)
            waited += FOCUS_SETTLE_MS
            val focused = reader.frontRoot(service)?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused?.isEditable == true || waited >= FOCUS_WAIT_MS) return focused
        }
    }

    private suspend fun setText(field: AccessibilityNodeInfo, text: String): String? {
        val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        var accepted = false
        repeat(SET_TEXT_ATTEMPTS) {
            if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) accepted = true
            delay(SET_TEXT_SETTLE_MS)
            if (accepted) {
                field.refresh()
                val now = field.text?.toString().orEmpty()
                if (field.isPassword || now == text) return now
            }
        }
        return if (accepted) field.text?.toString().orEmpty() else null
    }

    private fun isSameField(focused: AccessibilityNodeInfo?, field: Located.Ready): Boolean {
        if (focused == null) return false
        if (field.node != null && focused == field.node) return true
        val bounds = Rect().also(focused::getBoundsInScreen)
        return ScreenBox.of(bounds).intersects(field.box) && bounds.contains(field.box.centerX, field.box.centerY)
    }

    private suspend fun submit(service: AccessibilityService, field: AccessibilityNodeInfo, box: ScreenBox, caption: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && field.performAction(AccessibilityAction.ACTION_IME_ENTER.id)) return "pressed enter"
        if (injector.key(InputInjector.KEYCODE_ENTER)) return "pressed enter through the system shell"
        val snapshot = reader.snapshot(service)
        val button = submitButton(snapshot, box)
        if (button != null) {
            val located = ready(service, snapshot, button)
            val tapped = session.click(located.box.centerX, located.box.centerY, caption) { pressElement(service, located, Press.TAP) }
            if (tapped) return "tapped the ${name(button)} button because enter is not supported here"
        }
        return "could not submit: enter is not supported in this field, find and tap the send or search button"
    }

    private fun submitButton(snapshot: ScreenSnapshot, field: ScreenBox): ScreenElement? =
        snapshot.elements
            .filter { it.clickable && SUBMIT_LABEL.containsMatchIn(it.label) }
            .minByOrNull { distance(it.bounds, field) }

    private fun distance(first: ScreenBox, second: ScreenBox): Int =
        kotlin.math.abs(first.centerX - second.centerX) + kotlin.math.abs(first.centerY - second.centerY)

    private suspend fun scroll(service: AccessibilityService, action: PhoneAction.Scroll, say: String?): ActionResult {
        val container = when (val target = action.target) {
            null -> reader.snapshot(service).let { snapshot -> snapshot.elements.filter { it.scrollable }.maxByOrNull { it.bounds.width * it.bounds.height }?.let { ready(service, snapshot, it) } }
            else -> locate(service, target).let { located ->
                if (located !is Located.Ready) return ActionResult.Failed((located as Located.Problem).message)
                located
            }
        }
        val caption = caption(say, R.string.phone_use_scroll, directionLabel(action.direction))
        val screen = reader.screenSize(service)
        val box = container?.box ?: ScreenBox(0, 0, screen.x, screen.y)
        session.aim(box.centerX, box.centerY, caption)
        val web = container?.node?.let(ScreenTree::insideWeb) == true
        if (web) {
            val plan = SwipePlanner.inside(box, action.direction.opposite, durationMs = SCROLL_STEP_MS)
            val done = session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
                gestures.swipeAndHold(service, plan.from, plan.to, plan.durationMs) || swipeWithFallbacks(service, plan)
            }
            if (!done) return ActionResult.Failed("The system cancelled the gesture")
            settle(service, SETTLE_SCROLL_MS)
            return ActionResult.Done(scrolled(action.direction))
        }
        if (container?.node?.let { scrollNode(it, action.direction) } == true) return ActionResult.Done(scrolled(action.direction))
        val plan = SwipePlanner.inside(box, action.direction.opposite)
        return session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
            if (swipeWithFallbacks(service, plan)) ActionResult.Done("${scrolled(action.direction)}, done with a swipe") else ActionResult.Failed("The system cancelled the gesture")
        }
    }

    private fun scrollNode(node: AccessibilityNodeInfo, direction: SwipeDirection): Boolean {
        val (exact, fallback) = when (direction) {
            SwipeDirection.UP -> AccessibilityAction.ACTION_SCROLL_UP to AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            SwipeDirection.DOWN -> AccessibilityAction.ACTION_SCROLL_DOWN to AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            SwipeDirection.LEFT -> AccessibilityAction.ACTION_SCROLL_LEFT to AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            SwipeDirection.RIGHT -> AccessibilityAction.ACTION_SCROLL_RIGHT to AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else -> return false
        }
        return node.performAction(exact.id) || node.performAction(fallback)
    }

    private suspend fun scrollTo(service: AccessibilityService, action: PhoneAction.ScrollTo, say: String?): ActionResult {
        val caption = caption(say, R.string.phone_use_scroll_to, action.selector.text ?: action.selector.describe())
        session.say(caption)
        val directions = action.direction?.let { listOf(it) } ?: listOf(SwipeDirection.DOWN, SwipeDirection.UP)
        val screen = reader.screenSize(service)
        var container = ScreenBox(0, 0, screen.x, screen.y)
        val search = ScrollSearch(
            isVisible = {
                var snapshot = reader.snapshot(service)
                container = snapshot.elements.filter { it.scrollable }.maxByOrNull { it.bounds.width * it.bounds.height }?.bounds ?: container
                var pick = ElementPicker.pick(action.selector, snapshot.elements)
                val revealing = when (pick) {
                    is Pick.Missing -> showOffScreen(service, action.selector)
                    is Pick.Found -> pick.element.partial && revealed(snapshot, pick.element)
                    is Pick.Ambiguous -> false
                }
                if (revealing) {
                    settle(service, SETTLE_SCROLL_MS)
                    snapshot = reader.snapshot(service)
                    pick = ElementPicker.pick(action.selector, snapshot.elements)
                }
                pick is Pick.Ambiguous || (pick is Pick.Found && !pick.element.partial)
            },
            fingerprint = { reader.probe(service).fingerprint },
            scrollOnce = { direction ->
                val plan = SwipePlanner.inside(container, direction.opposite, durationMs = SCROLL_STEP_MS)
                val done = session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
                    gestures.swipeAndHold(service, plan.from, plan.to, plan.durationMs) || swipeWithFallbacks(service, plan)
                }
                if (done) settle(service, SETTLE_SCROLL_MS)
                done
            },
        )
        val outcome = search.run(directions, action.maxSwipes)
        val described = action.selector.describe()
        if (outcome !is SearchOutcome.Found) {
            return ActionResult.Failed(
                when (outcome) {
                    is SearchOutcome.EndReached -> "Scrolled to the end of the list in ${outcome.swipes} swipes and did not find $described"
                    is SearchOutcome.LimitReached -> "Did not find $described in ${outcome.swipes} swipes, raise max_swipes or look at the screen"
                    is SearchOutcome.GestureFailed -> "The system cancelled the scroll gesture after ${outcome.swipes} swipes"
                    is SearchOutcome.Found -> error("unreachable")
                },
            )
        }
        val snapshot = reader.snapshot(service)
        return when (val pick = ElementPicker.pick(action.selector, snapshot.elements)) {
            is Pick.Ambiguous -> ActionResult.Failed(ambiguity(action.selector, pick.candidates))
            is Pick.Missing -> ActionResult.Failed("$described scrolled out of view again, try once more")
            is Pick.Found -> {
                centerOnScreen(service, container, pick.element)
                val final = reader.snapshot(service).let { ElementPicker.pick(action.selector, it.elements) as? Pick.Found }?.element ?: pick.element
                ActionResult.Done("Found ${name(final)} after ${outcome.swipes} swipes, it is at ${final.bounds.centerX},${final.bounds.centerY}")
            }
        }
    }

    private fun revealed(snapshot: ScreenSnapshot, element: ScreenElement): Boolean {
        val node = snapshot.nodes[element.number] ?: return false
        return node.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
    }

    private fun showOffScreen(service: AccessibilityService, selector: ElementSelector): Boolean {
        val text = selector.text ?: return false
        val node = ScreenTree.findAnywhere(reader.frontRoot(service), text).firstOrNull { !it.isVisibleToUser } ?: return false
        return node.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
    }

    private suspend fun centerOnScreen(service: AccessibilityService, container: ScreenBox, element: ScreenElement) {
        val offset = element.bounds.centerY - container.centerY
        if (kotlin.math.abs(offset) < container.height * CENTER_TOLERANCE) return
        val finger = if (offset > 0) SwipeDirection.UP else SwipeDirection.DOWN
        val reach = (kotlin.math.abs(offset).toFloat() * 2f / container.height).coerceIn(MIN_CENTER_REACH, SwipePlanner.CONTAINER_REACH)
        val plan = SwipePlanner.inside(container, finger, reach, SCROLL_STEP_MS)
        session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, null) {
            gestures.swipeAndHold(service, plan.from, plan.to, plan.durationMs)
        }
        settle(service, SETTLE_SCROLL_MS)
    }

    private suspend fun swipe(service: AccessibilityService, spec: SwipeSpec, say: String?): ActionResult {
        val screen = reader.screenSize(service)
        val plan = SwipePlanner.plan(spec, screen.x, screen.y)
        val label = spec.direction?.takeUnless { it.isDiagonal }?.let { directionLabel(it) }
        val caption = if (label != null) caption(say, R.string.phone_use_swipe, label) else caption(say, R.string.phone_use_swipe_any)
        return session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
            if (swipeWithFallbacks(service, plan)) ActionResult.Done(swiped(plan)) else ActionResult.Failed("The system cancelled the swipe gesture")
        }
    }

    private fun scrolled(direction: SwipeDirection) = "Scrolled ${direction.key}, a list under it now shows ${direction.revealed}"

    private fun swiped(plan: SwipePlan) =
        "Swiped ${plan.finger.key} from ${plan.from.x},${plan.from.y} to ${plan.to.x},${plan.to.y}: the finger moved ${plan.finger.key}, so a list under it now shows ${plan.finger.opposite.revealed}"

    private suspend fun swipeWithFallbacks(service: AccessibilityService, plan: SwipePlan): Boolean =
        retrying { gestures.swipe(service, plan.from, plan.to, plan.durationMs) } || injector.swipe(plan.from, plan.to, plan.durationMs)

    private suspend fun drag(service: AccessibilityService, action: PhoneAction.Drag, say: String?): ActionResult {
        val screen = reader.screenSize(service)
        val points = action.path.map { ScreenPoint(it.x.coerceIn(0, screen.x - 1), it.y.coerceIn(0, screen.y - 1)) }
        val duration = action.durationMs ?: (DRAG_BASE_MS + DRAG_PER_POINT_MS * points.size)
        val first = points.first()
        val last = points.last()
        return session.dragging(first.x, first.y, last.x, last.y, duration, caption(say, R.string.phone_use_drag)) {
            if (retrying { gestures.path(service, points, duration) }) ActionResult.Done("Dragged through ${points.size} points") else ActionResult.Failed("The system cancelled the drag gesture")
        }
    }

    private fun press(service: AccessibilityService, key: GlobalKey, say: String?): ActionResult {
        session.say(caption(say, R.string.phone_use_press, keyLabel(key)))
        val code = when (key) {
            GlobalKey.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            GlobalKey.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            GlobalKey.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            GlobalKey.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            GlobalKey.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            GlobalKey.LOCK_SCREEN -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            GlobalKey.SCREENSHOT -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
        }
        return if (service.performGlobalAction(code)) ActionResult.Done("Pressed ${key.key}") else ActionResult.Failed("The system refused ${key.key}")
    }

    private suspend fun openApp(service: AccessibilityService, name: String, say: String?): ActionResult {
        val apps = InstalledApps.list(service.packageManager)
        val app = InstalledApps.best(apps, name)
            ?: return ActionResult.Failed("No installed app matches \"$name\". Installed apps: ${InstalledApps.names(apps)}")
        val match = matchNote(apps, name, app)
        if (reader.frontRoot(service)?.packageName == app.packageName) {
            return ActionResult.Done("${app.label} is already in front, nothing to open")
        }
        session.say(caption(say, R.string.phone_use_open, app.label))
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val started = runCatching { service.startActivity(intent) }
        if (started.isFailure) return ActionResult.Failed("Could not open ${app.label}: ${started.exceptionOrNull()?.message}")
        val arrived = waiter(service).await(WaitCondition.AppInFront(app.packageName), OPEN_APP_WAIT_MS)
        val loaded = arrived.met && awaitLoaded(service)
        return ActionResult.Done(
            when {
                loaded -> "Opened ${app.label}$match"
                arrived.met -> "Opened ${app.label}$match, but it is still loading, read the screen again or wait_for what you need"
                else -> "Started ${app.label}$match, it may still be loading"
            },
        )
    }

    private fun matchNote(apps: List<LaunchableApp>, name: String, app: LaunchableApp): String {
        if (InstalledApps.isExact(app, name)) return ""
        val others = InstalledApps.alternatives(apps, name, app)
        val also = if (others.isEmpty()) "" else ", other matches: ${others.joinToString { it.label }}"
        return " (closest match for \"$name\"$also)"
    }

    private class LinkOpen(val intent: Intent, val subject: String)

    private suspend fun openLink(service: AccessibilityService, url: String, say: String?): ActionResult {
        val target = LinkTargets.parse(url)
            ?: return ActionResult.Failed("\"${url.take(CAPTION_LABEL_CHARS)}\" is not a link open_link understands. ${LinkTargets.HELP}")
        val opening = when (target) {
            is LinkTarget.Address -> {
                val action = when (target.mode) {
                    LinkTarget.Mode.VIEW -> Intent.ACTION_VIEW
                    LinkTarget.Mode.DIAL -> Intent.ACTION_DIAL
                    LinkTarget.Mode.SEND -> Intent.ACTION_SENDTO
                }
                LinkOpen(Intent(action, Uri.parse(target.uri)), target.uri.take(CAPTION_LABEL_CHARS))
            }
            is LinkTarget.SettingsPage -> LinkOpen(Intent(target.action), "settings ${target.name}")
            is LinkTarget.AppInfo -> {
                val apps = InstalledApps.list(service.packageManager)
                val app = InstalledApps.best(apps, target.app)
                    ?: return ActionResult.Failed("No installed app matches \"${target.app}\". Installed apps: ${InstalledApps.names(apps)}")
                LinkOpen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)), "${app.label} info")
            }
        }
        opening.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        session.say(caption(say, R.string.phone_use_open, opening.subject))
        val baseline = reader.probe(service).fingerprint
        val started = runCatching { service.startActivity(opening.intent) }
        started.exceptionOrNull()?.let { error ->
            val reason = if (error is ActivityNotFoundException) "nothing on this phone can open it" else error.message.orEmpty()
            return ActionResult.Failed("Could not open ${opening.subject}: $reason")
        }
        val moved = awaitMoved(service, baseline)
        val loaded = moved && awaitLoaded(service)
        return ActionResult.Done(
            when {
                loaded -> "Opened ${opening.subject}"
                moved -> "Opened ${opening.subject}, but it is still loading, read the screen again or wait_for what you need"
                else -> "Started ${opening.subject}, the screen has not changed yet, it may still be loading"
            },
        )
    }

    private suspend fun awaitMoved(service: AccessibilityService, from: Long): Boolean {
        var waited = 0L
        while (waited < OPEN_APP_WAIT_MS) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
            if (reader.probe(service).fingerprint != from) return true
        }
        return false
    }

    private suspend fun awaitLoaded(service: AccessibilityService): Boolean {
        var waited = 0L
        var quietFor = 0L
        var previous = reader.probe(service)
        while (waited < LOAD_MAX_MS) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
            val current = reader.probe(service)
            quietFor = if (current.fingerprint == previous.fingerprint) quietFor + SETTLE_POLL_MS else 0L
            previous = current
            if (quietFor >= LOAD_QUIET_MS && !current.loading) return true
        }
        return false
    }

    private suspend fun pause(millis: Long, say: String?): ActionResult {
        session.say(caption(say, R.string.phone_use_wait))
        session.waiting(true)
        try {
            delay(millis)
        } finally {
            session.waiting(false)
        }
        return ActionResult.Done("Waited $millis ms")
    }

    suspend fun awaitCondition(service: AccessibilityService, condition: WaitCondition, timeoutMs: Long): WaitOutcome =
        waiter(service).await(resolved(service, condition), timeoutMs)

    private fun resolved(service: AccessibilityService, condition: WaitCondition): WaitCondition = when (condition) {
        is WaitCondition.AppInFront -> WaitCondition.AppInFront(InstalledApps.find(service.packageManager, condition.packageName)?.packageName ?: condition.packageName)
        else -> condition
    }

    private suspend fun waitFor(service: AccessibilityService, action: PhoneAction.WaitFor, say: String?): ActionResult {
        val condition = resolved(service, action.condition)
        session.say(caption(say, R.string.phone_use_wait_for, waitSubject(condition)))
        session.waiting(true)
        try {
            val outcome = waiter(service).await(condition, action.timeoutMs)
            return if (outcome.met) ActionResult.Done(outcome.detail) else ActionResult.Failed(outcome.detail)
        } finally {
            session.waiting(false)
        }
    }

    private fun waitSubject(condition: WaitCondition): String = when (condition) {
        is WaitCondition.TextVisible -> condition.text
        is WaitCondition.TextGone -> condition.text
        is WaitCondition.AppInFront -> condition.packageName
        is WaitCondition.Idle -> context.getString(R.string.phone_use_wait_idle)
        WaitCondition.ScreenChanged -> context.getString(R.string.phone_use_wait_change)
    }

    private fun waiter(service: AccessibilityService) = Waiter(probe = { reader.probe(service) }, clock = SystemClock::elapsedRealtime)

    private suspend fun settle(service: AccessibilityService, maxMs: Long, unchangedFrom: Long? = null) {
        delay(SETTLE_FIRST_MS)
        var waited = SETTLE_FIRST_MS
        var previous = reader.probe(service).fingerprint
        while (waited < maxMs) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
            val current = reader.probe(service).fingerprint
            val quiet = current == previous
            previous = current
            if (quiet && (unchangedFrom == null || current != unchangedFrom || waited >= SETTLE_UNCHANGED_MS)) return
        }
    }

    private suspend fun stepAsideForAssistant(service: AccessibilityService) {
        if (!assistant.isShowing.value) return
        assistant.dismiss()
        settle(service, SETTLE_BETWEEN_MS)
    }

    private suspend fun leaveOwnApp(service: AccessibilityService) {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        var waited = 0L
        while (waited < LEAVE_APP_WAIT_MS && reader.isOwnAppInFront(service)) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
        }
        settle(service, SETTLE_BETWEEN_MS)
    }

    private fun caption(say: String?, @StringRes automatic: Int, vararg arguments: Any): String = say ?: context.getString(automatic, *arguments)

    private fun directionLabel(direction: SwipeDirection): String = context.getString(
        when (direction) {
            SwipeDirection.UP -> R.string.phone_use_up
            SwipeDirection.DOWN -> R.string.phone_use_down
            SwipeDirection.LEFT -> R.string.phone_use_left
            SwipeDirection.RIGHT -> R.string.phone_use_right
            else -> R.string.phone_use_swipe_any
        },
    )

    private fun keyLabel(key: GlobalKey): String = context.getString(
        when (key) {
            GlobalKey.BACK -> R.string.phone_use_key_back
            GlobalKey.HOME -> R.string.phone_use_key_home
            GlobalKey.RECENTS -> R.string.phone_use_key_recents
            GlobalKey.NOTIFICATIONS -> R.string.phone_use_key_notifications
            GlobalKey.QUICK_SETTINGS -> R.string.phone_use_key_quick_settings
            GlobalKey.LOCK_SCREEN -> R.string.phone_use_key_lock
            GlobalKey.SCREENSHOT -> R.string.phone_use_key_screenshot
        },
    )

    private fun ActionResult.withNote(note: String): ActionResult = when (this) {
        is ActionResult.Done -> ActionResult.Done("$note ${this.note}")
        is ActionResult.Failed -> ActionResult.Failed("$note $reason")
    }

    companion object {
        private const val HOME_FIRST_NOTE = "(The assistant's own app was in front, so I went to the home screen first.)"
        private const val NOTHING_CHANGED = "Nothing changed on the screen."
        private const val STALE_ABORT = "Nothing was done: the front app changed since you last looked, so the element numbers and coordinates you used no longer apply. The current screen is below."
        private const val STALE_LINES = 6
        private const val RECOVERY_ATTEMPTS = 3
        private const val KEYBOARD_HIDE_MS = 300L
        private const val SET_TEXT_ATTEMPTS = 2
        private const val SET_TEXT_SETTLE_MS = 80L
        private const val TYPED_ECHO_CHARS = 60
        private const val MOVED_ABORT = "Nothing was done: the keyboard opened or closed since you last looked, so the coordinates you used moved. The current screen is below."
        private const val KEYBOARD_OPENED = "The keyboard opened since you last looked, so everything moved."
        private const val KEYBOARD_CLOSED = "The keyboard closed since you last looked, so everything moved."
        private const val RECOVERY_WAIT_MS = 350L
        private const val WEB_EMPTY_NOTE = "The web page inside the browser is not exposed to phone control yet, browsers build it lazily. Read the screen again in a moment, or look with phone_screenshot and use tap_at."
        private const val NOTHING_NEW = "Nothing appeared, vanished or changed state, only the layout moved."
        private const val LOOP_HINT = "Hint: the same action has changed nothing three times in a row. Try another element or approach, scroll, or look at the pixels with phone_screenshot."
        private const val CAPTION_LABEL_CHARS = 40
        private const val GESTURE_ATTEMPTS = 2
        private const val GESTURE_RETRY_MS = 150L
        private const val FOCUS_SETTLE_MS = 200L
private const val FOCUS_WAIT_MS = 1_600L
        private const val SETTLE_FIRST_MS = 80L
        private const val SETTLE_POLL_MS = 70L
        private const val SETTLE_UNCHANGED_MS = 450L
        private const val SETTLE_MAX_MS = 700L
        private const val SETTLE_BETWEEN_MS = 500L
        private const val SETTLE_SCROLL_MS = 450L
        private const val MAX_PAGE_CHARS = 40_000
        private const val PAGE_HEADER = "Text of the whole page, including what is above and below the screen, top to bottom, table rows as cells split by | (no element numbers, read the screen to act):"
        private const val PAGE_CUT_NOTE = "(cut here, the page goes on: scroll_to a text near this point and read the screen to see more)"
        private const val NO_PAGE_TEXT = "(no text found, read the screen or take a screenshot)"
        private const val LEAVE_APP_WAIT_MS = 1_500L
        private const val OPEN_APP_WAIT_MS = 3_000L
        private const val LOAD_MAX_MS = 6_000L
        private const val LOAD_QUIET_MS = 500L
        private const val SCROLL_STEP_MS = 420L
        private const val CENTER_TOLERANCE = 0.3f
        private const val MIN_CENTER_REACH = 0.15f
        private const val DRAG_BASE_MS = 300L
        private const val DRAG_PER_POINT_MS = 120L
        private val SUBMIT_LABEL = Regex("""(?i)\b(search|send|go|done|submit|enter|ok)\b|найти|поиск|искать|отправить|готово|перейти|далее""")
    }
}

internal fun PhoneAction.opensScreen(): Boolean = when (this) {
    is PhoneAction.OpenApp, is PhoneAction.OpenLink -> true
    is PhoneAction.Press -> key == GlobalKey.HOME || key == GlobalKey.RECENTS || key == GlobalKey.BACK
    else -> false
}

internal fun PhoneAction.touchesScreen(): Boolean = when (this) {
    is PhoneAction.Press, is PhoneAction.OpenApp, is PhoneAction.OpenLink, is PhoneAction.Wait, is PhoneAction.WaitFor -> false
    else -> true
}

internal fun PhoneAction.mayChangeScreen(): Boolean = when (this) {
    is PhoneAction.Wait, is PhoneAction.WaitFor -> false
    else -> true
}

internal fun PhoneAction.usesCoordinates(): Boolean = when (this) {
    is PhoneAction.TapAt, is PhoneAction.Drag -> true
    is PhoneAction.Swipe -> spec.from != null
    else -> false
}

internal fun PhoneAction.dependsOnLook(): Boolean = usesNumbers() || usesCoordinates()

internal fun PhoneAction.usesNumbers(): Boolean = when (this) {
    is PhoneAction.Tap -> target is Target.Numbered
    is PhoneAction.LongPress -> target is Target.Numbered
    is PhoneAction.DoubleTap -> target is Target.Numbered
    is PhoneAction.Type -> target is Target.Numbered
    is PhoneAction.Scroll -> target is Target.Numbered
    else -> false
}

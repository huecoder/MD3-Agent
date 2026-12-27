package dev.huecoder.md3agent.system.control

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.os.PowerManager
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
) {
    private val repeats = RepeatGuard()

    suspend fun run(host: PhoneHost, request: PhoneRequest, guard: ActionGuard?): PhoneReport {
        session.agentBusy(true)
        try {
            return withQuietKeyboard(host) { runSteps(host, request, guard) }
        } finally {
            session.agentBusy(false)
        }
    }

    private suspend fun <T> withQuietKeyboard(host: PhoneHost, block: suspend () -> T): T {
        if (!host.isOwnScreen && reader.ownInputFocused(host)) return block()
        return host.withQuietKeyboard(reader.keyboardTop(host) != null, block)
    }

    private suspend fun runSteps(host: PhoneHost, request: PhoneRequest, guard: ActionGuard?): PhoneReport {
        val reports = mutableListOf<StepReport>()
        val chat = session.chatId.value
        val seen = reader.shown.takeIf { chat != null && reader.shownChat == chat }
        val beforeScreen = if (request.observe == Observe.NONE) null else reader.snapshot(host)
        val before = beforeScreen?.probe ?: reader.probe(host)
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
            return PhoneReport(listOf(failure), true, withState(host, beforeScreen.describe()), null, request.observe, beforeScreen.isSparse, notice)
        }
        for ((index, step) in request.steps.withIndex()) {
            val result = runStep(host, step, guard)
            reports += StepReport(step.action.title(), result)
            if (result is ActionResult.Failed && request.stopOnError) break
            if (index < request.steps.lastIndex && step.action.mayChangeScreen()) settle(host, SETTLE_BETWEEN_MS)
        }
        if (request.steps.any { it.action.mayChangeScreen() }) settle(host, SETTLE_MAX_MS, before.fingerprint)
        val snapshot = if (request.observe == Observe.NONE) null else reader.snapshot(host)
        snapshot?.let { reader.markShown(it, chat) }
        val after = snapshot?.probe ?: reader.probe(host)
        val changed = after.fingerprint != before.fingerprint
        val hint = LOOP_HINT.takeIf { repeats.record(request.steps.joinToString("|") { it.action.title() }, changed) }
        val observed = snapshot?.let { observation(host, request, it, beforeScreen, changed) }
        return PhoneReport(reports, changed, observed, hint, request.observe, snapshot?.isSparse == true, notice)
    }

    suspend fun read(host: PhoneHost, detailed: Boolean, find: ElementSelector?): ScreenReading {
        if (host.isOwnScreen && host.windows().none { it.root != null }) return ScreenReading(reader.snapshot(host), EMPTY_OWN_SCREEN, isBlank = true)
        val leftOwnApp = reader.isOwnAppInFront(host)
        if (leftOwnApp) leaveOwnApp(host)
        var snapshot = reader.snapshotFresh(host)
        var attempt = 0
        while (snapshot.needsRetry && attempt < RECOVERY_ATTEMPTS) {
            attempt++
            delay(RECOVERY_WAIT_MS)
            snapshot = reader.snapshotFresh(host)
        }
        reader.markShown(snapshot, session.chatId.value)
        val description = withState(host, snapshot.describe(detailed, find) + unreadableNote(host, snapshot) + offScreenNote(host, snapshot, find))
        val notes = notice(session.takeUserNotes(session.chatId.value), null)
        return ScreenReading(snapshot, listOfNotNull(HOME_FIRST_NOTE.takeIf { leftOwnApp }, notes, description).joinToString("\n"))
    }

    suspend fun page(host: PhoneHost): String {
        val leftOwnApp = reader.isOwnAppInFront(host)
        if (leftOwnApp) leaveOwnApp(host)
        val snapshot = reader.snapshotFresh(host)
        val text = ScreenTree.pageText(host.fullRoot(reader.frontRoot(host)))
        val shown = if (text.length > MAX_PAGE_CHARS) text.take(MAX_PAGE_CHARS) + "\n$PAGE_CUT_NOTE" else text
        val body = shown.ifEmpty { NO_PAGE_TEXT }
        return listOfNotNull(HOME_FIRST_NOTE.takeIf { leftOwnApp }, "App: ${snapshot.appName}\n$PAGE_HEADER\n$body").joinToString("\n")
    }

    private fun observation(host: PhoneHost, request: PhoneRequest, snapshot: ScreenSnapshot, before: ScreenSnapshot?, changed: Boolean): String {
        val moved = movedNote(before, snapshot) + (PageChanges.note(before, snapshot)?.let { "$it\n" }.orEmpty())
        if (request.observe == Observe.SCREEN) return withState(host, moved + snapshot.describe())
        val changes = ScreenChanges.between(before?.elements.orEmpty(), snapshot.elements)
        val navigated = before?.packageName != snapshot.packageName ||
            request.steps.any { it.action.opensScreen() } ||
            changes.replacesScreen(before?.elements?.size ?: 0, snapshot.elements.size)
        if (navigated) return withState(host, moved + snapshot.describe())
        val summary = moved + "App: ${snapshot.appName}\n" + when {
            !changes.isEmpty -> changes.describe()
            changed -> NOTHING_NEW
            else -> NOTHING_CHANGED
        }
        return withState(host, summary)
    }

    private fun offScreenNote(host: PhoneHost, snapshot: ScreenSnapshot, find: ElementSelector?): String {
        val text = find?.text ?: return ""
        if (ElementPicker.pick(find, snapshot.elements) !is Pick.Missing) return ""
        val hidden = ScreenTree.findAnywhere(host.fullRoot(reader.frontRoot(host)), text).count { !it.isVisible }
        return if (hidden > 0) "\n$hidden more match \"$text\" above or below the screen: scroll_to this text to bring one into view." else ""
    }

    private fun unreadableNote(host: PhoneHost, snapshot: ScreenSnapshot): String = when {
        snapshot.elements.isEmpty() -> "\nWindows: ${reader.windowsSummary(host)}"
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

    private fun withState(host: PhoneHost, text: String): String = reader.state(host)?.let { "$text\n$it" } ?: text

    private suspend fun runStep(host: PhoneHost, step: PhoneStep, guard: ActionGuard?): ActionResult {
        val action = step.action
        val say = step.say
        if (action.mayChangeScreen()) stepAsideForAssistant(host)
        val leftOwnApp = action.touchesScreen() && reader.isOwnAppInFront(host)
        if (leftOwnApp) {
            leaveOwnApp(host)
            if (action.usesNumbers()) return ActionResult.Failed("The assistant's own app was in front, so I went to the home screen. Read the screen again before using element numbers.")
        }
        if (guard != null && action.pressesInPlace()) {
            val front = reader.frontRoot(host)?.packageName
            if (front != null) guard.refusal(front, subjectOf(action))?.let { return ActionResult.Failed(it) }
        }
        val result = perform(host, action, say)
        return if (leftOwnApp) result.withNote(HOME_FIRST_NOTE) else result
    }

    private fun subjectOf(action: PhoneAction): String {
        val target = when (action) {
            is PhoneAction.Tap -> action.target
            is PhoneAction.LongPress -> action.target
            is PhoneAction.DoubleTap -> action.target
            is PhoneAction.Type -> action.target
            else -> null
        }
        return when (target) {
            is Target.Numbered -> reader.shown?.elements?.getOrNull(target.number - 1)?.let(::label)
            is Target.Selected -> target.selector.text
            null -> null
        } ?: action.title()
    }

    private suspend fun showUser(host: PhoneHost): ActionResult {
        val problem = host.showUser()
        return if (problem == null) ActionResult.Done("The app is on the user's screen now, your background screen no longer has it") else ActionResult.Failed(problem)
    }

    private suspend fun perform(host: PhoneHost, action: PhoneAction, say: String?): ActionResult {
        return when (action) {
            is PhoneAction.Tap -> tap(host, action.target, say, Press.TAP)
            is PhoneAction.LongPress -> tap(host, action.target, say, Press.LONG)
            is PhoneAction.DoubleTap -> tap(host, action.target, say, Press.DOUBLE)
            is PhoneAction.TapAt -> tapPoint(host, action.x, action.y, say)
            is PhoneAction.Type -> type(host, action, say)
            is PhoneAction.Scroll -> scroll(host, action, say)
            is PhoneAction.ScrollTo -> scrollTo(host, action, say)
            is PhoneAction.Swipe -> swipe(host, action.spec, say)
            is PhoneAction.Drag -> drag(host, action, say)
            is PhoneAction.Press -> press(host, action.key, say)
            is PhoneAction.OpenApp -> openApp(host, action.name, say)
            is PhoneAction.OpenLink -> openLink(host, action.url, say)
            PhoneAction.ShowUser -> showUser(host)
            is PhoneAction.Wait -> pause(action.millis, say)
            is PhoneAction.WaitFor -> waitFor(host, action, say)
        }
    }

    private enum class Press { TAP, LONG, DOUBLE }

    private sealed interface Located {
        class Ready(val element: ScreenElement, val node: UiNode?, val box: ScreenBox) : Located
        class Problem(val message: String) : Located
    }

    private fun locate(host: PhoneHost, target: Target): Located = when (target) {
        is Target.Numbered -> {
            val snapshot = reader.shown
            val element = snapshot?.elements?.getOrNull(target.number - 1)
            when {
                snapshot == null -> Located.Problem("Read the screen first with phone_screen")
                element == null -> Located.Problem("No element [${target.number}] on the last screen, read it again")
                else -> shownElement(host, snapshot, element)
            }
        }
        is Target.Selected -> {
            val snapshot = reader.snapshot(host)
            when (val pick = ElementPicker.pick(target.selector, snapshot.elements)) {
                is Pick.Found -> ready(host, snapshot, pick.element)
                is Pick.Ambiguous -> Located.Problem(ambiguity(target.selector, pick.candidates))
                is Pick.Missing -> Located.Problem(missing(target.selector, pick.matches, snapshot))
            }
        }
    }

    private fun shownElement(host: PhoneHost, snapshot: ScreenSnapshot, element: ScreenElement): Located {
        val node = snapshot.nodes[element.number]
        if (node == null || (node.refresh() && (element.label.isEmpty() || ScreenTree.labelOf(node) == element.label))) return ready(host, snapshot, element)
        val fresh = reader.snapshot(host)
        val moved = ElementPicker.relocate(element, fresh.elements)
            ?: return Located.Problem("Element [${element.number}] ${label(element)} is gone, the screen changed since you read it. Read the screen again.")
        return ready(host, fresh, moved)
    }

    private fun ready(host: PhoneHost, snapshot: ScreenSnapshot, element: ScreenElement): Located.Ready {
        val node = snapshot.nodes[element.number]
        val screen = reader.screenSize(host)
        val fresh = node?.refresh() == true
        val live = if (fresh) node.bounds.takeUnless { it.isEmpty }?.let(ScreenBox::of) else null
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

    private suspend fun tap(host: PhoneHost, target: Target, say: String?, kind: Press): ActionResult {
        val located = locate(host, target)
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
            if (pressElement(host, located, kind)) ActionResult.Done("$verb ${name(located.element)}")
            else ActionResult.Failed("The $noun on ${name(located.element)} did not go through, the system cancelled the gesture")
        }
        return if (kind == Press.DOUBLE) session.doubleClick(x, y, caption, perform) else session.click(x, y, caption, perform)
    }

    private suspend fun tapPoint(host: PhoneHost, x: Int, y: Int, say: String?): ActionResult =
        session.click(x, y, caption(say, R.string.phone_use_tap_point)) {
            if (retrying { host.tap(x, y) } || host.injector.tap(x, y)) ActionResult.Done("Tapped at $x,$y") else ActionResult.Failed("The system cancelled the gesture")
        }

    private suspend fun pressElement(host: PhoneHost, target: Located.Ready, kind: Press): Boolean {
        val x = target.box.centerX
        val y = target.box.centerY
        val gesture: suspend () -> Boolean = when (kind) {
            Press.TAP -> { { host.tap(x, y) } }
            Press.LONG -> { { host.longPress(x, y) } }
            Press.DOUBLE -> { { host.doubleTap(x, y) } }
        }
        if (retrying(gesture)) return true
        val semantic = target.node?.let(::clickableAncestor)
        val viaNode = when (kind) {
            Press.TAP -> semantic?.perform(AccessibilityNodeInfo.ACTION_CLICK)
            Press.LONG -> semantic?.perform(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            Press.DOUBLE -> semantic?.let { it.perform(AccessibilityNodeInfo.ACTION_CLICK) && it.perform(AccessibilityNodeInfo.ACTION_CLICK) }
        }
        if (viaNode == true) return true
        return when (kind) {
            Press.TAP -> host.injector.tap(x, y)
            Press.LONG -> host.injector.longPress(x, y, PhoneGestures.LONG_PRESS_MS)
            Press.DOUBLE -> host.injector.tap(x, y) && host.injector.tap(x, y)
        }
    }

    private suspend fun retrying(gesture: suspend () -> Boolean): Boolean {
        repeat(GESTURE_ATTEMPTS) { attempt ->
            if (gesture()) return true
            if (attempt < GESTURE_ATTEMPTS - 1) delay(GESTURE_RETRY_MS)
        }
        return false
    }

    private fun clickableAncestor(node: UiNode): UiNode? =
        generateSequence(node) { it.parent }.firstOrNull { it.isClickable || it.isLongClickable }

    private suspend fun type(host: PhoneHost, action: PhoneAction.Type, say: String?): ActionResult {
        val caption = caption(say, R.string.phone_use_type, action.text.take(CAPTION_LABEL_CHARS))
        val field = action.target?.let { target ->
            val located = locate(host, target)
            if (located !is Located.Ready) return ActionResult.Failed((located as Located.Problem).message)
            located
        }
        var input = reader.frontRoot(host)?.inputFocus()
        if (field != null && !isSameField(input, field)) {
            field.node?.perform(AccessibilityNodeInfo.ACTION_FOCUS)
            input = reader.frontRoot(host)?.inputFocus()
            if (!isSameField(input, field)) {
                session.click(field.box.centerX, field.box.centerY, caption) { pressElement(host, field, Press.TAP) }
                input = awaitEditableFocus(host) ?: field.node
            }
        }
        val editable = input ?: return ActionResult.Failed("No input field is focused, tap one first or pass its element number or target")
        if (!editable.isEditable) return ActionResult.Failed("That element is not a text field")
        val bounds = editable.bounds
        if (field == null) session.aim(bounds.centerX(), bounds.centerY(), caption)
        val reads = setText(editable, action.text) ?: return ActionResult.Failed("The field refused the text")
        val typed = if (editable.isPassword || reads == action.text) "Typed the text" else "Typed the text, but the field now reads \"${reads.take(TYPED_ECHO_CHARS)}\""
        if (!action.submit) return ActionResult.Done(typed)
        return ActionResult.Done("$typed and " + submit(host, editable, ScreenBox.of(bounds), caption))
    }

    private suspend fun awaitEditableFocus(host: PhoneHost): UiNode? {
        var waited = 0L
        while (true) {
            delay(FOCUS_SETTLE_MS)
            waited += FOCUS_SETTLE_MS
            val focused = reader.frontRoot(host)?.inputFocus()
            if (focused?.isEditable == true || waited >= FOCUS_WAIT_MS) return focused
        }
    }

    private suspend fun setText(field: UiNode, text: String): String? {
        var accepted = false
        repeat(SET_TEXT_ATTEMPTS) {
            if (field.perform(AccessibilityNodeInfo.ACTION_SET_TEXT, text)) accepted = true
            delay(SET_TEXT_SETTLE_MS)
            if (accepted) {
                field.refresh()
                val now = field.text.orEmpty()
                if (field.isPassword || now == text) return now
            }
        }
        return if (accepted) field.text.orEmpty() else null
    }

    private fun isSameField(focused: UiNode?, field: Located.Ready): Boolean {
        if (focused == null) return false
        if (field.node != null && focused == field.node) return true
        val bounds = focused.bounds
        return ScreenBox.of(bounds).intersects(field.box) && bounds.contains(field.box.centerX, field.box.centerY)
    }

    private suspend fun submit(host: PhoneHost, field: UiNode, box: ScreenBox, caption: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && field.perform(AccessibilityAction.ACTION_IME_ENTER.id)) return "pressed enter"
        if (host.injector.enter()) return "pressed enter through the system shell"
        val snapshot = reader.snapshot(host)
        val button = submitButton(snapshot, box)
        if (button != null) {
            val located = ready(host, snapshot, button)
            val tapped = session.click(located.box.centerX, located.box.centerY, caption) { pressElement(host, located, Press.TAP) }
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

    private suspend fun scroll(host: PhoneHost, action: PhoneAction.Scroll, say: String?): ActionResult {
        val container = when (val target = action.target) {
            null -> reader.snapshot(host).let { snapshot -> snapshot.elements.filter { it.scrollable }.maxByOrNull { it.bounds.width * it.bounds.height }?.let { ready(host, snapshot, it) } }
            else -> locate(host, target).let { located ->
                if (located !is Located.Ready) return ActionResult.Failed((located as Located.Problem).message)
                located
            }
        }
        val caption = caption(say, R.string.phone_use_scroll, directionLabel(action.direction))
        val screen = reader.screenSize(host)
        val box = container?.box ?: ScreenBox(0, 0, screen.x, screen.y)
        session.aim(box.centerX, box.centerY, caption)
        val web = container?.node?.let(ScreenTree::insideWeb) == true
        if (web) {
            val plan = SwipePlanner.inside(box, action.direction.opposite, durationMs = SCROLL_STEP_MS)
            val done = session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
                host.swipeAndHold(plan.from, plan.to, plan.durationMs) || swipeWithFallbacks(host, plan)
            }
            if (!done) return ActionResult.Failed("The system cancelled the gesture")
            settle(host, SETTLE_SCROLL_MS)
            return ActionResult.Done(scrolled(action.direction))
        }
        if (container?.node?.let { scrollNode(it, action.direction) } == true) return ActionResult.Done(scrolled(action.direction))
        val plan = SwipePlanner.inside(box, action.direction.opposite)
        return session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
            if (swipeWithFallbacks(host, plan)) ActionResult.Done("${scrolled(action.direction)}, done with a swipe") else ActionResult.Failed("The system cancelled the gesture")
        }
    }

    private fun scrollNode(node: UiNode, direction: SwipeDirection): Boolean {
        val (exact, fallback) = when (direction) {
            SwipeDirection.UP -> AccessibilityAction.ACTION_SCROLL_UP to AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            SwipeDirection.DOWN -> AccessibilityAction.ACTION_SCROLL_DOWN to AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            SwipeDirection.LEFT -> AccessibilityAction.ACTION_SCROLL_LEFT to AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            SwipeDirection.RIGHT -> AccessibilityAction.ACTION_SCROLL_RIGHT to AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else -> return false
        }
        return node.perform(exact.id) || node.perform(fallback)
    }

    private suspend fun scrollTo(host: PhoneHost, action: PhoneAction.ScrollTo, say: String?): ActionResult {
        val caption = caption(say, R.string.phone_use_scroll_to, action.selector.text ?: action.selector.describe())
        session.say(caption)
        val directions = action.direction?.let { listOf(it) } ?: listOf(SwipeDirection.DOWN, SwipeDirection.UP)
        val screen = reader.screenSize(host)
        var container = ScreenBox(0, 0, screen.x, screen.y)
        val search = ScrollSearch(
            isVisible = {
                var snapshot = reader.snapshot(host)
                container = snapshot.elements.filter { it.scrollable }.maxByOrNull { it.bounds.width * it.bounds.height }?.bounds ?: container
                var pick = ElementPicker.pick(action.selector, snapshot.elements)
                val revealing = when (pick) {
                    is Pick.Missing -> showOffScreen(host, action.selector)
                    is Pick.Found -> pick.element.partial && revealed(snapshot, pick.element)
                    is Pick.Ambiguous -> false
                }
                if (revealing) {
                    settle(host, SETTLE_SCROLL_MS)
                    snapshot = reader.snapshot(host)
                    pick = ElementPicker.pick(action.selector, snapshot.elements)
                }
                pick is Pick.Ambiguous || (pick is Pick.Found && !pick.element.partial)
            },
            fingerprint = { reader.probe(host).fingerprint },
            scrollOnce = { direction ->
                val plan = SwipePlanner.inside(container, direction.opposite, durationMs = SCROLL_STEP_MS)
                val done = session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
                    host.swipeAndHold(plan.from, plan.to, plan.durationMs) || swipeWithFallbacks(host, plan)
                }
                if (done) settle(host, SETTLE_SCROLL_MS)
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
        val snapshot = reader.snapshot(host)
        return when (val pick = ElementPicker.pick(action.selector, snapshot.elements)) {
            is Pick.Ambiguous -> ActionResult.Failed(ambiguity(action.selector, pick.candidates))
            is Pick.Missing -> ActionResult.Failed("$described scrolled out of view again, try once more")
            is Pick.Found -> {
                centerOnScreen(host, container, pick.element)
                val final = reader.snapshot(host).let { ElementPicker.pick(action.selector, it.elements) as? Pick.Found }?.element ?: pick.element
                ActionResult.Done("Found ${name(final)} after ${outcome.swipes} swipes, it is at ${final.bounds.centerX},${final.bounds.centerY}")
            }
        }
    }

    private fun revealed(snapshot: ScreenSnapshot, element: ScreenElement): Boolean {
        val node = snapshot.nodes[element.number] ?: return false
        return node.perform(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
    }

    private fun showOffScreen(host: PhoneHost, selector: ElementSelector): Boolean {
        val text = selector.text ?: return false
        val node = ScreenTree.findAnywhere(host.fullRoot(reader.frontRoot(host)), text).firstOrNull { !it.isVisible } ?: return false
        return node.perform(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
    }

    private suspend fun centerOnScreen(host: PhoneHost, container: ScreenBox, element: ScreenElement) {
        val offset = element.bounds.centerY - container.centerY
        if (kotlin.math.abs(offset) < container.height * CENTER_TOLERANCE) return
        val finger = if (offset > 0) SwipeDirection.UP else SwipeDirection.DOWN
        val reach = (kotlin.math.abs(offset).toFloat() * 2f / container.height).coerceIn(MIN_CENTER_REACH, SwipePlanner.CONTAINER_REACH)
        val plan = SwipePlanner.inside(container, finger, reach, SCROLL_STEP_MS)
        session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, null) {
            host.swipeAndHold(plan.from, plan.to, plan.durationMs)
        }
        settle(host, SETTLE_SCROLL_MS)
    }

    private suspend fun swipe(host: PhoneHost, spec: SwipeSpec, say: String?): ActionResult {
        val screen = reader.screenSize(host)
        val plan = SwipePlanner.plan(spec, screen.x, screen.y)
        val label = spec.direction?.takeUnless { it.isDiagonal }?.let { directionLabel(it) }
        val caption = if (label != null) caption(say, R.string.phone_use_swipe, label) else caption(say, R.string.phone_use_swipe_any)
        return session.dragging(plan.from.x, plan.from.y, plan.to.x, plan.to.y, plan.durationMs, caption) {
            if (swipeWithFallbacks(host, plan)) ActionResult.Done(swiped(plan)) else ActionResult.Failed("The system cancelled the swipe gesture")
        }
    }

    private fun scrolled(direction: SwipeDirection) = "Scrolled ${direction.key}, a list under it now shows ${direction.revealed}"

    private fun swiped(plan: SwipePlan) =
        "Swiped ${plan.finger.key} from ${plan.from.x},${plan.from.y} to ${plan.to.x},${plan.to.y}: the finger moved ${plan.finger.key}, so a list under it now shows ${plan.finger.opposite.revealed}"

    private suspend fun swipeWithFallbacks(host: PhoneHost, plan: SwipePlan): Boolean =
        retrying { host.swipe(plan.from, plan.to, plan.durationMs) } || host.injector.swipe(plan.from, plan.to, plan.durationMs)

    private suspend fun drag(host: PhoneHost, action: PhoneAction.Drag, say: String?): ActionResult {
        val screen = reader.screenSize(host)
        val points = action.path.map { ScreenPoint(it.x.coerceIn(0, screen.x - 1), it.y.coerceIn(0, screen.y - 1)) }
        val duration = action.durationMs ?: (DRAG_BASE_MS + DRAG_PER_POINT_MS * points.size)
        val first = points.first()
        val last = points.last()
        return session.dragging(first.x, first.y, last.x, last.y, duration, caption(say, R.string.phone_use_drag)) {
            if (retrying { host.drag(points, duration) }) ActionResult.Done("Dragged through ${points.size} points") else ActionResult.Failed("The system cancelled the drag gesture")
        }
    }

    private suspend fun press(host: PhoneHost, key: GlobalKey, say: String?): ActionResult {
        session.say(caption(say, R.string.phone_use_press, keyLabel(key)))
        val problem = host.press(key)
        return if (problem == null) ActionResult.Done("Pressed ${key.key}") else ActionResult.Failed(problem)
    }

    private suspend fun openApp(host: PhoneHost, name: String, say: String?): ActionResult {
        val apps = InstalledApps.list(context.packageManager)
        val app = InstalledApps.best(apps, name)
            ?: return ActionResult.Failed("No installed app matches \"$name\". Installed apps: ${InstalledApps.names(apps)}")
        val match = matchNote(apps, name, app)
        if (reader.frontRoot(host)?.packageName == app.packageName) {
            return ActionResult.Done("${app.label} is already in front, nothing to open")
        }
        val heldBy = host.holderOf(app.packageName)
        obstacle(host, app.packageName, app.label, heldBy)?.let { return ActionResult.Failed(it) }
        session.say(caption(say, R.string.phone_use_open, app.label))
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(if (host.isOwnScreen) AppCopies.flags(app.launchMode) else Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val started = runCatching { if (!host.returnTo(app.packageName)) host.start(intent) }
        if (started.isFailure) return ActionResult.Failed("Could not open ${app.label}: ${started.exceptionOrNull()?.message}")
        val arrived = waiter(host).await(WaitCondition.AppInFront(app.packageName), OPEN_APP_WAIT_MS)
        val loaded = arrived.met && awaitLoaded(host)
        if (!arrived.met && host.isOwnScreen) return ActionResult.Failed(notOpenedNote(host, app.packageName, app.label, heldBy))
        return ActionResult.Done(
            when {
                loaded -> "Opened ${app.label}$match"
                arrived.met -> "Opened ${app.label}$match, but it is still loading, read the screen again or wait_for what you need"
                else -> "Started ${app.label}$match, it may still be loading"
            },
        )
    }

    private fun obstacle(host: PhoneHost, packageName: String, label: String, heldBy: AppHolder?): String? {
        if (!host.isOwnScreen) return null
        if (AppCopies.isPaused(context.packageManager, packageName)) {
            return "Not opened: the phone has paused $label (power saving or a limit), its window would only say so. Do not try to unpause it, tell the user to allow $label or to turn power saving off."
        }
        if (heldBy == null || AppCopies.canRunTwice(context.packageManager, packageName)) return null
        val owner = if (heldBy == AppHolder.USER) "the user has $label open right now" else "another agent is working in $label"
        return "Not opened: $owner, and this app can only be open once. Use another app or a web page, or say that $label is in use."
    }

    private suspend fun notOpenedNote(host: PhoneHost, packageName: String, label: String, heldBefore: AppHolder?): String {
        if (heldBefore != AppHolder.USER && host.holderOf(packageName) == AppHolder.USER) {
            return "$label does not support a separate screen, the system opened it on the user's screen instead. Do not try again and do not use it, say so in your answer."
        }
        val saving = context.getSystemService(PowerManager::class.java).isPowerSaveMode
        val front = reader.snapshot(host).takeIf { it.elements.isNotEmpty() }
        return listOfNotNull(
            front?.let { "$label did not open, your screen shows this instead: read it, a system message there may say why." } ?: "$label did not open, your screen is still empty.",
            "Power saving is on, on some phones it pauses apps. Tell the user to turn it off or to allow this app.".takeIf { saving },
            "Do not start it with a shell command, that would open it on the user's screen.",
        ).joinToString(" ")
    }

    private fun matchNote(apps: List<LaunchableApp>, name: String, app: LaunchableApp): String {
        if (InstalledApps.isExact(app, name)) return ""
        val others = InstalledApps.alternatives(apps, name, app)
        val also = if (others.isEmpty()) "" else ", other matches: ${others.joinToString { it.label }}"
        return " (closest match for \"$name\"$also)"
    }

    private class LinkOpen(val intent: Intent, val subject: String)

    private suspend fun openLink(host: PhoneHost, url: String, say: String?): ActionResult {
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
                val apps = InstalledApps.list(context.packageManager)
                val app = InstalledApps.best(apps, target.app)
                    ?: return ActionResult.Failed("No installed app matches \"${target.app}\". Installed apps: ${InstalledApps.names(apps)}")
                LinkOpen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)), "${app.label} info")
            }
        }
        val activity = if (host.isOwnScreen) AppCopies.activityFor(context.packageManager, opening.intent) else null
        val handler = activity?.packageName?.takeIf { it != ANDROID_PACKAGE }
        val heldBy = handler?.let { host.holderOf(it) }
        if (handler != null) obstacle(host, handler, appName(handler), heldBy)?.let { return ActionResult.Failed(it) }
        opening.intent.addFlags(if (host.isOwnScreen) AppCopies.flags(activity?.launchMode ?: 0) else Intent.FLAG_ACTIVITY_NEW_TASK)
        session.say(caption(say, R.string.phone_use_open, opening.subject))
        val baseline = reader.probe(host).fingerprint
        val started = runCatching { host.start(opening.intent) }
        started.exceptionOrNull()?.let { error ->
            val reason = if (error is ActivityNotFoundException) "nothing on this phone can open it" else error.message.orEmpty()
            return ActionResult.Failed("Could not open ${opening.subject}: $reason")
        }
        val moved = awaitMoved(host, baseline)
        if (!moved && host.isOwnScreen && handler != null && reader.frontRoot(host)?.packageName != handler) {
            return ActionResult.Failed(notOpenedNote(host, handler, appName(handler), heldBy))
        }
        val loaded = moved && awaitLoaded(host)
        return ActionResult.Done(
            when {
                loaded -> "Opened ${opening.subject}"
                moved -> "Opened ${opening.subject}, but it is still loading, read the screen again or wait_for what you need"
                else -> "Started ${opening.subject}, the screen has not changed yet, it may still be loading"
            },
        )
    }

    private fun appName(packageName: String): String = runCatching {
        context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
    }.getOrDefault(packageName)

    private suspend fun awaitMoved(host: PhoneHost, from: Long): Boolean {
        var waited = 0L
        while (waited < OPEN_APP_WAIT_MS) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
            if (reader.probe(host).fingerprint != from) return true
        }
        return false
    }

    private suspend fun awaitLoaded(host: PhoneHost): Boolean {
        var waited = 0L
        var quietFor = 0L
        var previous = reader.probe(host)
        while (waited < LOAD_MAX_MS) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
            val current = reader.probe(host)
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

    suspend fun awaitCondition(host: PhoneHost, condition: WaitCondition, timeoutMs: Long): WaitOutcome =
        waiter(host).await(resolved(host, condition), timeoutMs)

    private fun resolved(host: PhoneHost, condition: WaitCondition): WaitCondition = when (condition) {
        is WaitCondition.AppInFront -> WaitCondition.AppInFront(InstalledApps.find(context.packageManager, condition.packageName)?.packageName ?: condition.packageName)
        else -> condition
    }

    private suspend fun waitFor(host: PhoneHost, action: PhoneAction.WaitFor, say: String?): ActionResult {
        val condition = resolved(host, action.condition)
        session.say(caption(say, R.string.phone_use_wait_for, waitSubject(condition)))
        session.waiting(true)
        try {
            val outcome = waiter(host).await(condition, action.timeoutMs)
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

    private fun waiter(host: PhoneHost) = Waiter(probe = { reader.probe(host) }, clock = SystemClock::elapsedRealtime)

    private suspend fun settle(host: PhoneHost, maxMs: Long, unchangedFrom: Long? = null) {
        delay(SETTLE_FIRST_MS)
        var waited = SETTLE_FIRST_MS
        var previous = reader.probe(host).fingerprint
        while (waited < maxMs) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
            val current = reader.probe(host).fingerprint
            val quiet = current == previous
            previous = current
            if (quiet && (unchangedFrom == null || current != unchangedFrom || waited >= SETTLE_UNCHANGED_MS)) return
        }
    }

    private suspend fun stepAsideForAssistant(host: PhoneHost) {
        if (host.isOwnScreen || !assistant.isShowing.value) return
        assistant.dismiss()
        settle(host, SETTLE_BETWEEN_MS)
    }

    private suspend fun leaveOwnApp(host: PhoneHost) {
        host.press(GlobalKey.HOME)
        var waited = 0L
        while (waited < LEAVE_APP_WAIT_MS && reader.isOwnAppInFront(host)) {
            delay(SETTLE_POLL_MS)
            waited += SETTLE_POLL_MS
        }
        settle(host, SETTLE_BETWEEN_MS)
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
        private const val ANDROID_PACKAGE = "android"
        private const val EMPTY_OWN_SCREEN = "Your own screen is empty. Open an app or a link on it with open_app or open_link."
        private const val NOTHING_CHANGED = "Nothing changed on the screen."
        private const val STALE_ABORT = "Nothing was done: the front app changed since you last looked, so the element numbers and coordinates you used no longer apply. The current screen is below."
        private const val STALE_LINES = 6
        private const val RECOVERY_ATTEMPTS = 3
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
    is PhoneAction.Press, is PhoneAction.OpenApp, is PhoneAction.OpenLink, PhoneAction.ShowUser, is PhoneAction.Wait, is PhoneAction.WaitFor -> false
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

internal fun PhoneAction.pressesInPlace(): Boolean = when (this) {
    is PhoneAction.Tap, is PhoneAction.LongPress, is PhoneAction.DoubleTap, is PhoneAction.TapAt, is PhoneAction.Type, is PhoneAction.Swipe, is PhoneAction.Drag -> true
    else -> false
}

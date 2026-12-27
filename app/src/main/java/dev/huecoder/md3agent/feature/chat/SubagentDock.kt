package dev.huecoder.md3agent.feature.chat

import dev.huecoder.md3agent.system.control.OwnScreen
import dev.huecoder.md3agent.feature.phoneuse.ScreenThumb
import dev.huecoder.md3agent.feature.phoneuse.AppIcon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.clip
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Stop_circle
import com.composables.icons.materialsymbols.roundedfilled.Stop
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.components.SubagentAvatar
import dev.huecoder.md3agent.ui.haptics.clickHaptics
import dev.huecoder.md3agent.ui.text.asString
import dev.huecoder.md3agent.ui.theme.LayoutMotion

class SubagentActions(
    val onOpen: (String) -> Unit,
    val onStop: (String) -> Unit,
    val onStopAll: () -> Unit,
    val screens: Map<String, OwnScreen> = emptyMap(),
    val lastFrames: Map<String, Bitmap> = emptyMap(),
    val onShowScreen: (String?) -> Unit = {},
) {
    fun hasScreen(id: String): Boolean = id in screens || id in lastFrames
}

@Composable
fun FloatingSubagents(subagents: List<SubagentUi>, expanded: Boolean, onExpand: () -> Unit, actions: SubagentActions, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(subagents) }
    if (subagents.isNotEmpty() && shown != subagents) shown = subagents
    AnimatedVisibility(
        visible = subagents.isNotEmpty(),
        enter = scaleIn(POP_SPEC, initialScale = POP_FROM, transformOrigin = PILL_ORIGIN) + fadeIn(),
        exit = scaleOut(targetScale = POP_FROM, transformOrigin = PILL_ORIGIN) + fadeOut(),
        modifier = modifier,
    ) { SubagentDock(shown, expanded, onExpand, actions) }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SubagentDock(
    subagents: List<SubagentUi>,
    expanded: Boolean,
    onExpand: () -> Unit,
    actions: SubagentActions,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val needsUser = subagents.any { it.state == SubagentState.NEEDS_INPUT }
    val container by animateColorAsState(if (needsUser && !expanded) colors.tertiaryContainer else colors.surfaceContainerHigh, label = "subagent-dock")
    val corner by animateDpAsState(if (expanded) PANEL_CORNER else PILL_HEIGHT / 2, LayoutMotion.settle(), label = "subagent-corner")
    val label = pluralStringResource(R.plurals.subagents_count, subagents.size, subagents.size)
    SharedTransitionLayout(modifier.clickHaptics()) {
        Surface(
            shape = RoundedCornerShape(corner),
            color = container,
            modifier = if (expanded) {
                Modifier
            } else {
                Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = label, role = Role.Button, onClick = onExpand)
            },
        ) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = { fadeIn(LayoutMotion.settle()) togetherWith fadeOut(LayoutMotion.settle()) using SizeTransform(clip = false) { _, _ -> LayoutMotion.settle() } },
                contentAlignment = Alignment.TopStart,
                label = "subagent-dock-content",
            ) { open ->
                if (open) DockPanel(subagents, actions, this) else DockPill(subagents, container, this)
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.DockPill(subagents: List<SubagentUi>, container: Color, visibility: AnimatedVisibilityScope) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.height(PILL_HEIGHT).padding(start = 4.dp, end = 12.dp),
    ) {
        OrbStack(subagents.take(MAX_PILL_ORBS), PILL_ORB, container) { id -> Modifier.sharedElement(rememberSharedContentState(id), visibility) }
        Text(subagents.countText(), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
internal fun List<SubagentUi>.countText(): String {
    val finished = count { !it.isLive }
    return when {
        any { it.state == SubagentState.NEEDS_INPUT } -> stringResource(R.string.subagents_need_help)
        size == 1 -> stringResource(if (finished == 0) R.string.subagents_working else R.string.chat_tool_status_done)
        finished == size -> stringResource(R.string.subagents_all_done, size)
        else -> "$finished / $size"
    }
}

@Composable
internal fun OrbStack(subagents: List<SubagentUi>, size: Dp, ring: Color, orbModifier: @Composable (String) -> Modifier = { Modifier }) {
    Row(horizontalArrangement = Arrangement.spacedBy(-size * ORB_OVERLAP)) {
        subagents.forEachIndexed { index, subagent ->
            key(subagent.id) {
                SubagentAvatar(subagent.mood, orbModifier(subagent.id).zIndex(-index.toFloat()), size, subagent.tint, ring = ring)
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.DockPanel(subagents: List<SubagentUi>, actions: SubagentActions, visibility: AnimatedVisibilityScope) {
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(PANEL_HEADER).padding(start = 18.dp, end = 8.dp)) {
            Text(
                "${stringResource(R.string.subagents_title)} · ${subagents.count { !it.isLive }} / ${subagents.size}",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (subagents.any { actions.hasScreen(it.id) }) {
                TextButton(onClick = { actions.onShowScreen(null) }) { Text(stringResource(R.string.own_screens_all)) }
            }
            if (subagents.any { it.isLive }) {
                IconButton(onClick = actions.onStopAll) { Icon(MaterialSymbols.Rounded.Stop_circle, contentDescription = stringResource(R.string.subagents_stop_all)) }
            }
        }
        Column(Modifier.heightIn(max = PANEL_LIST_MAX).verticalScroll(rememberScrollState())) {
            subagents.urgencyFirst().forEach { subagent ->
                key(subagent.id) {
                    SubagentLine(subagent, actions, Modifier.sharedElement(rememberSharedContentState(subagent.id), visibility))
                }
            }
        }
    }
}

@Composable
private fun SubagentLine(subagent: SubagentUi, actions: SubagentActions, orbModifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(LINE_HEIGHT)
            .clickable(role = Role.Button) { actions.onOpen(subagent.id) }
            .padding(start = 16.dp, end = 12.dp),
    ) {
        SubagentAvatar(subagent.mood, orbModifier, LINE_ORB, subagent.tint)
        Column(Modifier.weight(1f)) {
            Text(subagent.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                actions.screens[subagent.id]?.let { screen ->
                    val app by screen.app.collectAsStateWithLifecycle()
                    app?.let { AppIcon(it, STATUS_ICON) }
                }
                Text(
                    subagent.statusText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (subagent.state == SubagentState.NEEDS_INPUT) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (subagent.isLive) {
            IconButton(onClick = { actions.onStop(subagent.id) }) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(STOP_SIZE)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(MaterialSymbols.RoundedFilled.Stop, contentDescription = stringResource(R.string.chat_stop), modifier = Modifier.size(STOP_ICON))
                    }
                }
            }
        }
        if (actions.hasScreen(subagent.id)) {
            val label = stringResource(R.string.own_screen_title)
            ScreenThumb(
                actions.screens[subagent.id],
                actions.lastFrames[subagent.id],
                isLive = subagent.isLive,
                modifier = Modifier.size(THUMB_WIDTH, THUMB_HEIGHT).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = label, role = Role.Button) { actions.onShowScreen(subagent.id) },
            )
        }
    }
}

@Composable
internal fun SubagentUi.statusText(): String = when (state) {
    SubagentState.QUEUED -> stringResource(R.string.subagents_queued)
    SubagentState.WORKING -> step?.asString() ?: stringResource(R.string.chat_thinking)
    SubagentState.NEEDS_INPUT -> stringResource(R.string.chat_tool_status_awaiting)
    SubagentState.DONE -> listOfNotNull(stringResource(R.string.chat_tool_status_done), durationMs?.let(ReplyMetaFormat::duration)?.asString()).joinToString(" · ")
    SubagentState.STOPPED -> stringResource(R.string.subagents_stopped)
    SubagentState.FAILED -> stringResource(R.string.chat_tool_status_error)
}

@Composable
internal fun SubagentTrace(subagents: List<SubagentUi>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val started = subagents.mapNotNull { it.startedAt }.minOrNull()
    val finished = subagents.mapNotNull { it.finishedAt }.maxOrNull()
    val duration = if (started == null || finished == null || subagents.any { it.isLive }) null else (finished - started).takeIf { it >= 0 }
    val label = listOfNotNull(pluralStringResource(R.plurals.subagents_count, subagents.size, subagents.size), duration?.let(ReplyMetaFormat::duration)?.asString())
    SubagentChip(subagents.take(MAX_PILL_ORBS), label.joinToString(" · "), onClick, modifier)
}

@Composable
internal fun SubagentNoticeRow(notice: ChatItem.SubagentNotice, links: SubagentLinks?, modifier: Modifier = Modifier) {
    val group = links?.groups?.get(notice.id).orEmpty()
    val open = { links?.onOpenGroup?.invoke(notice.id) ?: Unit }
    Column(modifier) {
        if (notice.attachments.isNotEmpty()) AttachmentStrip(notice.attachments)
        when {
            group.isEmpty() -> SubagentChip(emptyList(), notice.title, onClick = {}, Modifier)
            group.size > MAX_NOTICE_LINES -> SubagentTrace(group, onClick = open)
            else -> group.forEach { subagent ->
                key(subagent.id) { SubagentChip(listOf(subagent), "${subagent.title} · ${subagent.statusText()}", onClick = open, Modifier) }
            }
        }
    }
}

@Composable
private fun SubagentChip(orbs: List<SubagentUi>, label: String, onClick: () -> Unit, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.heightIn(min = CHIP_HEIGHT).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
    ) {
        OrbStack(orbs, CHIP_ORB, MaterialTheme.colorScheme.surface)
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal val PILL_HEIGHT = 28.dp
private val POP_SPEC = spring<Float>(dampingRatio = 0.6f, stiffness = 420f)
private val PILL_ORIGIN = TransformOrigin(0f, 1f)
private const val POP_FROM = 0.5f
private val PILL_ORB = 20.dp
private val PANEL_CORNER = 26.dp
private val PANEL_HEADER = 48.dp
private val PANEL_LIST_MAX = 300.dp
private val LINE_HEIGHT = 64.dp
private val THUMB_WIDTH = 34.dp
private val THUMB_HEIGHT = 52.dp
private val STATUS_ICON = 14.dp
private val LINE_ORB = 36.dp
private val STOP_SIZE = 34.dp
private val STOP_ICON = 20.dp
private val CHIP_HEIGHT = 28.dp
private val CHIP_ORB = 18.dp
private const val MAX_NOTICE_LINES = 5
private const val MAX_PILL_ORBS = 3
private const val ORB_OVERLAP = 0.3f

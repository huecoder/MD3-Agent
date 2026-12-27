package dev.huecoder.md3agent.feature.phoneuse

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.feature.chat.SubagentState
import dev.huecoder.md3agent.feature.chat.countText
import dev.huecoder.md3agent.feature.chat.statusText
import dev.huecoder.md3agent.feature.home.NameDialog
import dev.huecoder.md3agent.ui.avatar.AgentLook
import dev.huecoder.md3agent.ui.avatar.LocalAgentLook
import dev.huecoder.md3agent.ui.components.AgentAvatar
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.SubagentAvatar
import dev.huecoder.md3agent.ui.components.appViewModel

class ScreenCardActions(
    val onOpen: (String) -> Unit,
    val onReport: (String) -> Unit,
    val onStop: (String) -> Unit,
    val onWrite: (String) -> Unit,
    val onShowOnPhone: (String) -> Unit,
)

@Composable
fun OwnScreensPage(chatId: String, incognito: Boolean, onBack: () -> Unit, onOpen: (String) -> Unit, onReport: (String) -> Unit) {
    val control = (LocalContext.current.applicationContext as App).container.phoneControl
    val viewModel = appViewModel(key = "own-screens-$chatId") { OwnScreensViewModel(it, chatId, incognito) }
    val known by viewModel.tiles.collectAsStateWithLifecycle()
    val settings by control.session.settings.collectAsStateWithLifecycle()
    var writingTo by rememberSaveable { mutableStateOf<String?>(null) }
    val tiles = known?.filter { it.screen != null || (it.frame != null && it.subagent != null) } ?: return
    val shown = tiles.map { it.chatId }.toSet()
    LifecycleStartEffect(shown) {
        val watcher = Any()
        control.screens.watch(watcher, shown)
        onStopOrDispose { control.screens.watch(watcher, emptySet()) }
    }
    OwnScreensContent(tiles, settings, onBack, ScreenCardActions(onOpen, onReport, viewModel::stop, onWrite = { writingTo = it }, viewModel::showOnPhone))
    writingTo?.let { id ->
        NameDialog(
            title = tiles.firstOrNull { it.chatId == id }?.subagent?.title ?: stringResource(R.string.subagents_write),
            label = stringResource(R.string.subagents_write),
            initial = "",
            confirmLabel = stringResource(R.string.chat_send),
            onConfirm = { text ->
                viewModel.tell(id, text)
                writingTo = null
            },
            onDismiss = { writingTo = null },
        )
    }
}

@Composable
internal fun OwnScreensContent(tiles: List<ScreenTile>, settings: PhoneUseSettings, onBack: () -> Unit, actions: ScreenCardActions) {
    val helpers = tiles.mapNotNull { it.subagent }
    SettingsScaffold(
        title = stringResource(R.string.own_screens_title),
        onBack = onBack,
        actions = {
            if (helpers.isNotEmpty()) {
                Text(helpers.countText(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp))
            }
        },
    ) { padding ->
        if (tiles.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { EmptyScreen(Modifier) }
            return@SettingsScaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(CARD_MIN_WIDTH),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(tiles, key = { it.chatId }) { tile -> ScreenCard(tile, settings, actions, Modifier.animateItem()) }
        }
    }
}

@Composable
private fun ScreenCard(tile: ScreenTile, settings: PhoneUseSettings, actions: ScreenCardActions, modifier: Modifier) {
    val asks = tile.subagent?.state == SubagentState.NEEDS_INPUT
    val picture = Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
    Surface(
        onClick = { actions.onOpen(tile.chatId) },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (asks) BorderStroke(ASK_BORDER, MaterialTheme.colorScheme.tertiary) else null,
        modifier = modifier,
    ) {
        Column(Modifier.padding(CARD_PADDING), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(PICTURE_RATIO).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                val frame = tile.picture()
                when {
                    tile.screen != null && tile.isLive -> OwnScreenView(tile.screen, settings, picture, showCursor = false)
                    frame != null -> LastFrame(frame, picture, isLive = tile.isLive)
                    else -> EmptyScreen(Modifier.fillMaxSize())
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                TileAvatar(tile)
                Column(Modifier.weight(1f)) {
                    Text(tile.title(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TileStatus(tile)
                }
            }
            CardButtons(tile, asks, actions)
        }
    }
}

@Composable
private fun CardButtons(tile: ScreenTile, asks: Boolean, actions: ScreenCardActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        when {
            tile.subagent == null -> CardButton(stringResource(R.string.own_screen_show), Modifier.weight(1f)) { actions.onShowOnPhone(tile.chatId) }
            asks -> Button(
                onClick = { actions.onOpen(tile.chatId) },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                contentPadding = BUTTON_PADDING,
                modifier = Modifier.weight(1f),
            ) { ButtonLabel(stringResource(R.string.subagents_help)) }
            tile.isLive -> CardButton(stringResource(R.string.own_screen_stop), Modifier.weight(1f)) { actions.onStop(tile.chatId) }
            else -> CardButton(stringResource(R.string.subagents_report), Modifier.weight(1f)) { actions.onReport(tile.chatId) }
        }
        if (tile.subagent != null) CardButton(stringResource(R.string.subagents_write), Modifier.weight(1f)) { actions.onWrite(tile.chatId) }
    }
}

@Composable
private fun CardButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes(), contentPadding = BUTTON_PADDING, modifier = modifier) { ButtonLabel(label) }
}

@Composable
private fun ButtonLabel(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
internal fun ScreenTile.title(): String = subagent?.title ?: stringResource(R.string.own_screen_main)

@Composable
internal fun ScreenTile.picture() = screen?.let { rememberFrame(it) } ?: frame

@Composable
internal fun TileAvatar(tile: ScreenTile, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    if (tile.subagent != null) SubagentAvatar(tile.subagent.mood, modifier, size, tile.subagent.tint) else AgentAvatar(isWorking = false, size = size, modifier = modifier)
}

@Composable
internal fun ProvideTileLook(tile: ScreenTile, content: @Composable () -> Unit) {
    val look = if (tile.subagent == null) LocalAgentLook.current else AgentLook(tint = tile.subagent.tint, isSubagent = true)
    CompositionLocalProvider(LocalAgentLook provides look, content = content)
}

@Composable
internal fun TileStatus(tile: ScreenTile, modifier: Modifier = Modifier) {
    val app = tile.screen?.app?.collectAsStateWithLifecycle()?.value
    val caption = tile.screen?.session?.cursor?.collectAsStateWithLifecycle()?.value?.caption
    val helper = tile.subagent
    val text = when (helper?.state) {
        null, SubagentState.WORKING -> caption ?: helper?.statusText().orEmpty()
        SubagentState.NEEDS_INPUT -> stringResource(R.string.subagents_need_help)
        else -> helper.statusText()
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        app?.let { AppIcon(it, 14.dp) }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (helper?.state == SubagentState.NEEDS_INPUT) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val CARD_MIN_WIDTH = 160.dp
private const val PICTURE_RATIO = 0.7f
private val CARD_GAP = 12.dp
private val CARD_PADDING = 8.dp
private val ASK_BORDER = 2.dp
private val BUTTON_PADDING = PaddingValues(horizontal = 8.dp)

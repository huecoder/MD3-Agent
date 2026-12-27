package dev.huecoder.md3agent.feature.phoneuse

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_back
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Open_in_phone
import com.composables.icons.materialsymbols.rounded.Picture_in_picture_alt
import com.composables.icons.materialsymbols.rounded.Undo
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.MainActivity
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.chat.ChatTint
import dev.huecoder.md3agent.feature.chat.SubagentList
import dev.huecoder.md3agent.feature.chat.SubagentState
import dev.huecoder.md3agent.feature.chat.SubagentUi
import dev.huecoder.md3agent.feature.chat.countText
import dev.huecoder.md3agent.feature.chat.statusText
import dev.huecoder.md3agent.feature.chat.urgencyFirst
import dev.huecoder.md3agent.system.control.OwnScreen
import dev.huecoder.md3agent.ui.avatar.AgentLook
import dev.huecoder.md3agent.ui.avatar.LocalAgentLook
import dev.huecoder.md3agent.ui.components.AgentAvatar
import dev.huecoder.md3agent.ui.components.SubagentAvatar
import dev.huecoder.md3agent.ui.theme.AssistantTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class OwnScreenActivity : ComponentActivity() {
    private class Tile(val chatId: String, val subagent: SubagentUi?, val screen: OwnScreen?, val frame: Bitmap?)

    private data class Family(val chatId: String, val incognito: Boolean)

    private val family = MutableStateFlow<Family?>(null)
    private val selected = MutableStateFlow<String?>(null)
    private val floating = MutableStateFlow(false)
    private var typing: OwnScreen? = null
    private val container get() = (application as App).container
    private val control get() = container.phoneControl

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        open(intent)
        setContent {
            AssistantTheme {
                val shown by family.collectAsStateWithLifecycle()
                shown?.let { Screens(it) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    override fun onStop() {
        typeOn(null)
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        float()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        floating.value = isInPictureInPictureMode
    }

    private fun open(intent: Intent) {
        val chatId = intent.getStringExtra(EXTRA_CHAT_ID) ?: return finish()
        family.value = Family(chatId, intent.getBooleanExtra(EXTRA_INCOGNITO, false))
        selected.value = intent.getStringExtra(EXTRA_SELECTED)
    }

    private fun typeOn(screen: OwnScreen?) {
        if (typing === screen) return
        typing?.showKeyboard(false)
        screen?.showKeyboard(true)
        typing = screen
    }

    private fun float() {
        val screens = control.screens.open.value
        val screen = screens[selected.value] ?: screens[family.value?.chatId] ?: screens.values.firstOrNull() ?: return
        val ratio = (screen.size.x.toFloat() / screen.size.y).coerceIn(MIN_FLOATING_RATIO, MAX_FLOATING_RATIO)
        val shape = PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * RATIO_PRECISION).toInt(), RATIO_PRECISION)).build()
        runCatching { enterPictureInPictureMode(shape) }
    }

    private fun stop(chatId: String, incognito: Boolean) {
        val runner = container.chatSpace(incognito).runner
        if (!runner.subagents.stop(chatId)) runner.cancel(chatId)
    }

    private fun tell(chatId: String, incognito: Boolean, text: String) {
        container.applicationScope.launch { container.chatSpace(incognito).runner.subagents.tell(chatId, text) }
    }

    private fun showOnPhone(chatId: String) {
        container.applicationScope.launch { runCatching { control.showUser(chatId) } }
        finish()
    }

    @Composable
    private fun Screens(shown: Family) {
        val open by control.screens.open.collectAsStateWithLifecycle()
        val frames by control.screens.lastFrames.collectAsStateWithLifecycle()
        val picked by selected.collectAsStateWithLifecycle()
        val isFloating by floating.collectAsStateWithLifecycle()
        val helpers by remember(shown) {
            val space = container.chatSpace(shown.incognito)
            combine(space.chats.observeSubagents(shown.chatId), space.runner.subagents.live, space.runner.drafts, container.prompts.pending) { rows, live, drafts, asked ->
                SubagentList.build(rows, live, drafts, asked.keys)
            }
        }.collectAsStateWithLifecycle(null)
        val subagents = helpers ?: return
        val tiles = (listOf(null) + subagents.urgencyFirst()).map { subagent ->
            val id = subagent?.id ?: shown.chatId
            Tile(id, subagent, open[id], frames[id])
        }.filter { it.screen != null || (it.frame != null && it.subagent != null) }
        val current = tiles.firstOrNull { it.chatId == picked } ?: tiles.singleOrNull()
        val watching = if (current != null) setOf(current.chatId) else tiles.map { it.chatId }.toSet()

        LaunchedEffect(tiles.isEmpty()) { if (tiles.isEmpty()) finishAndRemoveTask() }
        LaunchedEffect(current?.screen, isFloating) { typeOn(current?.screen.takeUnless { isFloating }) }
        LifecycleStartEffect(watching) {
            control.screens.watch(watching)
            onStopOrDispose { control.screens.watch(emptySet()) }
        }
        BackHandler(enabled = current != null && tiles.size > 1) { selected.value = null }

        var writingTo by rememberSaveable { mutableStateOf<String?>(null) }
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            when {
                isFloating -> (current ?: tiles.firstOrNull())?.let { Live(it, Modifier, isTouchable = false, showCursor = false) }
                current != null -> Single(current, hasOthers = tiles.size > 1)
                else -> Grid(tiles, subagents, shown.incognito, onWrite = { writingTo = it })
            }
        }
        writingTo?.let { id -> WriteDialog(onDismiss = { writingTo = null }) { text -> tell(id, shown.incognito, text) } }
    }

    @Composable
    private fun Live(tile: Tile, modifier: Modifier, isTouchable: Boolean, showCursor: Boolean = true) {
        val settings by control.session.settings.collectAsStateWithLifecycle()
        val look = AgentLook(tint = tile.subagent?.tint ?: ChatTint.THEME, isSubagent = tile.subagent != null)
        CompositionLocalProvider(LocalAgentLook provides look) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (tile.screen != null) OwnScreenView(tile.screen, settings, modifier, isTouchable, showCursor) else LastFrame(tile.frame, modifier)
            }
        }
    }

    @Composable
    private fun Single(tile: Tile, hasOthers: Boolean) {
        val prompts by container.prompts.pending.collectAsStateWithLifecycle()
        Column(Modifier.safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                Tool(MaterialSymbols.Rounded.Arrow_back, stringResource(R.string.common_back)) { if (hasOthers) selected.value = null else finish() }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(tile.subagent?.title ?: stringResource(R.string.own_screen_title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Status(tile)
                }
                if (tile.screen != null) {
                    Tool(MaterialSymbols.Rounded.Undo, stringResource(R.string.own_screen_back)) { tile.screen.press(KeyEvent.KEYCODE_BACK) }
                    Tool(MaterialSymbols.Rounded.Open_in_phone, stringResource(R.string.own_screen_show)) { showOnPhone(tile.chatId) }
                    Tool(MaterialSymbols.Rounded.Picture_in_picture_alt, stringResource(R.string.own_screen_float), ::float)
                    Tool(MaterialSymbols.Rounded.Close, stringResource(R.string.own_screen_close)) { control.screens.close(tile.chatId) }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) { Live(tile, Modifier.clip(RoundedCornerShape(24.dp)), isTouchable = true) }
            HelpAsk.of(prompts[tile.chatId])?.let { ask -> HelpCard(ask, onAnswer = { container.prompts.answer(ask.pending.id, it) }) }
        }
    }

    @Composable
    private fun Grid(tiles: List<Tile>, subagents: List<SubagentUi>, incognito: Boolean, onWrite: (String) -> Unit) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
                Tool(MaterialSymbols.Rounded.Arrow_back, stringResource(R.string.common_back), ::finish)
                Text(stringResource(R.string.own_screens_title), style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f))
                val shown = subagents.filter { helper -> tiles.any { it.chatId == helper.id } }
                if (shown.isNotEmpty()) Text(shown.countText(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(tiles, key = { it.chatId }) { tile -> Card(tile, incognito, onWrite) }
            }
        }
    }

    @Composable
    private fun Card(tile: Tile, incognito: Boolean, onWrite: (String) -> Unit) {
        val asks = tile.subagent?.state == SubagentState.NEEDS_INPUT
        val settings by control.session.settings.collectAsStateWithLifecycle()
        val picture = Modifier.clip(RoundedCornerShape(16.dp))
        Surface(
            onClick = { selected.value = tile.chatId },
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (asks) BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary) else null,
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tile.screen != null && tile.subagent?.isLive != false) OwnScreenView(tile.screen, settings, picture, showCursor = false) else LastFrame(tile.screen?.let { rememberFrame(it) } ?: tile.frame, picture)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                    if (tile.subagent != null) SubagentAvatar(tile.subagent.mood, size = 24.dp, tint = tile.subagent.tint) else AgentAvatar(isWorking = false, size = 24.dp)
                    Column(Modifier.weight(1f)) {
                        Text(tile.subagent?.title ?: stringResource(R.string.own_screen_main), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Status(tile)
                    }
                }
                Actions(tile, incognito, onWrite)
            }
        }
    }

    @Composable
    private fun Status(tile: Tile) {
        val app = tile.screen?.app?.collectAsStateWithLifecycle()?.value
        val caption = tile.screen?.session?.cursor?.collectAsStateWithLifecycle()?.value?.caption
        val text = if (tile.subagent == null || tile.subagent.state == SubagentState.WORKING) caption ?: tile.subagent?.statusText().orEmpty() else tile.subagent.statusText()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            app?.let { AppIcon(it, 14.dp) }
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = if (tile.subagent?.state == SubagentState.NEEDS_INPUT) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    @Composable
    private fun Actions(tile: Tile, incognito: Boolean, onWrite: (String) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val subagent = tile.subagent
            when {
                subagent == null -> CardAction(stringResource(R.string.own_screen_show), Modifier.weight(1f)) { showOnPhone(tile.chatId) }
                subagent.state == SubagentState.NEEDS_INPUT -> CardAction(stringResource(R.string.subagents_help), Modifier.weight(1f)) { selected.value = tile.chatId }
                subagent.isLive -> CardAction(stringResource(R.string.chat_stop), Modifier.weight(1f)) { stop(tile.chatId, incognito) }
                !incognito -> CardAction(stringResource(R.string.subagents_report), Modifier.weight(1f)) { startActivity(MainActivity.chatIntent(this@OwnScreenActivity, tile.chatId)) }
            }
            if (subagent != null) CardAction(stringResource(R.string.subagents_write), Modifier.weight(1f)) { onWrite(tile.chatId) }
        }
    }

    @Composable
    private fun CardAction(label: String, modifier: Modifier, onClick: () -> Unit) {
        FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 6.dp), modifier = modifier.height(36.dp), shapes = ButtonDefaults.shapes()) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun WriteDialog(onDismiss: () -> Unit, onSend: (String) -> Unit) {
        var text by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.subagents_write)) },
            text = { OutlinedTextField(text, onValueChange = { text = it }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSend(text.trim())
                        onDismiss()
                    },
                    enabled = text.isNotBlank(),
                ) { Text(stringResource(R.string.chat_send)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_delete_chat_cancel)) } },
        )
    }

    @Composable
    private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
        FilledTonalIconButton(onClick = onClick) { Icon(icon, contentDescription = label) }
    }

    companion object {
        private const val EXTRA_CHAT_ID = "chat_id"
        private const val EXTRA_SELECTED = "selected"
        private const val EXTRA_INCOGNITO = "incognito"
        private const val RATIO_PRECISION = 1_000
        private const val MIN_FLOATING_RATIO = 0.42f
        private const val MAX_FLOATING_RATIO = 2.38f

        fun intent(context: Context, chatId: String, incognito: Boolean, selected: String? = null): Intent =
            Intent(context, OwnScreenActivity::class.java)
                .putExtra(EXTRA_CHAT_ID, chatId)
                .putExtra(EXTRA_INCOGNITO, incognito)
                .putExtra(EXTRA_SELECTED, selected)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

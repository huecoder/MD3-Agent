package dev.huecoder.md3agent.feature.phoneuse

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.conversation.PromptAnswer
import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.feature.chat.HeaderBar
import dev.huecoder.md3agent.feature.chat.HeaderCircle
import dev.huecoder.md3agent.ui.components.appViewModel

class ScreenPageActions(
    val onBack: () -> Unit,
    val onKeyBack: () -> Unit,
    val onShowOnPhone: () -> Unit,
    val onFloat: () -> Unit,
    val onClose: () -> Unit,
)

@Composable
fun OwnScreenPage(familyId: String, chatId: String, incognito: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as App).container
    val control = container.phoneControl
    val viewModel = appViewModel(key = "own-screens-$familyId") { OwnScreensViewModel(it, familyId, incognito) }
    val tiles by viewModel.tiles.collectAsStateWithLifecycle()
    val settings by control.session.settings.collectAsStateWithLifecycle()
    val prompts by container.prompts.pending.collectAsStateWithLifecycle()
    val tile = tiles?.firstOrNull { it.chatId == chatId } ?: return
    LifecycleStartEffect(tile.screen) {
        val watcher = Any()
        control.screens.watch(watcher, setOf(chatId))
        tile.screen?.showKeyboard(true)
        onStopOrDispose {
            tile.screen?.showKeyboard(false)
            control.screens.watch(watcher, emptySet())
        }
    }
    val help = HelpAsk.of(prompts[chatId])
    OwnScreenContent(
        tile,
        settings,
        help,
        onAnswer = { answer -> help?.let { container.prompts.answer(it.pending.id, answer) } },
        ScreenPageActions(
            onBack = onBack,
            onKeyBack = { tile.screen?.press(KeyEvent.KEYCODE_BACK) },
            onShowOnPhone = { viewModel.showOnPhone(chatId) },
            onFloat = { context.startActivity(FloatingScreenActivity.intent(context, chatId)) },
            onClose = {
                viewModel.close(chatId)
                onBack()
            },
        ),
    )
}

@Composable
internal fun OwnScreenContent(tile: ScreenTile, settings: PhoneUseSettings, help: HelpAsk?, onAnswer: (PromptAnswer) -> Unit, actions: ScreenPageActions) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            HeaderBar {
                HeaderCircle(onClick = actions.onBack) { Icon(MaterialSymbols.Rounded.Arrow_back, contentDescription = stringResource(R.string.common_back)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tile.title(), style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TileStatus(tile)
                }
                Box(Modifier.size(HEADER_SLOT), contentAlignment = Alignment.Center) { TileAvatar(tile, size = HEADER_ORB) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                val shape = Modifier.clip(MaterialTheme.shapes.medium)
                ProvideTileLook(tile) {
                    if (tile.screen != null) OwnScreenView(tile.screen, settings, shape, isTouchable = true) else LastFrame(tile.frame, shape, isLive = tile.isLive, fillWidth = false)
                }
            }
            help?.let { HelpCard(it, onAnswer, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
            if (tile.screen != null || tile.isLive) ScreenTools(actions, Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun ScreenTools(actions: ScreenPageActions, modifier: Modifier) {
    HorizontalFloatingToolbar(expanded = true, colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(), modifier = modifier) {
        ScreenTool(MaterialSymbols.Rounded.Undo, stringResource(R.string.own_screen_back), actions.onKeyBack)
        ScreenTool(MaterialSymbols.Rounded.Open_in_phone, stringResource(R.string.own_screen_show), actions.onShowOnPhone)
        ScreenTool(MaterialSymbols.Rounded.Picture_in_picture_alt, stringResource(R.string.own_screen_float), actions.onFloat)
        ScreenTool(MaterialSymbols.Rounded.Close, stringResource(R.string.own_screen_close), actions.onClose)
    }
}

@Composable
private fun ScreenTool(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) { Icon(icon, contentDescription = label) }
}

private val HEADER_SLOT = 48.dp
private val HEADER_ORB = 38.dp

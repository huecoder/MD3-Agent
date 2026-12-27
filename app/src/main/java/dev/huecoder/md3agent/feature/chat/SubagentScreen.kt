package dev.huecoder.md3agent.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_back
import com.composables.icons.materialsymbols.roundedfilled.Stop
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.feature.phoneuse.OwnScreenActivity
import dev.huecoder.md3agent.feature.phoneuse.OwnScreenPill
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.feature.chat.lightbox.LightboxHost
import dev.huecoder.md3agent.data.files.LibraryLocation
import dev.huecoder.md3agent.ui.avatar.AgentLook
import dev.huecoder.md3agent.ui.avatar.LocalAgentLook
import dev.huecoder.md3agent.ui.avatar.OrbMood
import dev.huecoder.md3agent.ui.components.AgentAvatar
import dev.huecoder.md3agent.ui.components.SubagentAvatar
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.text.asString
import kotlinx.coroutines.flow.first

@Composable
fun SubagentScreen(
    chatId: String,
    incognito: Boolean,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenFolder: (LibraryLocation) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as App).container
    val openScreens by container.phoneControl.screens.open.collectAsStateWithLifecycle()
    val viewModel = appViewModel(key = "subagent-$chatId") { app ->
        val space = app.chatSpace(incognito)
        ChatViewModel(
            chatId, null, space.chats, space.runner, space.attachments, app.approvals, app.prompts, app.settings, app.modelCatalog,
            app.applicationScope, app::newSpeechSynthesizer, incognito = incognito, draftPersistence = false, viewOnly = true,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isLive by viewModel.isLiveSubagent.collectAsStateWithLifecycle()
    val prompt by viewModel.pendingPrompt.collectAsStateWithLifecycle()
    val caller by produceState<AgentProfile?>(null, state.parentChatId) {
        val parentId = state.parentChatId ?: return@produceState
        value = container.settings.settings.first().agents.forChat(container.chatSpace(incognito).chats.chat(parentId)?.agentId)
    }
    val look = remember(state.look.tint) { AgentLook(tint = state.look.tint, isSubagent = true) }
    val navigation = remember(onOpenChat, onOpenFolder) { ReferenceNavigation(onOpenChat, onOpenFolder) }
    val density = LocalDensity.current
    var footerHeight by remember { mutableStateOf(0.dp) }

    CompositionLocalProvider(LocalAgentLook provides look, LocalReferenceNavigation provides navigation) {
        LightboxHost {
            Scaffold { _ ->
                Box(Modifier.fillMaxSize()) {
                    MessageList(
                        messages = state.messages,
                        showUsage = state.showTokenUsage,
                        typing = state.typing,
                        speakingId = null,
                        onRegenerate = null,
                        onContinue = null,
                        onToggleSpeech = {},
                        onSend = {},
                        onApproval = viewModel::respondToApproval,
                        bottomPadding = footerHeight + BOTTOM_GAP,
                        topPadding = compactHeaderHeight(),
                        onLoadEarlier = viewModel::loadEarlier,
                        canSpeak = false,
                        userHeader = caller?.let { agent -> { CallerLabel(agent) } },
                    )
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { footerHeight = with(density) { it.height.toDp() } }.navigationBarsPadding().padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        prompt?.let { asked -> PromptPanel(asked, onAnswer = { viewModel.answerPrompt(asked, it) }, modifier = Modifier.background(MaterialTheme.colorScheme.surface)) }
                        OwnScreenPill(
                            count = if (chatId in openScreens) 1 else 0,
                            onClick = { context.startActivity(OwnScreenActivity.intent(context, state.parentChatId ?: chatId, incognito, chatId)) },
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        if (isLive && prompt == null) StopSubagentButton(viewModel::stopSelf)
                    }
                    SubagentHeader(state, isLive, onBack, Modifier.align(Alignment.TopCenter))
                }
            }
        }
    }
}

@Composable
private fun CallerLabel(agent: AgentProfile) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(end = 4.dp)) {
        AgentAvatar(isWorking = false, size = CALLER_AVATAR, look = AgentLook.of(agent))
        Text(agent.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StopSubagentButton(onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(STOP_HEIGHT)) {
        Icon(MaterialSymbols.RoundedFilled.Stop, contentDescription = null, modifier = Modifier.size(STOP_ICON))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.chat_stop))
    }
}

@Composable
private fun SubagentHeader(state: ChatUiState, isLive: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val status = when {
        isLive -> stringResource(R.string.subagents_working)
        state.messages.isEmpty() -> null
        else -> stringResource(R.string.tools_run_subagent_title)
    }
    HeaderBar(modifier) {
        HeaderCircle(onClick = onBack) { Icon(MaterialSymbols.Rounded.Arrow_back, contentDescription = stringResource(R.string.common_back)) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                state.title.asString(),
                style = MaterialTheme.typography.titleMediumEmphasized,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(state.modelName?.let(ModelDisplayName::short), status).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.size(HEADER_BUTTON), contentAlignment = Alignment.Center) {
            SubagentAvatar(if (isLive) OrbMood.WORKING else OrbMood.RESTING, size = HEADER_ORB, tint = state.look.tint)
        }
    }
}

private val BOTTOM_GAP = 12.dp
private val CALLER_AVATAR = 18.dp
private val HEADER_ORB = 38.dp
private val STOP_HEIGHT = 48.dp
private val STOP_ICON = 22.dp

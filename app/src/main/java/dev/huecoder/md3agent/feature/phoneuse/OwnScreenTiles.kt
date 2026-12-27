package dev.huecoder.md3agent.feature.phoneuse

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.AppContainer
import dev.huecoder.md3agent.feature.chat.SubagentList
import dev.huecoder.md3agent.feature.chat.SubagentUi
import dev.huecoder.md3agent.feature.chat.urgencyFirst
import dev.huecoder.md3agent.system.control.OwnScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScreenTile(val chatId: String, val subagent: SubagentUi?, val screen: OwnScreen?, val frame: Bitmap?) {
    val isLive: Boolean get() = subagent?.isLive ?: (screen != null)
}

class OwnScreensViewModel(private val container: AppContainer, familyId: String, incognito: Boolean) : ViewModel() {
    private val space = container.chatSpace(incognito)
    private val screens = container.phoneControl.screens

    private val subagents = combine(space.chats.observeSubagents(familyId), space.runner.subagents.live, space.runner.drafts, container.prompts.pending) { rows, live, drafts, asked ->
        SubagentList.build(rows, live, drafts, asked.keys)
    }

    val tiles: StateFlow<List<ScreenTile>?> = combine(subagents, screens.open, screens.lastFrames) { helpers, open, frames ->
        (listOf(null) + helpers.urgencyFirst()).map { helper ->
            val id = helper?.id ?: familyId
            ScreenTile(id, helper, open[id], frames[id])
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun stop(chatId: String) {
        if (!space.runner.subagents.stop(chatId)) space.runner.cancel(chatId)
    }

    fun tell(chatId: String, text: String) {
        container.applicationScope.launch { space.runner.subagents.tell(chatId, text) }
    }

    fun close(chatId: String) {
        screens.close(chatId)
    }

    fun showOnPhone(chatId: String) {
        container.applicationScope.launch { runCatching { container.phoneControl.showUser(chatId) } }
    }
}

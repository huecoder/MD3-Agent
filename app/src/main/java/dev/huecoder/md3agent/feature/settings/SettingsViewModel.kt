package dev.huecoder.md3agent.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.data.settings.AppSettings
import dev.huecoder.md3agent.data.settings.AssistantSettings
import dev.huecoder.md3agent.data.settings.ChatSettings
import dev.huecoder.md3agent.data.settings.FailoverSettings
import dev.huecoder.md3agent.data.settings.InterfaceSettings
import dev.huecoder.md3agent.data.settings.NotificationSettings
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.data.settings.VoiceSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    val settings: StateFlow<AppSettings?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun updateChat(transform: (ChatSettings) -> ChatSettings) {
        viewModelScope.launch { repository.updateChat(transform) }
    }

    fun updateInterface(transform: (InterfaceSettings) -> InterfaceSettings) {
        viewModelScope.launch { repository.updateInterface(transform) }
    }

    fun updateNotifications(transform: (NotificationSettings) -> NotificationSettings) {
        viewModelScope.launch { repository.updateNotifications(transform) }
    }

    fun updateAssistant(transform: (AssistantSettings) -> AssistantSettings) {
        viewModelScope.launch { repository.updateAssistant(transform) }
    }

    fun updateVoice(transform: (VoiceSettings) -> VoiceSettings) {
        viewModelScope.launch { repository.updateVoice(transform) }
    }

    fun updateTools(transform: (ToolSettings) -> ToolSettings) {
        viewModelScope.launch { repository.updateTools(transform) }
    }

    fun updateFailover(transform: (FailoverSettings) -> FailoverSettings) {
        viewModelScope.launch { repository.updateFailover(transform) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

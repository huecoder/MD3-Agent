package dev.huecoder.md3agent.ui.navigation

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class ChatRoute(val chatId: String? = null, val focusMessageId: String? = null)

@Serializable
data class SubagentRoute(val chatId: String, val incognito: Boolean = false)

@Serializable
data class OwnScreensRoute(val chatId: String, val incognito: Boolean = false)

@Serializable
data class OwnScreenRoute(val familyId: String, val chatId: String, val incognito: Boolean = false)

@Serializable
data class ProviderEditorRoute(val providerId: String? = null)

@Serializable
data object AgentsRoute

@Serializable
data class AgentEditorRoute(val agentId: String? = null)

@Serializable
data object NetworkSettingsRoute

@Serializable
data object ModeRoute

@Serializable
data class OnboardingRoute(val retake: Boolean = false, val replay: Boolean = false)

@Serializable
data object MemorySettingsRoute

@Serializable
data object ToolSettingsRoute

@Serializable
data object SkillsRoute

@Serializable
data object RecapRoute

@Serializable
data object UsageRoute

@Serializable
data object BackupRoute

@Serializable
data object RemindersRoute

@Serializable
data object AppearanceRoute

@Serializable
data object ChatSettingsRoute

@Serializable
data object ModelsRoute

@Serializable
data object AboutRoute

@Serializable
data object PlaygroundRoute

@Serializable
data object VoiceSettingsRoute

@Serializable
data class VoiceProviderEditorRoute(val providerId: String? = null, val speech: Boolean = false)

@Serializable
data object PhoneUseRoute

@Serializable
data object SubagentSettingsRoute

@Serializable
data class SubagentTypeRoute(val typeId: String? = null)

@Serializable
data object DeviceAccessRoute

@Serializable
data object NotificationSettingsRoute

@Serializable
data object AssistantInvokeRoute

@Serializable
data object McpServersRoute

@Serializable
data class McpServerEditorRoute(val serverId: String? = null)

@Serializable
data class FolderRoute(val root: String, val path: String = "", val fromChats: Boolean = false)

@Serializable
data object MediaRoute

@Keep
@Serializable
enum class CollectionKind { FOLDER, ARCHIVE, TRASH }

@Serializable
data class ChatCollectionRoute(val kind: CollectionKind, val folderId: String? = null)

@Serializable
data class AgentPageRoute(val page: String)

@Serializable
data class MemoryPageRoute(val page: String)

@Serializable
data class PhoneUsePageRoute(val page: String)

@Serializable
data class VoicePageRoute(val page: String)

@Serializable
data object LocalSpeechRoute

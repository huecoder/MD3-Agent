package dev.huecoder.md3agent

import android.content.Context
import dev.huecoder.md3agent.data.backup.BackupManager
import dev.huecoder.md3agent.data.files.ChatSentFiles
import dev.huecoder.md3agent.data.files.FileLibrary
import dev.huecoder.md3agent.data.files.RemovalFallback
import dev.huecoder.md3agent.data.chat.SearchHistory
import dev.huecoder.md3agent.ui.haptics.HapticEngine
import dev.huecoder.md3agent.assistant.AssistantPresence
import dev.huecoder.md3agent.assistant.ScreenContextStore
import dev.huecoder.md3agent.conversation.BackgroundWorkService
import dev.huecoder.md3agent.conversation.ChatSpace
import dev.huecoder.md3agent.conversation.ConversationRunner
import dev.huecoder.md3agent.data.changes.ChangeRollback
import dev.huecoder.md3agent.data.changes.FileHistory
import dev.huecoder.md3agent.data.changes.FileSnapshots
import dev.huecoder.md3agent.data.changes.RevisionBlobs
import dev.huecoder.md3agent.system.lifecycle.AppVisibility
import dev.huecoder.md3agent.conversation.GeneratedImages
import dev.huecoder.md3agent.conversation.UserPrompts
import dev.huecoder.md3agent.tools.TodoWriteTool
import dev.huecoder.md3agent.tools.ToolOutputOverflow
import dev.huecoder.md3agent.tools.files.EditFileTool
import dev.huecoder.md3agent.tools.AskUserTool
import dev.huecoder.md3agent.data.models.ModelCatalog
import dev.huecoder.md3agent.conversation.ToolApprovals
import dev.huecoder.md3agent.data.attachments.AttachmentStore
import dev.huecoder.md3agent.data.chat.ChatDrafts
import dev.huecoder.md3agent.tools.chats.ExportChatTool
import dev.huecoder.md3agent.tools.chats.ListChatsTool
import dev.huecoder.md3agent.tools.chats.ReadChatTool
import dev.huecoder.md3agent.tools.chats.SearchMessagesTool
import dev.huecoder.md3agent.data.recap.RecapRepository
import dev.huecoder.md3agent.data.recap.RecapWriter
import dev.huecoder.md3agent.data.updates.UpdateChecker
import dev.huecoder.md3agent.data.updates.UpdateDownloader
import dev.huecoder.md3agent.data.chat.ChatRepository
import dev.huecoder.md3agent.data.db.AppDatabase
import dev.huecoder.md3agent.data.memory.MemoryStore
import dev.huecoder.md3agent.llm.EmbeddingClient
import dev.huecoder.md3agent.tools.memory.MemoryDeleteTool
import dev.huecoder.md3agent.tools.memory.MemorySaveTool
import dev.huecoder.md3agent.tools.memory.MemorySearchTool
import dev.huecoder.md3agent.tools.memory.MemoryUpdateTool
import dev.huecoder.md3agent.data.settings.AssistantSettings
import dev.huecoder.md3agent.data.settings.ImageQuality
import dev.huecoder.md3agent.feature.mode.ModeController
import dev.huecoder.md3agent.data.settings.LockGuard
import dev.huecoder.md3agent.data.settings.ShellMode
import dev.huecoder.md3agent.data.settings.SecretCipher
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.llm.ChatCompletionClient
import dev.huecoder.md3agent.mcp.McpToolbox
import dev.huecoder.md3agent.mcp.auth.McpOAuth
import dev.huecoder.md3agent.mcp.auth.McpSignIn
import dev.huecoder.md3agent.data.settings.McpOAuthSession
import dev.huecoder.md3agent.llm.ModelCatalogClient
import dev.huecoder.md3agent.llm.auth.ChatGptAuthClient
import dev.huecoder.md3agent.llm.auth.ChatGptTokenAuthorizer
import dev.huecoder.md3agent.llm.TranscriptionClient
import dev.huecoder.md3agent.llm.VoiceListClient
import dev.huecoder.md3agent.net.HttpClientProvider
import dev.huecoder.md3agent.prompt.DeviceInfoProvider
import dev.huecoder.md3agent.prompt.SystemPromptRenderer
import dev.huecoder.md3agent.tools.ReadScreenTool
import android.graphics.Bitmap
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.subagents.ScreenKeeper
import dev.huecoder.md3agent.subagents.SubagentPermissions
import java.io.ByteArrayOutputStream
import dev.huecoder.md3agent.system.control.PhoneControl
import dev.huecoder.md3agent.system.server.PhoneServerLink
import dev.huecoder.md3agent.system.control.PhoneUseSounds
import dev.huecoder.md3agent.tools.phone.PhoneActionTool
import dev.huecoder.md3agent.tools.phone.PhoneScreenTool
import dev.huecoder.md3agent.system.lock.DeviceLock
import dev.huecoder.md3agent.tools.phone.PhoneHandoffTool
import dev.huecoder.md3agent.tools.phone.PhoneScreenshotTool
import dev.huecoder.md3agent.tools.ShowChartTool
import dev.huecoder.md3agent.tools.ShowDiagramTool
import dev.huecoder.md3agent.tools.ShowUiTool
import dev.huecoder.md3agent.tools.UseSkillTool
import dev.huecoder.md3agent.data.settings.AgentSettings
import dev.huecoder.md3agent.skills.BuiltInSkills
import dev.huecoder.md3agent.tools.agents.CheckSubagentsTool
import dev.huecoder.md3agent.tools.agents.RunSubagentTool
import dev.huecoder.md3agent.tools.agents.RunSwarmTool
import dev.huecoder.md3agent.tools.agents.StopSubagentTool
import dev.huecoder.md3agent.tools.phone.drivesPhone
import dev.huecoder.md3agent.skills.SkillInstaller
import dev.huecoder.md3agent.skills.SkillSearchClient
import dev.huecoder.md3agent.skills.SkillStore
import dev.huecoder.md3agent.tools.system.RunCommandTool
import dev.huecoder.md3agent.tools.system.StopCommandTool
import dev.huecoder.md3agent.tools.system.RunPythonTool
import dev.huecoder.md3agent.system.health.DeviceHealth
import dev.huecoder.md3agent.system.health.NetworkWatch
import dev.huecoder.md3agent.system.health.WorkKeepAlive
import dev.huecoder.md3agent.system.shell.AccessStatus
import dev.huecoder.md3agent.system.shell.ShellAccess
import dev.huecoder.md3agent.tools.ToolRegistry
import dev.huecoder.md3agent.data.reminders.ReminderRepository
import dev.huecoder.md3agent.system.reminders.ClockApp
import dev.huecoder.md3agent.system.reminders.ReminderAlarms
import dev.huecoder.md3agent.tools.reminders.CancelReminderTool
import dev.huecoder.md3agent.tools.reminders.ListRemindersTool
import dev.huecoder.md3agent.tools.reminders.SetAlarmTool
import dev.huecoder.md3agent.tools.reminders.SetReminderTool
import dev.huecoder.md3agent.tools.reminders.SetTimerTool
import dev.huecoder.md3agent.system.files.DeviceFiles
import dev.huecoder.md3agent.system.files.ShellRemoval
import dev.huecoder.md3agent.system.python.PythonRuntime
import dev.huecoder.md3agent.tools.files.ListFilesTool
import dev.huecoder.md3agent.tools.files.ReadFileTool
import dev.huecoder.md3agent.tools.files.SendFilesTool
import dev.huecoder.md3agent.tools.files.WriteFileTool
import dev.huecoder.md3agent.tools.weather.WeatherTool
import dev.huecoder.md3agent.tools.web.PageFetcher
import dev.huecoder.md3agent.tools.web.ReadWebpageTool
import dev.huecoder.md3agent.tools.web.WebSearchTool
import dev.huecoder.md3agent.tools.web.WebSearcher
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.VoiceSettings
import dev.huecoder.md3agent.data.media.InlineMedia
import dev.huecoder.md3agent.voice.ProviderSpeechSynthesizer
import dev.huecoder.md3agent.voice.SpeechSynthesizer
import dev.huecoder.md3agent.voice.SystemSpeechSynthesizer
import dev.huecoder.md3agent.voice.VoicePreviewPlayer
import dev.huecoder.md3agent.voice.VoiceRecorder
import dev.huecoder.md3agent.voice.local.LocalSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val visibility = AppVisibility()
    val assistant = AssistantPresence()

    val settings = SettingsRepository(context, SecretCipher(), applicationScope)
    val mode = ModeController(settings)
    val assistantSettings: StateFlow<AssistantSettings?> = settings.settings.map { it.assistant }.distinctUntilChanged()
        .stateIn(applicationScope, SharingStarted.Eagerly, null)
    val hapticEngine = HapticEngine(appContext)
    val httpClients = HttpClientProvider(settings.networkSettings, applicationScope)

    private val database = AppDatabase.build(context)
    private val imageQuality: suspend () -> ImageQuality = { settings.settings.first().chat.imageQuality }
    val attachments = AttachmentStore(context, imageQuality = imageQuality)
    val chats = ChatRepository(database.chatDao(), database.messageDao(), database.folderDao(), attachments, ChatDrafts(appContext), forgetChanges = { fileHistory.forget(it) })
    private val incognitoDirectory = File(appContext.cacheDir, INCOGNITO_DIR)
    private val incognitoDatabase = AppDatabase.buildInMemory(context)
    private val incognitoAttachments = AttachmentStore(appContext, incognitoDirectory, imageQuality)
    private val incognitoChats = ChatRepository(
        incognitoDatabase.chatDao(), incognitoDatabase.messageDao(), incognitoDatabase.folderDao(), incognitoAttachments, ChatDrafts(appContext, persisted = false),
    )
    val searchHistory = SearchHistory(appContext)
    val reminders = ReminderRepository(database.reminderDao(), ReminderAlarms(appContext))
    val memories = MemoryStore(database.memoryDao(), EmbeddingClient(httpClients), settings.settings.map { it.tools.memory })

    private val agentSettings = settings.settings.map { it.agents }.distinctUntilChanged().stateIn(applicationScope, SharingStarted.Eagerly, AgentSettings())
    private val networkWatch = NetworkWatch(appContext)
    val health = DeviceHealth(appContext, networkWatch, { visibility.isVisible.value }, { BackgroundWorkService.running })
    val keepAlive = WorkKeepAlive(appContext, networkWatch, health)

    val chatGptAuth = ChatGptAuthClient(httpClients)
    private val chatGptAuthorizer = ChatGptTokenAuthorizer(settings, chatGptAuth)
    val skills = SkillStore(File(appContext.filesDir, SKILLS_DIR)) { BuiltInSkills.load(appContext.assets) }
    val skillInstaller = SkillInstaller(httpClients, skills)
    val skillSearch = SkillSearchClient(httpClients)
    val backup = BackupManager(appContext, database.chatDao(), database.messageDao(), database.folderDao(), database.memoryDao(), settings, attachments, skills)
    val completions = ChatCompletionClient(httpClients, health.streamDiagnostics(), chatGptAuthorizer)
    val modelCatalogClient = ModelCatalogClient(httpClients, chatGptAuthorizer)
    val voiceList = VoiceListClient(httpClients)
    val modelCatalog = ModelCatalog(modelCatalogClient, File(appContext.filesDir, MODEL_CATALOG_DIR))
    val transcriptions = TranscriptionClient(httpClients)
    val localSpeech = LocalSpeech(appContext, httpClients, applicationScope)
    val voicePreviews = VoicePreviewPlayer(httpClients, appContext.cacheDir, applicationScope)
    val inlineMedia = InlineMedia(appContext, visibility, applicationScope)
    val systemPrompt = SystemPromptRenderer(DeviceInfoProvider(context))

    val screenContext = ScreenContextStore()
    val shellAccess = ShellAccess(appContext)
    private val uploads = File(appContext.filesDir, UPLOADS_DIR)
    val deviceFiles = DeviceFiles(shellAccess.workspace, attachments.directory, File(appContext.cacheDir, FILE_STAGING_DIR), uploads)
    private val revisionBlobs = RevisionBlobs(File(appContext.filesDir, REVISIONS_DIR))
    private val fileSnapshots = FileSnapshots(deviceFiles)
    val fileHistory = FileHistory(database.revisionDao(), revisionBlobs, fileSnapshots)
    val changeRollback = ChangeRollback(database.revisionDao(), revisionBlobs, deviceFiles, fileSnapshots)
    val library = FileLibrary(
        appContext.contentResolver,
        uploads,
        shellAccess.workspace,
        ChatSentFiles(database.messageDao(), attachments),
        removalFallback = RemovalFallback.firstOf(
            ShellRemoval(appContext.filesDir) { shellAccess.shell(ShellMode.SANDBOX) },
            ShellRemoval(appContext.filesDir) { shellAccess.privilegedShell(settings.current().tools.access) },
        ),
    )

    val python = PythonRuntime(appContext)
    val phoneServer = PhoneServerLink(appContext, shellAccess.shizuku)
    val phoneControl = PhoneControl(appContext, assistant, phoneServer, applicationScope) {
        when {
            shellAccess.shizuku.status() == AccessStatus.READY -> shellAccess.shizuku
            shellAccess.root.status() == AccessStatus.READY -> shellAccess.root
            else -> null
        }
    }
    val phoneSounds = PhoneUseSounds(appContext)

    val prompts = UserPrompts()
    private val clockApp = ClockApp(appContext) { visibility.isVisible.value }
    private val mcpOAuth = McpOAuth(httpClients::current)
    val mcpSignIn = McpSignIn(mcpOAuth, settings)
    val mcp = McpToolbox(httpClients, attachments, prompts, mcpOAuth, ::saveMcpSession, applicationScope)

    val tools = ToolRegistry(
        listOf(
            WebSearchTool(WebSearcher(httpClients)),
            ReadWebpageTool(PageFetcher(httpClients)),
            WeatherTool(httpClients),
            ReadScreenTool(screenContext),
            PhoneScreenTool(phoneControl, attachments),
            PhoneScreenshotTool(phoneControl, attachments),
            PhoneActionTool(phoneControl, attachments, prompts, appContext),
            PhoneHandoffTool(phoneControl, prompts, phoneSounds, appContext),
            ShowUiTool(),
            ShowChartTool(),
            ShowDiagramTool(),
            AskUserTool(prompts),
            UseSkillTool(skills),
            TodoWriteTool(),
            RunSubagentTool({ agentSettings.value }, ::givableTools),
            RunSwarmTool(::givableTools),
            CheckSubagentsTool(),
            StopSubagentTool(),
            MemorySaveTool(memories),
            MemoryUpdateTool(memories),
            MemoryDeleteTool(memories),
            MemorySearchTool(memories),
            RunCommandTool(shellAccess),
            StopCommandTool(),
            RunPythonTool(python, shellAccess.workspace, phoneControl::scripted),
            ListFilesTool(deviceFiles),
            ReadFileTool(deviceFiles, attachments),
            WriteFileTool(deviceFiles, fileHistory),
            EditFileTool(deviceFiles, fileHistory),
            SendFilesTool(deviceFiles, attachments),
            SetReminderTool(reminders),
            ListRemindersTool(reminders),
            CancelReminderTool(reminders),
            SetAlarmTool(clockApp),
            SetTimerTool(clockApp),
            ListChatsTool(chats),
            ReadChatTool(chats),
            SearchMessagesTool(chats),
            ExportChatTool(chats, deviceFiles),
        ),
        sources = listOf(mcp),
        overflow = ToolOutputOverflow(File(shellAccess.workspace, ToolOutputOverflow.DIRECTORY)),
    )

    private fun givableTools(): List<String> = tools.all.map { it.spec.name }.filter(SubagentPermissions::canGive)

    private suspend fun saveMcpSession(serverId: String, session: McpOAuthSession) = settings.updateTools { tools ->
        tools.copy(mcpServers = tools.mcpServers.map { if (it.id == serverId) it.copy(oauth = session) else it })
    }

    fun newVoiceRecorder() = VoiceRecorder(appContext)

    fun newSpeechSynthesizer(voice: VoiceSettings, agent: AgentProfile): SpeechSynthesizer {
        val provider = voice.speechProviderFor(agent.voice)
        return if (provider != null) {
            ProviderSpeechSynthesizer(httpClients, provider, appContext.cacheDir)
        } else {
            SystemSpeechSynthesizer(appContext, voice.language)
        }
    }

    val recap = RecapRepository(database.recapDao(), settings, appContext.assets)
    val recapWriter = RecapWriter(recap, memories, completions, modelCatalog, settings, File(appContext.filesDir, RECAP_DIR))

    val updates = UpdateChecker(httpClients, BuildConfig.VERSION_NAME)
    val updateDownloader = UpdateDownloader(appContext, applicationScope, BuildConfig.VERSION_NAME)

    val approvals = ToolApprovals()

    val deviceLock = DeviceLock(appContext, { assistantSettings.value?.lockGuard ?: LockGuard.BIOMETRIC })

    val conversations = ConversationRunner(
        chats, settings, completions, systemPrompt, tools, attachments, approvals, prompts,
        modelCatalog, GeneratedImages(attachments, httpClients), memories, skills, applicationScope, deviceLock,
    )

    private val incognitoConversations = ConversationRunner(
        incognitoChats, settings, completions, systemPrompt, tools, incognitoAttachments, approvals, prompts,
        modelCatalog, GeneratedImages(incognitoAttachments, httpClients), memories, skills, applicationScope, deviceLock, incognito = true,
    )

    fun chatSpace(incognito: Boolean): ChatSpace =
        if (incognito) ChatSpace(incognitoChats, incognitoConversations, incognitoAttachments) else ChatSpace(chats, conversations, attachments)

    init {
        applicationScope.launch {
            settings.settings.map { it.tools.mcpServers }.distinctUntilChanged().collect(mcp::sync)
        }
        applicationScope.launch {
            settings.settings.map { it.tools.subagents.atOnce }.distinctUntilChanged().collect { phoneControl.screens.limit = it + 1 }
        }
        applicationScope.launch {
            settings.settings.map { it.tools.phoneUse }.distinctUntilChanged().collect { phoneUse ->
                phoneControl.session.settings.value = phoneUse
                if (!phoneUse.hasBackground || phoneUse.power != phoneServer.power) phoneControl.screens.closeAll()
                phoneServer.use(phoneUse.power)
            }
        }
        applicationScope.launch {
            conversations.drafts.collect { drafts ->
                drafts.forEach { (chatId, draft) ->
                    val awaiting = draft.toolCalls.firstOrNull { it.id == draft.awaitingCallId }
                    if (awaiting != null && !phoneControl.isSentToBackground(chatId) && awaiting.drivesPhone(phoneControl.session.settings.value)) phoneControl.session.begin(chatId)
                }
                val active = phoneControl.session.chatId.value
                if (active != null && active !in drafts) phoneControl.session.end()
                phoneControl.forgetSentToBackground(keep = drafts.keys + incognitoConversations.drafts.value.keys)
            }
        }
        listOf(chatSpace(incognito = false), chatSpace(incognito = true)).forEach { space ->
            space.runner.subagents.lastPicture = { chatId -> lastPicture(chatId, space.attachments) }
            applicationScope.launch { ScreenKeeper(phoneControl.screens, space.runner, space.chats).run() }
        }
        listOf(conversations, incognitoConversations).forEach { runner ->
            applicationScope.launch {
                runner.activity.map { it.isNotEmpty() }.distinctUntilChanged().collect { busy ->
                    if (busy) withContext(Dispatchers.Main) { BackgroundWorkService.start(appContext) }
                }
            }
        }
        applicationScope.launch(Dispatchers.IO) { incognitoDirectory.deleteRecursively() }
    }

    private suspend fun lastPicture(chatId: String, store: AttachmentStore): Attachment? {
        val screens = phoneControl.screens
        val frame = screens.open.value[chatId]?.preview() ?: screens.lastFrames.value[chatId] ?: return null
        val jpeg = ByteArrayOutputStream().also { frame.compress(Bitmap.CompressFormat.JPEG, PICTURE_QUALITY, it) }.toByteArray()
        return store.importBytes("screen.jpg", jpeg, forModel = true)
    }

    private companion object {
        const val PICTURE_QUALITY = 85
        const val FILE_STAGING_DIR = "file-staging"
        const val UPLOADS_DIR = "uploads"
        const val REVISIONS_DIR = "revisions"
        const val MODEL_CATALOG_DIR = "model-catalog"
        const val RECAP_DIR = "recap"
        const val SKILLS_DIR = "skills"
        const val INCOGNITO_DIR = "incognito"
    }
}

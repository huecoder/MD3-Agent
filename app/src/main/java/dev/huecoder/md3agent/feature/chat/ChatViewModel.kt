package dev.huecoder.md3agent.feature.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.conversation.ApprovalDecision
import dev.huecoder.md3agent.conversation.ConversationRunner
import dev.huecoder.md3agent.conversation.NoModelConfiguredException
import dev.huecoder.md3agent.conversation.StreamingDraft
import dev.huecoder.md3agent.conversation.ToolApprovals
import dev.huecoder.md3agent.conversation.PendingPrompt
import dev.huecoder.md3agent.conversation.PromptAnswer
import dev.huecoder.md3agent.conversation.QueuedMessage
import dev.huecoder.md3agent.conversation.UserPrompts
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.attachments.AttachmentStore
import dev.huecoder.md3agent.data.attachments.AttachmentTooLargeException
import dev.huecoder.md3agent.data.changes.ChangeDirection
import dev.huecoder.md3agent.data.changes.ChangeOutcome
import dev.huecoder.md3agent.data.changes.ChangePlan
import dev.huecoder.md3agent.data.changes.ChangeRollback
import dev.huecoder.md3agent.data.changes.DiffLine
import dev.huecoder.md3agent.data.changes.FileChange
import dev.huecoder.md3agent.data.changes.FileHistory
import dev.huecoder.md3agent.data.changes.ReplyChanges
import dev.huecoder.md3agent.data.chat.ChatBranch
import dev.huecoder.md3agent.data.chat.ChatLook
import dev.huecoder.md3agent.data.chat.ChatRepository
import dev.huecoder.md3agent.data.db.ChatEntity
import dev.huecoder.md3agent.data.db.selection
import dev.huecoder.md3agent.data.files.ViewableFile
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentSettings
import dev.huecoder.md3agent.data.settings.AttachMenuStyle
import dev.huecoder.md3agent.data.settings.ChangesStyle
import dev.huecoder.md3agent.data.settings.ChatHeaderStyle
import dev.huecoder.md3agent.data.settings.ChatSettings
import dev.huecoder.md3agent.data.settings.ContextDisplay
import dev.huecoder.md3agent.data.settings.HeaderDecoration
import dev.huecoder.md3agent.data.models.ModelCatalog
import dev.huecoder.md3agent.data.settings.ModelSelection
import dev.huecoder.md3agent.llm.models.ModelFamily
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.data.settings.SpeakReplies
import dev.huecoder.md3agent.data.settings.TypingStyle
import dev.huecoder.md3agent.data.settings.VoiceSettings
import dev.huecoder.md3agent.ui.text.UiText
import dev.huecoder.md3agent.voice.ReplySpeaker
import dev.huecoder.md3agent.voice.SpeechSynthesizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.io.IOException

data class ChatUiState(
    val chatId: String? = null,
    val title: UiText = NEW_CHAT_TITLE,
    val agentId: String? = null,
    val agentName: String = AgentProfile.DEFAULT_AGENT_NAME,
    val modelId: String? = null,
    val selection: ModelSelection? = null,
    val modelFamily: ModelFamily? = null,
    val modelName: String? = null,
    val messages: List<ChatItem> = emptyList(),
    val showTokenUsage: Boolean = false,
    val showContext: Boolean = false,
    val attachMenu: AttachMenuStyle = AttachMenuStyle.COMPACT,
    val changesStyle: ChangesStyle = ChangesStyle.COMPACT,
    val header: ChatHeaderStyle = ChatHeaderStyle.COMPACT,
    val decoration: HeaderDecoration = HeaderDecoration.OFF,
    val contextDisplay: ContextDisplay = ContextDisplay.NUMBERS,
    val contextTokens: Int? = null,
    val contextLimit: Int = ContextMeter.DEFAULT_LIMIT,
    val customContextLimit: Int? = null,
    val typing: TypingStyle = TypingStyle(),
    val isStreaming: Boolean = false,
    val queued: List<QueuedMessage> = emptyList(),
    val pendingAttachments: List<Attachment> = emptyList(),
    val isImporting: Boolean = false,
    val look: ChatLook = ChatLook.Default,
    val focusItemId: String? = null,
    val incognito: Boolean = false,
    val blockScreenshots: Boolean = false,
    val compactSuggestAt: Int = 0,
    val isCompacting: Boolean = false,
    val canSpeak: Boolean = false,
    val compactOffer: Int? = null,
    val parentChatId: String? = null,
) {
    val isStarted: Boolean get() = chatId != null

    val context: ContextMeter? get() = contextTokens?.takeIf { showContext }?.let { ContextMeter(it, contextLimit, customContextLimit) }

    fun canSend(text: String): Boolean = (text.isNotBlank() || pendingAttachments.isNotEmpty()) && !isImporting

    companion object {
        val NEW_CHAT_TITLE = UiText.Resource(R.string.home_new_chat)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    initialChatId: String?,
    focusMessageId: String?,
    private val chats: ChatRepository,
    private val runner: ConversationRunner,
    private val attachments: AttachmentStore,
    private val approvals: ToolApprovals,
    private val prompts: UserPrompts,
    private val settings: SettingsRepository,
    private val catalog: ModelCatalog,
    private val appScope: CoroutineScope,
    synthesizers: (VoiceSettings, AgentProfile) -> SpeechSynthesizer,
    private val screenNote: () -> String? = { null },
    private val incognito: Boolean = false,
    private val history: FileHistory? = null,
    private val rollback: ChangeRollback? = null,
    private val draftPersistence: Boolean = true,
    private val viewOnly: Boolean = false,
) : ViewModel() {
    private val chatId = MutableStateFlow(initialChatId)
    private val pendingFocus = MutableStateFlow(focusMessageId)
    private val _errors = MutableStateFlow<UiText?>(null)
    private val _speechError = MutableStateFlow<String?>(null)
    private val pending = MutableStateFlow(PendingAttachments(items = restoredAttachments(initialChatId)))
    private var draftText = if (draftPersistence) chats.draft(initialChatId).text else ""
    private var draftHandedOff = false
    private val pendingSelection = MutableStateFlow<ModelSelection?>(null)
    private val earlierPages = MutableStateFlow(0)
    private val offerDismissed = MutableStateFlow(false)
    private val pendingAgentId = MutableStateFlow<String?>(null)

    val errors: StateFlow<UiText?> = _errors.asStateFlow()

    val speechError: StateFlow<String?> = _speechError.asStateFlow()

    private val appSettings = settings.settings
    private val voice = appSettings.map { it.voice }.stateIn(viewModelScope, SharingStarted.Eagerly, VoiceSettings())
    private val agents = appSettings.map { it.agents }.stateIn(viewModelScope, SharingStarted.Eagerly, AgentSettings())
    private val speaker = ReplySpeaker(viewModelScope) { synthesizers(voice.value, agents.value.forChat(state.value.agentId)) }
    private val narration = ReplyNarration(speaker)
    private var inputFromVoice = false

    val speakingId: StateFlow<String?> = speaker.speakingId

    val pendingPrompt: StateFlow<PendingPrompt?> = combine(chatId, prompts.pending) { id, asked -> id?.let(asked::get) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val state: StateFlow<ChatUiState> = chatId
        .flatMapLatest { id ->
            if (id == null) {
                combine(appSettings, pendingSelection, pendingAgentId) { current, chosen, chosenAgentId ->
                    val agent = current.agents.resolve(chosenAgentId)
                    ChatUiState(agentId = agent.id, agentName = agent.name).withChatSettings(current.chat).withSelection(chosen ?: current.activeSelection, current.chat)
                }
            } else {
                val rounds = RoundCache()
                val draft = runner.drafts.map { it[id] }.distinctUntilChanged().paced(DRAFT_INTERVAL_MS)
                combine(chats.observeChat(id), chats.observeBranch(id), draft, appSettings, pendingFocus) { chat, branch, live, current, focus ->
                    val agent = current.agents.forChat(chat?.agentId)
                    buildState(id, chat, branch, live, focus, rounds)
                        .copy(agentId = agent.id, agentName = agent.name)
                        .withChatSettings(current.chat)
                        .copy(canSpeak = current.voice.hasProviders)
                        .withSelection(chat?.selection ?: current.activeSelection, current.chat)
                }
            }
        }
        .combine(runner.queues) { state, queues -> state.copy(queued = queues[state.chatId].orEmpty().filterNot { it.isReport }) }
        .combine(runner.compacting) { state, busy -> state.copy(isCompacting = state.chatId in busy) }
        .combine(earlierPages) { state, pages ->
            val shown = ChatTimeline.paginate(state.messages, pages, state.focusItemId)
            state.copy(messages = if (state.isCompacting) shown + ChatItem.Compaction(COMPACTING_ID, null, null) else shown)
        }
        .flowOn(Dispatchers.Default)
        .combine(offerDismissed) { state, dismissed -> state.withOffer(dismissed) }
        .combine(pending) { state, attached -> state.copy(pendingAttachments = attached.items, isImporting = attached.importing > 0, incognito = incognito) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatUiState(chatId = initialChatId))

    val changes: StateFlow<Map<String, ReplyChanges>> = chatId
        .flatMapLatest { id ->
            val log = history
            if (id == null || log == null) {
                flowOf(emptyMap())
            } else {
                combine(state.map { replyCallIds(it.messages) }.distinctUntilChanged(), log.observe(id)) { calls, revisions -> log.replyChanges(calls, revisions) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    val subagents: StateFlow<List<SubagentUi>> = chatId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else combine(chats.observeSubagents(id), runner.subagents.live, runner.drafts.paced(DRAFT_INTERVAL_MS), prompts.pending) { rows, live, drafts, asked ->
                SubagentList.build(rows, live, drafts, asked.keys)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val isLiveSubagent: StateFlow<Boolean> = combine(chatId, runner.subagents.live, runner.drafts) { id, live, drafts -> id != null && (id in live || id in drafts) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    fun stopSubagent(id: String) {
        if (!runner.subagents.stop(id)) runner.cancel(id)
    }

    fun stopSubagents() {
        chatId.value?.let(runner.subagents::stopAll)
    }

    fun stopSelf() {
        chatId.value?.let(::stopSubagent)
    }

    fun respondToSubagent(subagent: SubagentUi, decision: ApprovalDecision) {
        subagent.approval?.let { approvals.respond(subagent.id, it.id, decision) }
    }

    private fun replyCallIds(messages: List<ChatItem>): Map<String, Set<String>> =
        messages.filterIsInstance<ChatItem.Reply>().associate { reply -> reply.id to reply.callIds() }.filterValues { it.isNotEmpty() }

    suspend fun diffOf(change: FileChange): List<DiffLine>? = history?.diff(change)

    suspend fun planChanges(files: List<FileChange>, direction: ChangeDirection): List<ChangePlan> =
        rollback?.plan(files, direction, fileScope()).orEmpty()

    suspend fun applyChanges(plans: List<ChangePlan>, overwrite: Set<String>, direction: ChangeDirection) {
        val outcomes = rollback?.apply(plans, overwrite, direction, fileScope()).orEmpty()
        reportUnfinished(outcomes)
    }

    private suspend fun fileScope() = settings.current().tools.access.files

    private fun reportUnfinished(outcomes: List<ChangeOutcome>) {
        val unfinished = outcomes.count { it !is ChangeOutcome.Done }
        if (unfinished > 0) _errors.value = UiText.Resource(R.string.changes_not_restored, listOf(unfinished))
    }

    suspend fun changesAfter(messageId: String): ReplyChanges? {
        val id = chatId.value ?: return null
        val log = history ?: return null
        val callIds = state.value.messages.dropWhile { it.id != messageId }.drop(1)
            .filterIsInstance<ChatItem.Reply>().flatMap { it.callIds() }.toSet()
        if (callIds.isEmpty()) return null
        return log.replyChanges(mapOf(AFTER_EDIT to callIds), log.observe(id).first())[AFTER_EDIT]
    }

    private suspend fun undoFilesAfter(messageId: String) {
        val live = changesAfter(messageId)?.files.orEmpty().filterNot { it.rolledBack }
        if (live.isEmpty()) return
        applyChanges(planChanges(live, ChangeDirection.UNDO), emptySet(), ChangeDirection.UNDO)
    }

    fun revert(messageId: String, restoreFiles: Boolean, onReverted: (String) -> Unit) {
        val id = chatId.value ?: return
        val message = state.value.messages.firstOrNull { it.id == messageId } as? ChatItem.User ?: return
        viewModelScope.launch {
            runner.cancelAndWait(id)
            if (restoreFiles) undoFilesAfter(messageId)
            chats.revertBefore(id, messageId)
            pending.update { it.copy(items = it.items + message.attachments) }
            persistDraft()
            onReverted(message.content)
        }
    }

    init {
        viewModelScope.launch {
            state.map { it.messages.lastOrNull() as? ChatItem.Reply }.filterNotNull().distinctUntilChanged().collect(narration::onLatest)
        }
        viewModelScope.launch {
            speaker.failures.collect { _speechError.value = it }
        }
        viewModelScope.launch {
            runner.compactFailures.collect { if (it.chatId == chatId.value) _errors.value = UiText.Resource(R.string.chat_compact_failed, listOf(it.reason)) }
        }
    }

    fun compact() {
        val id = chatId.value ?: return
        if (state.value.isStreaming || state.value.isCompacting) return
        runner.compact(id)
    }

    fun dismissCompactOffer() {
        offerDismissed.value = true
    }

    fun loadEarlier() = earlierPages.update { it + 1 }

    private fun ChatUiState.withOffer(dismissed: Boolean) = copy(
        compactOffer = contextTokens?.takeIf { used ->
            isStarted && !dismissed && !isStreaming && !isCompacting && compactSuggestAt > 0 && used >= compactSuggestAt
        },
    )

    fun noteDictation() {
        inputFromVoice = true
    }

    fun send(text: String) {
        val current = pending.value
        if ((text.isBlank() && current.items.isEmpty()) || current.importing > 0) return
        val attached = pending.value.items
        pending.update { it.copy(items = emptyList()) }
        if (shouldNarrate(fromVoice = inputFromVoice)) narration.arm(latestReplyId())
        inputFromVoice = false
        viewModelScope.launch {
            val id = chatId.value
            try {
                if (id == null) {
                    chatId.value = runner.startChat(text, attached, pendingSelection.value, state.value.agentId, screenNote()).id
                } else {
                    runner.send(id, text, attached)
                }
            } catch (e: NoModelConfiguredException) {
                pending.update { it.copy(items = attached + it.items) }
                persistDraft()
                _errors.value = UiText.Resource(R.string.chat_error_no_model)
            }
        }
    }

    fun edit(messageId: String, text: String, undoFiles: Boolean = false) {
        val id = chatId.value ?: return
        if (pending.value.importing > 0) return
        val added = pending.value.items
        pending.update { it.copy(items = emptyList()) }
        if (shouldNarrate(fromVoice = inputFromVoice)) narration.arm(latestReplyId())
        inputFromVoice = false
        viewModelScope.launch {
            if (undoFiles) undoFilesAfter(messageId)
            runner.edit(id, messageId, text, added)
        }
    }

    fun selectVersion(messageId: String) {
        val id = chatId.value ?: return
        viewModelScope.launch { chats.selectVersion(id, messageId) }
    }

    suspend fun contextBreakdown(): ContextBreakdown? {
        val id = chatId.value ?: return null
        val used = state.value.contextTokens ?: return null
        return runner.previewPrompt(id)?.let { ContextBreakdown.of(it.turns, it.tools, used) }
    }

    fun setContextWindow(tokens: Int?) {
        val selection = state.value.selection ?: return
        appScope.launch { settings.updateChat { it.withContextWindow(selection, tokens) } }
    }

    fun fork(reply: ChatItem.Reply, title: String, onForked: (String) -> Unit) {
        val id = chatId.value ?: return
        viewModelScope.launch { chats.fork(id, reply.id, title)?.let { onForked(it.id) } }
    }

    fun draft(): String = draftText

    fun saveDraft(text: String) {
        draftText = text
        draftHandedOff = true
        chats.saveDraft(chatId.value, draftText, pending.value.items)
    }

    private fun persistDraft() {
        if (draftPersistence) chats.saveDraft(chatId.value, draftText, pending.value.items)
    }

    private fun restoredAttachments(id: String?): List<Attachment> =
        if (draftPersistence) chats.draft(id).attachments.filter { attachments.file(it).exists() } else emptyList()

    fun rename(title: String) {
        val id = chatId.value ?: return
        viewModelScope.launch { chats.renameByUser(id, title) }
    }

    fun setLook(look: ChatLook) {
        val id = chatId.value ?: return
        viewModelScope.launch { chats.setLook(id, look) }
    }

    fun delete() {
        if (incognito) return
        val id = chatId.value ?: return
        runner.abandon(id)
        appScope.launch { chats.trash(setOf(id)) }
    }

    fun selectModel(selection: ModelSelection) {
        val id = chatId.value
        if (id == null) pendingSelection.value = selection else viewModelScope.launch { chats.setModel(id, selection) }
        appScope.launch { settings.setActiveSelection(selection) }
    }

    fun selectAgent(agentId: String) {
        val id = chatId.value
        if (id == null) pendingAgentId.value = agentId else viewModelScope.launch { chats.setAgent(id, agentId) }
    }

    private fun ChatUiState.withChatSettings(chat: ChatSettings) = copy(
        showTokenUsage = chat.showTokenUsage,
        showContext = chat.showContext,
        attachMenu = chat.attachMenu,
        changesStyle = chat.changesStyle,
        header = chat.header,
        decoration = chat.decoration,
        contextDisplay = chat.contextDisplay,
        typing = chat.typing,
        blockScreenshots = chat.blockIncognitoScreenshots,
        compactSuggestAt = chat.compactSuggestAt,
    )

    private suspend fun ChatUiState.withSelection(selection: ModelSelection?, chat: ChatSettings): ChatUiState {
        if (selection == null) return this
        val info = catalog.infoLoaded(selection.providerId, selection.modelId)
        val customLimit = chat.contextWindow(selection)
        return copy(
            selection = selection,
            modelId = selection.modelId,
            modelFamily = info.family,
            modelName = info.displayName,
            contextLimit = ContextMeter.limitFor(customLimit ?: info.contextLength),
            customContextLimit = customLimit,
        )
    }

    fun attach(uris: List<Uri>): Job = attachAll(uris) { attachments.import(it) }

    fun attachFiles(files: List<ViewableFile>): Job =
        attachAll(files) { attachments.importLocal(it.file, forModel = true, name = it.name, mimeType = it.mimeType) }

    fun attachScreenshot(jpeg: ByteArray): Job {
        val stale = pending.value.items.filter { it.name == SCREENSHOT_NAME }
        if (stale.isNotEmpty()) {
            pending.update { it.copy(items = it.items - stale.toSet()) }
            viewModelScope.launch { attachments.delete(stale) }
        }
        return attachAll(listOf(jpeg)) { attachments.importBytes(SCREENSHOT_NAME, it, forModel = true) }
    }

    private fun <T> attachAll(sources: List<T>, importer: suspend (T) -> Attachment): Job {
        sources.forEach { pending.update { it.copy(importing = it.importing + 1) } }
        return viewModelScope.launch {
            sources.map { source -> launch { attachOne(source, importer) } }.joinAll()
        }
    }

    private suspend fun <T> attachOne(source: T, importer: suspend (T) -> Attachment) {
        try {
            val attachment = importer(source)
            pending.update { it.copy(items = it.items + attachment) }
            persistDraft()
        } catch (e: AttachmentTooLargeException) {
            _errors.value = UiText.Resource(R.string.chat_attachment_too_large, listOf(e.limitMb))
        } catch (e: IOException) {
            _errors.value = UiText.Resource(R.string.chat_attachment_failed)
        } catch (e: SecurityException) {
            _errors.value = UiText.Resource(R.string.chat_attachment_failed)
        } catch (e: IllegalArgumentException) {
            _errors.value = UiText.Resource(R.string.chat_attachment_image_unreadable)
        } finally {
            pending.update { it.copy(importing = it.importing - 1) }
        }
    }

    fun removeAttachment(attachment: Attachment) {
        pending.update { it.copy(items = it.items - attachment) }
        persistDraft()
        viewModelScope.launch { attachments.delete(listOf(attachment)) }
    }

    fun stop() {
        chatId.value?.let(runner::interrupt)
        stopSpeaking()
    }

    fun recallQueued(messageId: String): String? {
        val message = chatId.value?.let { runner.withdraw(it, messageId) } ?: return null
        pending.update { it.copy(items = message.attachments + it.items) }
        persistDraft()
        return message.text
    }

    fun discardQueued(messageId: String) {
        val message = chatId.value?.let { runner.withdraw(it, messageId) } ?: return
        viewModelScope.launch { attachments.delete(message.attachments) }
    }

    fun answerPrompt(prompt: PendingPrompt, answer: PromptAnswer) = prompts.answer(prompt.id, answer)

    fun respondToApproval(call: ToolCallUi, decision: ApprovalDecision) {
        chatId.value?.let { approvals.respond(it, call.id, decision) }
    }

    fun regenerate(reply: ChatItem.Reply) {
        if (shouldNarrate(fromVoice = false)) narration.arm(latestReplyId())
        viewModelScope.launch { runner.regenerate(reply.anchor) }
    }

    fun continueReply() {
        val id = chatId.value ?: return
        if (shouldNarrate(fromVoice = false)) narration.arm(latestReplyId())
        runner.continueReply(id)
    }

    fun toggleSpeech(reply: ChatItem.Reply) {
        if (speakingId.value == reply.id) return stopSpeaking()
        narration.disarm()
        speaker.speak(reply.id, reply.spokenText())
    }

    private fun stopSpeaking() {
        narration.disarm()
        speaker.stop()
    }

    private fun shouldNarrate(fromVoice: Boolean) = when (voice.value.speakReplies) {
        SpeakReplies.NEVER -> false
        SpeakReplies.AFTER_VOICE_INPUT -> fromVoice
        SpeakReplies.ALWAYS -> true
    }

    private fun latestReplyId(): String? = (state.value.messages.lastOrNull() as? ChatItem.Reply)?.id

    fun consumeError() {
        _errors.value = null
    }

    fun consumeSpeechError() {
        _speechError.value = null
    }

    private fun buildState(id: String, chat: ChatEntity?, branch: ChatBranch, draft: StreamingDraft?, focus: String?, rounds: RoundCache): ChatUiState {
        val items = ChatTimeline.build(branch.messages, draft, branch.versions, rounds)
        return ChatUiState(
            chatId = id,
            title = chat?.title?.let(UiText::Raw) ?: ChatUiState.NEW_CHAT_TITLE,
            modelId = chat?.modelId,
            look = chat?.let { ChatLook.of(it.iconKey, it.colorKey, it.shapeKey) } ?: ChatLook.Default,
            messages = items,
            contextTokens = ContextMeter.usedBy(branch.messages),
            parentChatId = chat?.parentChatId,
            isStreaming = draft != null,
            focusItemId = focus?.let { ChatTimeline.itemFor(it, branch.messages, items) },
        )
    }

    fun focusShown() {
        pendingFocus.value = null
    }

    override fun onCleared() {
        speaker.stop()
        if (viewOnly) return
        if (incognito) discardIncognito()
        else if (!draftPersistence && !draftHandedOff) discardPendingAttachments()
    }

    private fun discardPendingAttachments() {
        val unsent = pending.value.items
        if (unsent.isNotEmpty()) appScope.launch { attachments.delete(unsent) }
    }

    private fun discardIncognito() {
        val id = chatId.value
        val unsent = pending.value.items
        appScope.launch {
            if (id != null) {
                runner.subagents.stopAll(id)
                runner.cancelAndWait(id)
                chats.deleteForever(setOf(id))
            }
            attachments.delete(unsent)
        }
    }

    private data class PendingAttachments(val items: List<Attachment> = emptyList(), val importing: Int = 0)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val DRAFT_INTERVAL_MS = 32L
        const val COMPACTING_ID = "compacting"
        const val AFTER_EDIT = "after-edit"
        const val SCREENSHOT_NAME = "screenshot.jpg"
    }
}

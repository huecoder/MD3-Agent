package dev.huecoder.md3agent.conversation

import dev.huecoder.md3agent.ui.text.QuoteMarks
import android.util.Log
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.attachments.AttachmentContent
import dev.huecoder.md3agent.data.attachments.AttachmentStore
import dev.huecoder.md3agent.data.chat.ChatRepository
import dev.huecoder.md3agent.data.db.ChatEntity
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AppSettings
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.data.settings.ToolPermission
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ChatCompletionClient
import dev.huecoder.md3agent.llm.ChatTurn
import dev.huecoder.md3agent.llm.CompletionOptions
import dev.huecoder.md3agent.llm.models.ModelFamily
import dev.huecoder.md3agent.prompt.PromptLayer
import dev.huecoder.md3agent.llm.models.ModelInfo
import dev.huecoder.md3agent.llm.models.ModelOutput
import dev.huecoder.md3agent.llm.models.ReasoningEffort
import dev.huecoder.md3agent.data.models.ModelCatalog
import dev.huecoder.md3agent.data.settings.ModelSelection
import dev.huecoder.md3agent.llm.CompletionEvent
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.isOfficialOpenAi
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.llm.ReasoningBlock
import dev.huecoder.md3agent.llm.STREAM_LOG_TAG
import dev.huecoder.md3agent.llm.ReasoningTrace
import dev.huecoder.md3agent.llm.ToolCall
import dev.huecoder.md3agent.llm.ToolCallAccumulator
import dev.huecoder.md3agent.llm.TokenUsage
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.llm.carriesReasoning
import dev.huecoder.md3agent.llm.promptFingerprint
import dev.huecoder.md3agent.llm.rejectsReplayedReasoning
import dev.huecoder.md3agent.llm.withoutReasoning
import dev.huecoder.md3agent.prompt.SystemPromptRenderer
import dev.huecoder.md3agent.tools.ToolContext
import dev.huecoder.md3agent.tools.ToolOutcome
import dev.huecoder.md3agent.tools.ToolRegistry
import dev.huecoder.md3agent.tools.system.BackgroundCommands
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import dev.huecoder.md3agent.data.memory.MemoryStore
import dev.huecoder.md3agent.skills.Skill
import dev.huecoder.md3agent.skills.SkillStore
import dev.huecoder.md3agent.tools.UseSkillTool

class ConversationRunner(
    private val chats: ChatRepository,
    private val settings: SettingsRepository,
    private val completions: ChatCompletionClient,
    private val systemPrompt: SystemPromptRenderer,
    private val tools: ToolRegistry,
    private val attachments: AttachmentStore,
    private val approvals: ToolApprovals,
    private val prompts: UserPrompts,
    private val catalog: ModelCatalog,
    private val generatedImages: GeneratedImages,
    private val memories: MemoryStore,
    private val skills: SkillStore,
    private val scope: CoroutineScope,
    private val gate: ToolGate = ToolGate.Open,
    private val incognito: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val jobs = ConcurrentHashMap<String, Job>()
    private val unlockedRuns = ConcurrentHashMap<String, Job>()
    private val titler = ChatTitler(chats, completions, catalog)
    private val _drafts = MutableStateFlow<Map<String, StreamingDraft>>(emptyMap())
    private val queueLock = Any()
    private val _queues = MutableStateFlow<Map<String, List<QueuedMessage>>>(emptyMap())
    private val background = BackgroundCommands(scope)

    private val _compacting = MutableStateFlow<Set<String>>(emptySet())
    private val _compactFailures = MutableSharedFlow<CompactFailure>(extraBufferCapacity = 1)

    val drafts: StateFlow<Map<String, StreamingDraft>> = _drafts.asStateFlow()

    val compacting: StateFlow<Set<String>> = _compacting.asStateFlow()

    val compactFailures: SharedFlow<CompactFailure> = _compactFailures.asSharedFlow()

    val queues: StateFlow<Map<String, List<QueuedMessage>>> = _queues.asStateFlow()

    val activity: Flow<Map<String, ChatActivity>> = combine(_drafts, prompts.pending, background.running) { drafts, asked, backgrounded ->
        (drafts.keys + backgrounded).associateWith { chatId ->
            if (drafts[chatId]?.awaitingCallId != null || chatId in asked) ChatActivity.NEEDS_INPUT else ChatActivity.WORKING
        }
    }.distinctUntilChanged()

    init {
        scope.launch { chats.recoverInterruptedStreams() }
        scope.launch { background.finished.collect(::receiveBackgroundReport) }
    }

    private suspend fun receiveBackgroundReport(report: BackgroundCommands.Report) {
        if (chats.chat(report.chatId) != null) send(report.chatId, report.text, emptyList())
    }

    suspend fun startChat(
        text: String,
        attached: List<Attachment>,
        selection: ModelSelection? = null,
        agentId: String? = null,
        screenNote: String? = null,
    ): ChatEntity {
        val current = settings.current()
        val chosen = selection ?: current.activeSelection ?: throw NoModelConfiguredException()
        val chat = chats.createChat(titleFrom(text, attached), chosen, current.agent(agentId).id)
        send(chat.id, text, attached, screenNote)
        return chat
    }

    suspend fun send(chatId: String, text: String, attached: List<Attachment>, screenNote: String? = null) {
        if (enqueueIfBusy(chatId, QueuedMessage(UUID.randomUUID().toString(), text.trim(), attached))) return
        chats.appendUserMessage(chatId, text.trim(), attached, systemPrompt.contextNote(withSkillNote(text, screenNote)))
        launchReply(chatId)
    }

    fun withdraw(chatId: String, messageId: String): QueuedMessage? = synchronized(queueLock) {
        val queued = _queues.value[chatId].orEmpty()
        val message = queued.firstOrNull { it.id == messageId } ?: return null
        setQueue(chatId, queued - message)
        message
    }

    private fun enqueueIfBusy(chatId: String, message: QueuedMessage): Boolean = synchronized(queueLock) {
        if (!jobs.containsKey(chatId)) return false
        setQueue(chatId, _queues.value[chatId].orEmpty() + message)
        true
    }

    private fun takeQueue(chatId: String, release: Job? = null): List<QueuedMessage> = synchronized(queueLock) {
        val queued = _queues.value[chatId].orEmpty()
        if (queued.isNotEmpty()) setQueue(chatId, emptyList()) else if (release != null) jobs.remove(chatId, release)
        queued
    }

    private fun setQueue(chatId: String, messages: List<QueuedMessage>) =
        _queues.update { if (messages.isEmpty()) it - chatId else it + (chatId to messages) }

    private suspend fun appendQueued(chatId: String, queued: List<QueuedMessage>) =
        queued.forEach { chats.appendUserMessage(chatId, it.text, it.attachments, systemPrompt.contextNote(withSkillNote(it.text, null))) }

    private fun deliverQueuedLater(chatId: String, queued: List<QueuedMessage>) {
        if (queued.isEmpty()) return
        scope.launch {
            appendQueued(chatId, queued)
            launchReply(chatId)
        }
    }

    private suspend fun withSkillNote(text: String, screenNote: String?): String? {
        val invoked = skills.invoked(text)?.takeIf { tools.permission(UseSkillTool.NAME, settings.current().tools) != ToolPermission.OFF }
        val note = invoked?.let { "The user invoked the skill \"${it.name}\" with a slash command. Call use_skill with this name first and follow its instructions." }
        return listOfNotNull(screenNote, note).joinToString("\n").ifEmpty { null }
    }

    suspend fun edit(chatId: String, messageId: String, text: String, added: List<Attachment>) {
        chats.editUserMessage(messageId, text, added) ?: return
        launchReply(chatId)
    }

    suspend fun regenerate(assistantMessage: MessageEntity) {
        cancel(assistantMessage.chatId)
        val history = chats.history(assistantMessage.chatId)
        val prompt = history.lastOrNull { it.role == MessageRole.USER && it.createdAt < assistantMessage.createdAt } ?: return
        chats.truncateAfter(prompt)
        launchReply(assistantMessage.chatId)
    }

    fun continueReply(chatId: String) = launchReply(chatId, resuming = true)

    fun compact(chatId: String) {
        val job = scope.launch(start = CoroutineStart.LAZY) { runCompaction(chatId) }
        if (jobs.putIfAbsent(chatId, job) != null) return job.cancel()
        job.invokeOnCompletion { jobs.remove(chatId, job) }
        job.start()
    }

    private suspend fun runCompaction(chatId: String) {
        _compacting.update { it + chatId }
        try {
            summarize(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _compactFailures.tryEmit(CompactFailure(chatId, e.message ?: e.javaClass.simpleName))
        } finally {
            _compacting.update { it - chatId }
            deliverQueuedLater(chatId, takeQueue(chatId))
        }
    }

    private suspend fun summarize(chatId: String) {
        val current = settings.current()
        val model = resolveModel(chatId, current) ?: throw IllegalStateException(NO_MODEL_SELECTED)
        val agent = current.agents.forChat(chats.chat(chatId)?.agentId)
        val toolSettings = agent.tools(current.tools)
        tools.awaitReady()
        val info = catalog.infoLoaded(model.provider.id, model.modelId)
        val history = Compaction.effective(chats.history(chatId))
        check(history.any { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }) { "Nothing to compact yet" }
        val turns = buildTurns(agent, toolSettings, history, continuing = "", family = info.family) + ChatTurn(ChatTurn.Role.USER, Compaction.INSTRUCTION)
        val options = CompletionOptions(
            reasoningEffort = null,
            reasoningControl = info.traits.reasoningControl,
            output = info.traits.output,
            explicitCaching = info.family == ModelFamily.CLAUDE,
            nativeImageTool = false,
        )
        val summary = StringBuilder()
        var usage: TokenUsage? = null
        streamResilient(model, turns, toolSpecsFor(info, toolSettings), options).collect { event ->
            when (event) {
                is CompletionEvent.ContentDelta -> summary.append(event.text)
                is CompletionEvent.Usage -> usage = event.usage.pricedWith(info.pricing)
                else -> Unit
            }
        }
        val text = summary.toString().trim()
        check(text.isNotEmpty()) { "The model returned an empty summary" }
        chats.appendCompaction(chatId, model.modelId, text, usage ?: estimatedUsage(turns, text))
    }

    private fun estimatedUsage(turns: List<ChatTurn>, summary: String) =
        TokenUsage(turns.sumOf { it.content.length } / CHARS_PER_TOKEN, summary.length / CHARS_PER_TOKEN)

    fun cancel(chatId: String) {
        takeQueue(chatId)
        jobs.remove(chatId)?.cancel()
    }

    fun interrupt(chatId: String) {
        val queued = takeQueue(chatId)
        jobs.remove(chatId)?.cancel()
        deliverQueuedLater(chatId, queued)
    }

    suspend fun cancelAndWait(chatId: String) {
        takeQueue(chatId)
        jobs.remove(chatId)?.cancelAndJoin()
    }

    fun cancelAll() {
        jobs.keys.toList().forEach(::cancel)
    }

    private fun launchReply(chatId: String, resuming: Boolean = false) {
        cancel(chatId)
        val job = scope.launch(start = CoroutineStart.LAZY) { generateReply(chatId, resuming) }
        jobs[chatId] = job
        job.invokeOnCompletion { jobs.remove(chatId, job) }
        job.start()
    }

    private suspend fun generateReply(chatId: String, resuming: Boolean) {
        val current = settings.current()
        val model = resolveModel(chatId, current) ?: return chats.save(errorMessage(chatId, NO_MODEL_SELECTED))
        val agent = current.agents.forChat(chats.chat(chatId)?.agentId)
        val toolSettings = agent.tools(current.tools)
        val self = currentCoroutineContext()[Job]
        if (self != null && gate.privateContextAllowed()) unlockedRuns[chatId] = self
        try {
            var failedRound = if (resuming) chats.history(chatId).lastOrNull()?.takeIf(::isFailedRound) else null
            var failures = 0
            while (true) {
                when (val outcome = streamRound(chatId, model, agent, toolSettings, failedRound)) {
                    is RoundOutcome.Failed -> {
                        val plan = retryPlan(outcome.failure, ++failures) ?: return
                        failedRound = outcome.row
                        waitBeforeRetry(chatId, outcome, failures, plan)
                    }
                    is RoundOutcome.Finished -> {
                        failures = 0
                        failedRound = null
                        val answered = outcome.draft.toolCalls.isEmpty()
                        val endsTurn = !answered && runTools(chatId, outcome.draft, toolSettings)
                        val finishing = answered || endsTurn
                        val queued = takeQueue(chatId, release = self.takeIf { finishing })
                        if (queued.isNotEmpty()) {
                            if (self != null && !gate.privateContextAllowed()) unlockedRuns.remove(chatId, self)
                            appendQueued(chatId, queued)
                        } else if (finishing) {
                            if (answered) labelLater(chatId, model, current)
                            return
                        }
                    }
                }
            }
        } finally {
            if (self != null) unlockedRuns.remove(chatId, self)
            _drafts.update { drafts -> if (jobs[chatId].let { it == null || it === self }) drafts - chatId else drafts }
            deliverQueuedLater(chatId, takeQueue(chatId))
        }
    }

    private fun isFailedRound(message: MessageEntity) = message.role == MessageRole.ASSISTANT && message.status == MessageStatus.ERROR

    private suspend fun retryPlan(failure: Exception, attempt: Int): ReplyRetry.Plan? =
        ReplyRetry.plan(failure, attempt)?.takeIf { settings.current().chat.autoRetry }

    private suspend fun waitBeforeRetry(chatId: String, failed: RoundOutcome.Failed, attempt: Int, plan: ReplyRetry.Plan) {
        publish(chatId, failed.draft.copy(retry = RetryWait(attempt, plan.limit, clock() + plan.delayMs, failed.error)))
        delay(plan.delayMs)
    }

    private fun labelLater(chatId: String, model: ResolvedModel, current: AppSettings) {
        if (!incognito && current.chat.autoTitle) scope.launch { titler.labelIfNeeded(chatId, model) }
    }

    private suspend fun streamRound(
        chatId: String,
        model: ResolvedModel,
        agent: AgentProfile,
        toolSettings: ToolSettings,
        resumed: MessageEntity?,
    ): RoundOutcome {
        tools.awaitReady()
        val info = catalog.infoLoaded(model.provider.id, model.modelId)
        val traits = info.traits
        val options = CompletionOptions(
            reasoningEffort = model.reasoningEffort?.takeIf { traits.reasoning },
            reasoningControl = traits.reasoningControl,
            output = traits.output,
            explicitCaching = info.family == ModelFamily.CLAUDE,
            nativeImageTool = model.provider.format == ApiFormat.OPENAI_RESPONSES && model.provider.isOfficialOpenAi,
        )
        val toolSpecs = toolSpecsFor(info, toolSettings)
        val message = resumed?.let { chats.reopen(it, model.modelId) } ?: chats.startAssistantMessage(chatId, model.modelId)
        val written = resumed?.content.orEmpty()
        val turns = buildTurns(agent, toolSettings, chats.history(chatId).filterNot { it.id == message.id }, continuing = written, family = info.family, unlocked = unlockedRuns.containsKey(chatId))
        val prompt = promptFingerprint(turns, toolSpecs)
        val accumulator = ToolCallAccumulator()
        var draft = StreamingDraft(message.id, content = written, reasoning = "", toolCalls = emptyList(), runningCallIds = emptySet(), awaitingCallId = null, usage = null)
        publish(chatId, draft)
        try {
            streamResilient(model, turns, toolSpecs, options).collect { event ->
                draft = when (event) {
                    is CompletionEvent.ContentDelta -> draft.copy(content = draft.content + event.text)
                    is CompletionEvent.ReasoningDelta -> draft.copy(reasoning = draft.reasoning + event.text)
                    is CompletionEvent.ReasoningBlockDone -> draft.copy(reasoningBlocks = draft.reasoningBlocks + event.block)
                    is CompletionEvent.ImageOutput -> draft.copy(images = draft.images + event.url)
                    is CompletionEvent.ToolCallDelta -> draft.copy(toolCalls = accumulator.apply { add(event) }.calls())
                    is CompletionEvent.Finished -> draft
                    is CompletionEvent.Usage -> draft.copy(usage = event.usage.pricedWith(info.pricing))
                }
                publish(chatId, draft)
            }
            persist(message, draft, MessageStatus.COMPLETE, errorText = null, trace = reasoningTrace(model, prompt, draft))
            return RoundOutcome.Finished(draft)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { persist(message, draft, MessageStatus.CANCELLED, errorText = null, trace = reasoningTrace(model, prompt, draft)) }
            throw e
        } catch (e: Exception) {
            val error = ReplyErrors.encode(e)
            return RoundOutcome.Failed(draft, persist(message, draft, MessageStatus.ERROR, errorText = error, trace = null), e, error)
        }
    }

    suspend fun previewPrompt(chatId: String): PromptPreview? {
        val current = settings.current()
        val model = resolveModel(chatId, current) ?: return null
        val agent = current.agents.forChat(chats.chat(chatId)?.agentId)
        val toolSettings = agent.tools(current.tools)
        tools.awaitReady()
        val info = catalog.infoLoaded(model.provider.id, model.modelId)
        return PromptPreview(buildTurns(agent, toolSettings, chats.history(chatId), continuing = "", family = info.family), toolSpecsFor(info, toolSettings))
    }

    private fun toolSpecsFor(info: ModelInfo, toolSettings: ToolSettings): List<ToolSpec> =
        if (info.traits.output == ModelOutput.IMAGE || info.toolUse == false) emptyList() else tools.specs(toolSettings)

    private suspend fun runTools(chatId: String, round: StreamingDraft, toolSettings: ToolSettings): Boolean {
        for (call in round.toolCalls) {
            val outcome = if (isApproved(chatId, round, call, toolSettings)) {
                publish(chatId, round.copy(runningCallIds = setOf(call.id)))
                if (unlockedRuns.containsKey(chatId) || gate.admit(call.name)) tools.run(call, toolSettings, ToolContext(chatId, background, call.id.takeUnless { incognito })) else ToolOutcome.error(LOCKED_REFUSAL)
            } else {
                ToolOutcome.denied()
            }
            chats.appendToolResult(chatId, call.id, outcome.content, outcome.messageStatus, outcome.attachments)
        }
        return round.toolCalls.all(tools::endsTurn)
    }

    private suspend fun isApproved(chatId: String, round: StreamingDraft, call: ToolCall, settings: ToolSettings): Boolean {
        if (tools.permission(call.name, settings) != ToolPermission.ASK || approvals.isAllowedForSession(chatId, call.name)) return true
        publish(chatId, round.copy(awaitingCallId = call.id))
        return approvals.request(chatId, call)
    }

    private suspend fun buildTurns(agent: AgentProfile, toolSettings: ToolSettings, fullHistory: List<MessageEntity>, continuing: String, family: ModelFamily?, unlocked: Boolean = false): List<ChatTurn> {
        val history = Compaction.effective(fullHistory)
        val contents = mutableMapOf<String, AttachmentContent>()
        history.flatMap { Attachment.decode(it.attachmentsJson) }.forEach { attachment ->
            attachments.contentFor(attachment)?.let { contents[attachment.id] = it }
        }
        return TurnAssembler.assemble(systemPrompt.render(
                agent,
                tools.promptNotes(toolSettings),
                if (unlocked || gate.privateContextAllowed()) memories.instant() else emptyList(),
                activeSkills(toolSettings),
                layer = PromptLayer.text(family),
            ), history, contents, continuing)
    }

    private fun activeSkills(toolSettings: ToolSettings): List<Skill> =
        if (tools.permission(UseSkillTool.NAME, toolSettings) == ToolPermission.OFF) emptyList() else skills.enabled()

    private suspend fun resolveModel(chatId: String, current: AppSettings): ResolvedModel? {
        val chat = chats.chat(chatId)
        val chatProvider = current.provider(chat?.providerId)
        if (chatProvider != null && !chat?.modelId.isNullOrBlank()) {
            return ResolvedModel(chatProvider, chat.modelId, chat.reasoningEffort?.let(ReasoningEffort::fromWire))
        }
        val active = current.activeSelection ?: return null
        val provider = current.provider(active.providerId) ?: return null
        return ResolvedModel(provider, active.modelId, active.reasoningEffort)
    }

    private fun streamResilient(model: ResolvedModel, turns: List<ChatTurn>, toolSpecs: List<ToolSpec>, options: CompletionOptions): Flow<CompletionEvent> =
        streamWithReplayFallback(model, turns, toolSpecs, options).retryWhileSilent(onRetry = ::logRetry)

    private fun logRetry(attempt: Int, failure: ProviderException.Network, delayMs: Long) {
        Log.i(STREAM_LOG_TAG, "nothing received yet, retry $attempt in $delayMs ms after ${failure.kind}")
    }

    private fun streamWithReplayFallback(model: ResolvedModel, turns: List<ChatTurn>, toolSpecs: List<ToolSpec>, options: CompletionOptions): Flow<CompletionEvent> =
        completions.stream(model.provider, model.modelId, turns, toolSpecs, options).catch { failure ->
            if (failure !is ProviderException.Http || !failure.rejectsReplayedReasoning() || !turns.carriesReasoning()) throw failure
            emitAll(completions.stream(model.provider, model.modelId, turns.withoutReasoning(), toolSpecs, options))
        }

    private fun reasoningTrace(model: ResolvedModel, prompt: String, draft: StreamingDraft): ReasoningTrace? =
        draft.reasoningBlocks.takeIf { it.isNotEmpty() }?.let { ReasoningTrace(model.provider.format, model.modelId, prompt, it) }

    private suspend fun persist(message: MessageEntity, draft: StreamingDraft, status: MessageStatus, errorText: String?, trace: ReasoningTrace?): MessageEntity {
        val images = if (draft.images.isEmpty()) emptyList() else generatedImages.store(draft.images)
        val saved = message.copy(
            attachmentsJson = Attachment.encode(images),
            content = draft.content,
            reasoning = draft.reasoning.ifEmpty { null },
            reasoningTraceJson = trace?.let(TurnAssembler::encodeTrace),
            status = status,
            errorText = errorText,
            toolCallsJson = TurnAssembler.encodeToolCalls(draft.toolCalls),
            finishedAt = clock(),
            promptTokens = draft.usage?.promptTokens,
            completionTokens = draft.usage?.completionTokens,
            cachedTokens = draft.usage?.cachedTokens?.takeIf { it > 0 },
            costUsd = draft.usage?.costUsd,
        )
        chats.save(saved)
        return saved
    }

    private suspend fun errorMessage(chatId: String, text: String): MessageEntity =
        chats.startAssistantMessage(chatId, modelId = "").copy(status = MessageStatus.ERROR, errorText = text)

    private fun publish(chatId: String, draft: StreamingDraft) = _drafts.update { it + (chatId to draft) }

    private fun titleFrom(text: String, attached: List<Attachment>): String {
        val singleLine = QuoteMarks.plain(text).trim().replace(WHITESPACE, " ").ifEmpty { attached.firstOrNull()?.name.orEmpty() }
        return if (singleLine.length <= TITLE_MAX_CHARS) singleLine else singleLine.take(TITLE_MAX_CHARS).trimEnd() + "…"
    }

    private companion object {
        const val TITLE_MAX_CHARS = 48
        const val CHARS_PER_TOKEN = 4
        const val NO_MODEL_SELECTED = "No model selected. Add a provider in settings."
        const val LOCKED_REFUSAL = "The phone is locked and the user did not confirm it, so this tool did not run. Do not retry it; tell the user to unlock the phone or confirm when asked, then try again."
        val WHITESPACE = Regex("""\s+""")
    }
}

private val ToolOutcome.messageStatus: MessageStatus
    get() = when {
        isDenied -> MessageStatus.CANCELLED
        isError -> MessageStatus.ERROR
        else -> MessageStatus.COMPLETE
    }

enum class ChatActivity { WORKING, NEEDS_INPUT }

class CompactFailure(val chatId: String, val reason: String)

data class QueuedMessage(val id: String, val text: String, val attachments: List<Attachment>)

data class StreamingDraft(
    val messageId: String,
    val content: String,
    val reasoning: String,
    val toolCalls: List<ToolCall>,
    val runningCallIds: Set<String>,
    val awaitingCallId: String?,
    val usage: TokenUsage?,
    val images: List<String> = emptyList(),
    val reasoningBlocks: List<ReasoningBlock> = emptyList(),
    val retry: RetryWait? = null,
)

data class RetryWait(val attempt: Int, val limit: Int, val resumesAt: Long, val error: String)

private sealed interface RoundOutcome {
    class Finished(val draft: StreamingDraft) : RoundOutcome

    class Failed(val draft: StreamingDraft, val row: MessageEntity, val failure: Exception, val error: String) : RoundOutcome
}

data class PromptPreview(val turns: List<ChatTurn>, val tools: List<ToolSpec>)

data class ResolvedModel(val provider: ProviderProfile, val modelId: String, val reasoningEffort: ReasoningEffort?)

class NoModelConfiguredException : IllegalStateException("Add a provider and choose a model in settings first")

package dev.huecoder.md3agent.subagents

import dev.huecoder.md3agent.conversation.ReplyErrors
import dev.huecoder.md3agent.conversation.StreamingDraft
import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.chat.ChatRepository
import dev.huecoder.md3agent.data.db.ChatEntity
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.data.db.selection
import dev.huecoder.md3agent.data.models.ModelCatalog
import dev.huecoder.md3agent.data.settings.AppSettings
import dev.huecoder.md3agent.data.settings.ModelSelection
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.data.settings.SubagentContext
import dev.huecoder.md3agent.data.settings.SubagentSettings
import dev.huecoder.md3agent.llm.models.ModelOutput
import dev.huecoder.md3agent.tools.ToolArgumentException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

data class LiveSubagent(val parentId: String, val callId: String?, val queued: Boolean, val background: Boolean)

interface SubagentEngine {
    suspend fun begin(chatId: String, text: String): Job

    suspend fun post(chatId: String, text: String)

    suspend fun deliver(chatId: String, delivery: SubagentDelivery, trusted: Boolean)

    fun isBusy(chatId: String): Boolean

    fun isTrusted(chatId: String): Boolean

    fun draft(chatId: String): StreamingDraft?

    fun cancel(chatId: String)
}

class Subagents(
    private val chats: ChatRepository,
    private val settings: SettingsRepository,
    private val catalog: ModelCatalog,
    private val scope: CoroutineScope,
    private val engine: SubagentEngine,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var lastPicture: suspend (String) -> Attachment? = { null }

    @Volatile
    private var limits = SubagentSettings()
    val pool = SubagentPool({ limits.atOnce }, clock)
    private val opening = Mutex()
    private val runs = ConcurrentHashMap<String, Run>()
    private val inbox = SubagentInbox()
    private val lastCheck = ConcurrentHashMap<String, Job>()
    private val _live = MutableStateFlow<Map<String, LiveSubagent>>(emptyMap())
    private val _awaited = MutableStateFlow<Map<String, Int>>(emptyMap())

    val live: StateFlow<Map<String, LiveSubagent>> = _live.asStateFlow()

    val awaited: StateFlow<Map<String, Int>> = _awaited.asStateFlow()

    fun launcher(parentId: String, callId: String?, reply: Job?): SubagentLauncher = object : SubagentLauncher {
        override suspend fun run(requests: List<SubagentRequest>) = runAll(parentId, callId, requests)

        override suspend fun launch(requests: List<SubagentRequest>) = runDetached(parentId, callId, requests)

        override suspend fun check(id: String?, steps: Int): String? = progress(parentId, id, steps, reply)

        override suspend fun picture(id: String): Attachment? = if (chats.chat(id)?.parentChatId == parentId) lastPicture(id) else null

        override fun stop(id: String): Boolean = _live.value[id]?.parentId == parentId && stop(id, byAgent = true)
    }

    fun takeReports(parentId: String): SubagentDelivery? = inbox.take(parentId)

    fun stop(id: String, byAgent: Boolean = false): Boolean {
        val run = runs[id] ?: return false
        run.stopped = true
        run.stoppedByAgent = byAgent
        run.worker?.cancel()
        engine.cancel(id)
        return true
    }

    suspend fun tell(id: String, text: String) {
        if (runs.containsKey(id)) return engine.post(id, text)
        val chat = chats.chat(id) ?: return
        val parentId = chat.parentChatId ?: return
        runDetached(parentId, chat.parentCallId, listOf(SubagentRequest(chat.title, text, resumeId = id)))
    }

    fun stopAll(parentId: String) = _live.value.filterValues { it.parentId == parentId }.keys.forEach { stop(it) }

    fun stopEverything() = runs.keys.toList().forEach { stop(it) }

    private suspend fun runAll(parentId: String, callId: String?, requests: List<SubagentRequest>): List<SubagentReport> {
        val plans = requests.map { plan(parentId, it) }
        val opened = mutableListOf<Run>()
        try {
            plans.forEach { opened += open(parentId, callId, it, background = false) }
            return coroutineScope { opened.map { run -> async(start = CoroutineStart.UNDISPATCHED) { work(run) } }.awaitAll() }
        } finally {
            opened.forEach(::close)
        }
    }

    private fun close(run: Run) {
        if (runs.remove(run.id, run)) _live.update { it - run.id }
    }

    private suspend fun runDetached(parentId: String, callId: String?, requests: List<SubagentRequest>): List<SubagentReport> {
        val plans = requests.map { plan(parentId, it) }
        val trusted = engine.isTrusted(parentId)
        val opened = mutableListOf<Run>()
        awaiting(parentId, 1)
        inbox.started(parentId)
        try {
            plans.forEach { opened += open(parentId, callId, it, background = true) }
        } catch (e: Throwable) {
            opened.forEach(::close)
            inbox.finished(parentId, emptyList(), chatIsBusy = true)
            awaiting(parentId, -1)
            throw e
        }
        scope.launch {
            var reports = emptyList<SubagentReport>()
            try {
                reports = coroutineScope { opened.map { run -> async(start = CoroutineStart.UNDISPATCHED) { reportOf(run) } }.awaitAll() }
            } finally {
                opened.forEach(::close)
                val delivery = inbox.finished(parentId, reports.filter { it.status != SubagentStatus.RUNNING }, engine.isBusy(parentId))
                try {
                    if (delivery != null && chats.chat(parentId) != null) engine.deliver(parentId, delivery, trusted)
                } finally {
                    awaiting(parentId, -1)
                }
            }
        }
        return opened.map { SubagentReport(it.id, it.title, SubagentStatus.RUNNING, if (it.joinsRunning) FOLLOW_UP_DELIVERED else "") }
    }

    private suspend fun reportOf(run: Run): SubagentReport {
        val report = work(run)
        return if (run.stoppedByAgent) SubagentReport(run.id, run.title, SubagentStatus.RUNNING, "") else report
    }

    private fun awaiting(parentId: String, change: Int) = _awaited.update { counts ->
        val left = (counts[parentId] ?: 0) + change
        if (left > 0) counts + (parentId to left) else counts - parentId
    }

    private suspend fun progress(parentId: String, id: String?, steps: Int, reply: Job?): String? {
        val again = reply != null && lastCheck.put(parentId, reply) === reply
        val working = _live.value.filterValues { it.parentId == parentId }.keys
        if (again && working.isNotEmpty()) {
            withTimeoutOrNull(NEWS_WAIT_MS) { _live.first { live -> !live.keys.containsAll(working) } }
        }
        val children = chats.observeSubagents(parentId).first()
        if (id != null) {
            val child = children.firstOrNull { it.id == id } ?: return null
            val history = chats.history(id)
            return lineOf(child.id, child.title, history) + "\n" + SubagentProgress.details(history, engine.draft(id), steps)
        }
        if (children.isEmpty()) return "No subagents have been started in this chat"
        return children.takeLast(MAX_LISTED).map { lineOf(it.id, it.title, chats.history(it.id)) }.joinToString("\n")
    }

    private fun lineOf(id: String, title: String, history: List<MessageEntity>) =
        SubagentProgress.line(id, title, _live.value[id], engine.draft(id), history, clock())

    private suspend fun plan(parentId: String, request: SubagentRequest): Plan {
        val current = settings.current()
        limits = current.tools.subagents
        val parent = chats.chat(parentId) ?: throw IllegalStateException("The chat is gone")
        if (request.resumeId != null) {
            val earlier = chats.chat(request.resumeId)?.takeIf { it.parentChatId == parentId }
                ?: throw ToolArgumentException("No subagent with id \"${request.resumeId}\" in this chat. Leave resume out to start a new one")
            return Plan(request, earlier, SubagentRoster.resolve(earlier.agentId, current.agents, limits), selection = null)
        }
        val profile = SubagentRoster.find(request.agent, current.agents, limits)
            ?: throw ToolArgumentException("No agent named \"${request.agent}\". Available: ${SubagentRoster.available(current.agents, current.tools).joinToString { it.name }}")
        val task = if (limits.context == SubagentContext.CHAT) SharedConversation.attach(request.task, chats.history(parentId)) else request.task
        return Plan(request, resumed = null, profile, selectionFor(request.model, profile.type?.model, parent, current), task)
    }

    private suspend fun selectionFor(model: String?, preferred: ModelSelection?, parent: ChatEntity, current: AppSettings): ModelSelection {
        val inherited = parent.selection ?: current.activeSelection
        if (model == null) {
            val configured = listOfNotNull(preferred, current.tools.subagents.model).firstOrNull { current.provider(it.providerId) != null }
            return configured ?: inherited ?: throw IllegalStateException("No model selected")
        }
        val candidates = current.providers.flatMap { provider ->
            catalog.known(provider.id).filter { it.traits.output != ModelOutput.IMAGE && it.toolUse != false }
                .map { ModelCandidate(provider.id, it.id, it.name, preferred = provider.id == inherited?.providerId) }
        }
        val picked = ModelMatch.pick(model, candidates)
            ?: throw ToolArgumentException("No model matches \"$model\". Known models: ${ModelMatch.suggestions(model, candidates).joinToString().ifEmpty { "none, leave model out" }}")
        return ModelSelection(picked.providerId, picked.modelId)
    }

    private suspend fun open(parentId: String, callId: String?, plan: Plan, background: Boolean): Run = opening.withLock {
        val request = plan.request
        val chat = plan.resumed?.also { if (!runs.containsKey(it.id)) chats.setParentCall(it.id, callId) }
            ?: SubagentColors.next(plan.profile.agent, chats.subagentTints(parentId)).let { tint ->
                chats.createSubagent(request.title, plan.selection!!, plan.profile.agent.id, tint, parentId, callId, request.limits.encode())
            }
        val run = Run(chat.id, request.title, plan.task)
        if (runs.putIfAbsent(chat.id, run) == null) {
            _live.update { it + (chat.id to LiveSubagent(parentId, callId, queued = true, background = background)) }
        } else {
            run.joinsRunning = true
        }
        run
    }

    private suspend fun work(run: Run): SubagentReport {
        if (run.joinsRunning) {
            engine.post(run.id, run.task)
            return SubagentReport(run.id, run.title, SubagentStatus.RUNNING, FOLLOW_UP_DELIVERED)
        }
        var timedOut = false
        try {
            coroutineScope {
                val worker = launch(start = CoroutineStart.UNDISPATCHED) {
                    pool.use {
                        run.startedAt = clock()
                        _live.update { live -> live[run.id]?.let { live + (run.id to it.copy(queued = false)) } ?: live }
                        val reply = engine.begin(run.id, run.task).also { run.reply = it }
                        timedOut = withTimeoutOrNull(limits.minutes * MS_PER_MINUTE) { reply.join() } == null
                        if (timedOut) engine.cancel(run.id)
                    }
                }
                run.worker = worker
                if (run.stopped) worker.cancel()
                worker.join()
            }
            run.reply?.join()
        } finally {
            if (run.reply?.isActive == true) engine.cancel(run.id)
            close(run)
        }
        return report(run, timedOut)
    }

    private suspend fun report(run: Run, timedOut: Boolean): SubagentReport {
        val turn = chats.history(run.id).let { history -> history.drop(history.indexOfLast { it.role == MessageRole.USER } + 1) }
        val replies = turn.filter { it.role == MessageRole.ASSISTANT }
        val last = replies.lastOrNull()
        val status = when {
            run.stopped -> SubagentStatus.STOPPED
            timedOut -> SubagentStatus.PARTIAL
            last == null || last.status == MessageStatus.CANCELLED || last.status == MessageStatus.STREAMING -> SubagentStatus.STOPPED
            last.status == MessageStatus.ERROR -> SubagentStatus.FAILED
            last.toolCallsJson != null -> SubagentStatus.STOPPED
            replies.size >= limits.steps -> SubagentStatus.PARTIAL
            else -> SubagentStatus.DONE
        }
        return SubagentReport(
            id = run.id,
            title = run.title,
            status = status,
            text = listOfNotNull(errorOf(last), textOf(replies, status)).joinToString("\n"),
            toolCalls = turn.count { it.role == MessageRole.TOOL },
            seconds = (clock() - (run.startedAt ?: clock())) / MS_PER_SECOND,
            attachments = replies.flatMap { Attachment.decode(it.attachmentsJson) } + listOfNotNull(if (run.stopped) null else lastPicture(run.id)),
        )
    }

    private fun textOf(replies: List<MessageEntity>, status: SubagentStatus): String? {
        val last = replies.lastOrNull()?.content?.takeIf { it.isNotBlank() }
        return if (status == SubagentStatus.DONE) last else last ?: replies.lastOrNull { it.content.isNotBlank() }?.content
    }

    private fun errorOf(reply: MessageEntity?): String? {
        val stored = reply?.errorText?.takeIf { reply.status == MessageStatus.ERROR } ?: return null
        return "Error: ${ReplyErrors.decodeNetwork(stored)?.detail ?: stored}"
    }

    private class Plan(val request: SubagentRequest, val resumed: ChatEntity?, val profile: SubagentProfile, val selection: ModelSelection?, val task: String = request.task)

    private class Run(val id: String, val title: String, val task: String) {
        @Volatile
        var worker: Job? = null

        @Volatile
        var reply: Job? = null

        @Volatile
        var stopped = false

        @Volatile
        var stoppedByAgent = false
        var startedAt: Long? = null
        var joinsRunning = false
    }

    companion object {
        private const val MS_PER_MINUTE = 60_000L
        private const val MS_PER_SECOND = 1_000L
        private const val NEWS_WAIT_MS = 60_000L
        private const val MAX_LISTED = 40
        private const val FOLLOW_UP_DELIVERED = "It is still working and got your message. Its report covers both."
    }
}

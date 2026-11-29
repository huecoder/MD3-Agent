package dev.huecoder.md3agent.tools.system

import dev.huecoder.md3agent.system.shell.Shell
import dev.huecoder.md3agent.system.shell.ShellResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class BackgroundCommands(private val scope: CoroutineScope) {
    class Report(val chatId: String, val text: String)

    sealed interface Outcome {
        class Finished(val result: ShellResult) : Outcome

        class Detached(val id: Int) : Outcome
    }

    private class Entry(val id: Int, val chatId: String, val command: String, val result: Deferred<ShellResult>) {
        var detached = false
    }

    private val lock = Any()
    private val entries = LinkedHashMap<Int, Entry>()
    private var nextId = 1
    private val _running = MutableStateFlow<Set<String>>(emptySet())
    private val _finished = MutableSharedFlow<Report>(extraBufferCapacity = FINISHED_BUFFER)

    val running: StateFlow<Set<String>> = _running.asStateFlow()

    val finished: SharedFlow<Report> = _finished.asSharedFlow()

    suspend fun run(chatId: String, command: String, shell: Shell, waitMs: Long): Outcome {
        val result = scope.async { shell.capture(command) }
        val entry = synchronized(lock) { Entry(nextId++, chatId, command, result).also { entries[it.id] = it } }
        val early = try {
            withTimeoutOrNull(waitMs) { result.await() }
        } catch (e: CancellationException) {
            result.cancel()
            synchronized(lock) { entries.remove(entry.id) }
            throw e
        }
        val detach = synchronized(lock) {
            val stillRunning = early == null && !result.isCompleted
            if (stillRunning) {
                entry.detached = true
                publishRunning()
            } else {
                entries.remove(entry.id)
            }
            stillRunning
        }
        if (!detach) return Outcome.Finished(early ?: result.await())
        scope.launch { watch(entry) }
        return Outcome.Detached(entry.id)
    }

    fun stop(chatId: String, id: Int): Boolean {
        val entry = synchronized(lock) { entries[id]?.takeIf { it.chatId == chatId && it.detached } } ?: return false
        entry.result.cancel()
        return true
    }

    private suspend fun watch(entry: Entry) {
        val result = try {
            entry.result.await()
        } catch (e: CancellationException) {
            null
        }
        synchronized(lock) {
            entries.remove(entry.id)
            publishRunning()
        }
        if (result != null) _finished.tryEmit(Report(entry.chatId, report(entry, result)))
    }

    private fun report(entry: Entry, result: ShellResult): String {
        val preview = entry.command.lineSequence().first().take(PREVIEW_CHARS)
        return "Background command #${entry.id} finished: $preview\n${result.describe(LIMIT_MS / MS_PER_SECOND)}"
    }

    private fun publishRunning() {
        _running.value = entries.values.filter { it.detached }.mapTo(HashSet()) { it.chatId }
    }

    private suspend fun Shell.capture(command: String): ShellResult = try {
        run(command, LIMIT_MS)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ShellResult(exitCode = null, stdout = "", stderr = e.message ?: e.javaClass.simpleName)
    }

    private companion object {
        const val LIMIT_MS = 30 * 60_000L
        const val MS_PER_SECOND = 1_000L
        const val PREVIEW_CHARS = 80
        const val FINISHED_BUFFER = 16
    }
}

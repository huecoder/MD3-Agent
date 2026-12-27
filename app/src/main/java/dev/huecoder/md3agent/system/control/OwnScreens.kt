package dev.huecoder.md3agent.system.control

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.WindowManager
import dev.huecoder.md3agent.data.settings.SubagentSettings
import dev.huecoder.md3agent.system.server.PhoneServerLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

class OwnScreens(private val context: Context, private val link: PhoneServerLink, private val scope: CoroutineScope) {
    private val opening = Mutex()
    private val screens = MutableStateFlow<Map<String, OwnScreen>>(emptyMap())
    private val closing = ConcurrentHashMap<String, Job>()
    private val held = ConcurrentHashMap.newKeySet<String>()
    private val previews = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    private val watchers = mutableMapOf<Any, Set<String>>()
    private val viewed = MutableStateFlow<Set<String>>(emptySet())
    val lastFrames: StateFlow<Map<String, Bitmap>> = previews.asStateFlow()
    val watched: StateFlow<Set<String>> = viewed.asStateFlow()

    @Volatile
    var limit = SubagentSettings.DEFAULT_AT_ONCE + 1

    val open: StateFlow<Map<String, OwnScreen>> = screens.asStateFlow()

    suspend fun screen(chatId: String): OwnScreen = opening.withLock {
        closing.remove(chatId)?.cancel()
        held -= chatId
        screens.value[chatId]?.let { current ->
            if (current.isAlive) return current
            close(chatId)?.join()
        }
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { "The background screen needs Android 13 or newer, use screen=phone" }
        if (screens.value.size >= limit) screens.value.keys.firstOrNull(closing::containsKey)?.let(::close)?.join()
        check(screens.value.size < limit) { "$limit agents already have their own screens, wait for one to finish or use screen=phone" }
        val server = link.connect()
        val opened = runInterruptible(Dispatchers.IO) {
            OwnScreen.open(server, context.getSystemService(WindowManager::class.java).realDisplaySize(), context.resources.configuration.densityDpi)
        }
        opened.session.begin(chatId)
        screens.update { it + (chatId to opened) }
        opened
    }

    fun hold(chatId: String) {
        held += chatId
    }

    fun isHeld(chatId: String): Boolean = chatId in held

    fun watch(watcher: Any, chatIds: Set<String>) = synchronized(watchers) {
        if (chatIds.isEmpty()) watchers.remove(watcher) else watchers[watcher] = chatIds
        viewed.value = watchers.values.flatten().toSet()
    }

    fun closeAfter(chatId: String, delayMs: Long) {
        closing.put(
            chatId,
            scope.launch {
                delay(delayMs)
                closing.remove(chatId)
                close(chatId)
            },
        )?.cancel()
    }

    fun keep(chatId: String) {
        closing.remove(chatId)?.cancel()
    }

    fun close(chatId: String): Job? {
        closing.remove(chatId)?.cancel()
        val screen = screens.value[chatId] ?: return null
        screens.update { it - chatId }
        return scope.launch(Dispatchers.IO) {
            screen.preview()?.let { frame -> previews.update { kept -> (kept - chatId + (chatId to frame)).entries.toList().takeLast(KEPT_FRAMES).associate { it.toPair() } } }
            screen.close()
        }
    }

    suspend fun closeAll() = screens.value.keys.mapNotNull(::close).joinAll()

    private companion object {
        const val KEPT_FRAMES = 12
    }
}

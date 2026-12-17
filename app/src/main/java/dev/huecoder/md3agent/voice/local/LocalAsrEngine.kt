package dev.huecoder.md3agent.voice.local

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.Executors

class LocalAsrEngine(private val store: LocalModelStore, private val scope: CoroutineScope) {
    private val dispatcher: CoroutineDispatcher =
        Executors.newSingleThreadExecutor { Thread(it, "local-asr") }.asCoroutineDispatcher()
    private var loadedName: String? = null
    private var loadedStamp = 0L
    private var handle = 0L
    private var active = 0
    private var idle: Job? = null

    suspend fun begin(route: LocalRoute): LocalDictation {
        val recorder = PcmRecorder.open()
        try {
            return withContext(dispatcher + NonCancellable) {
                idle?.cancel()
                val models = ensureLoaded(route.modelName)
                NativeAsr.nativeUseBigCores(models)
                val session = NativeAsr.nativeSessionNew(models, route.langs, 0)
                if (session == 0L) throw IOException("Recognition session could not start")
                try {
                    recorder.start()
                } catch (e: IOException) {
                    NativeAsr.nativeSessionFree(session)
                    throw e
                }
                active++
                LocalDictation(scope, dispatcher, session, recorder, ::sessionClosed)
            }
        } catch (e: Throwable) {
            recorder.release()
            throw e
        }
    }

    fun unload(name: String) {
        scope.launch(dispatcher) {
            if (loadedName == name && active == 0) release()
        }
    }

    private fun ensureLoaded(name: String): Long {
        val file = store.modelFile(name)
        if (loadedName == name && loadedStamp == file.lastModified() && handle != 0L) return handle
        release()
        val models = NativeAsr.nativeLoad(file.absolutePath, store.vadFile.absolutePath)
        handle = models
        loadedName = name
        loadedStamp = file.lastModified()
        return models
    }

    private fun release() {
        if (handle != 0L) NativeAsr.nativeFree(handle)
        handle = 0L
        loadedName = null
    }

    private fun sessionClosed() {
        active--
        if (active > 0) return
        idle?.cancel()
        idle = scope.launch(dispatcher) {
            delay(IDLE_RELEASE_MS)
            if (isActive && active == 0) release()
        }
    }

    private companion object {
        const val IDLE_RELEASE_MS = 120_000L
    }
}

class LocalDictation internal constructor(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val session: Long,
    private val recorder: PcmRecorder,
    private val onClosed: () -> Unit,
) {
    private val builder = TranscriptBuilder()
    private var closed = false

    @Volatile
    var level = 0f
        private set

    @Volatile
    var liveText = ""
        private set

    private val loop: Job = scope.launch(dispatcher) {
        val buffer = FloatArray(CHUNK_SAMPLES)
        try {
            while (isActive) {
                val read = recorder.read(buffer)
                if (read <= 0) break
                level = peak(buffer, read)
                builder.apply(NativeAsr.nativeSessionPush(session, buffer, read)?.toString(Charsets.UTF_8))
                liveText = builder.liveText
            }
        } finally {
            recorder.release()
        }
    }

    suspend fun stop(): String {
        loop.cancelAndJoin()
        return withContext(dispatcher + NonCancellable) {
            builder.apply(NativeAsr.nativeSessionFinish(session)?.toString(Charsets.UTF_8))
            val text = builder.finalText
            close()
            text
        }
    }

    fun cancel() {
        loop.cancel()
        scope.launch(dispatcher) {
            loop.join()
            close()
        }
    }

    private fun close() {
        if (closed) return
        closed = true
        NativeAsr.nativeSessionFree(session)
        onClosed()
    }

    private fun peak(samples: FloatArray, count: Int): Float {
        var max = 0f
        for (i in 0 until count) {
            val value = kotlin.math.abs(samples[i])
            if (value > max) max = value
        }
        return max.coerceAtMost(1f)
    }

    private companion object {
        const val CHUNK_SAMPLES = PcmRecorder.SAMPLE_RATE_HZ / 10
    }
}

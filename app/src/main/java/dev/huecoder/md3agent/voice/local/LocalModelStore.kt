package dev.huecoder.md3agent.voice.local

import android.content.Context
import dev.huecoder.md3agent.net.HttpClientProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

data class LocalModel(val name: String, val downloadBytes: Long, val sha: String) {
    val codes: List<String> get() = modelCodes(name)
}

sealed interface ModelTransfer {
    data class Running(val percent: Int?) : ModelTransfer

    data object Failed : ModelTransfer

    data object Incompatible : ModelTransfer
}

data class ModelRow(val model: LocalModel, val installed: Boolean, val outdated: Boolean, val transfer: ModelTransfer?)

data class LocalModelsState(
    val rows: List<ModelRow> = emptyList(),
    val loading: Boolean = false,
    val listFailed: Boolean = false,
)

class LocalModelStore(context: Context, private val http: HttpClientProvider, private val scope: CoroutineScope) {
    private val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
    private val manifestFile = File(dir, MANIFEST_FILE)
    private val remote = MutableStateFlow(readManifest())
    private val transfers = MutableStateFlow<Map<String, ModelTransfer>>(emptyMap())
    private val disk = MutableStateFlow(0)
    private val loading = MutableStateFlow(false)
    private val listFailed = MutableStateFlow(false)
    private val jobs = HashMap<String, Job>()
    private val _state = MutableStateFlow(LocalModelsState())
    val state: StateFlow<LocalModelsState> = _state.asStateFlow()

    init {
        scope.launch(Dispatchers.Default) {
            combine(remote, transfers, disk, loading, listFailed) { models, moving, _, busy, failed ->
                LocalModelsState(rows(models.models, moving), busy, failed)
            }.collect { _state.value = it }
        }
    }

    fun modelFile(name: String) = File(dir, "$name.tzf")

    val vadFile get() = File(dir, VAD_FILE)

    fun installedNames(): List<String> =
        if (!vadFile.exists()) emptyList() else dir.listFiles().orEmpty().filter { it.extension == "tzf" }.map { it.nameWithoutExtension }

    fun refresh(force: Boolean = false) {
        if (loading.value) return
        val fresh = System.currentTimeMillis() - manifestFile.lastModified() < MANIFEST_TTL_MS
        if (!force && fresh && remote.value.models.isNotEmpty()) return
        scope.launch {
            loading.value = true
            listFailed.value = false
            try {
                val body = withContext(Dispatchers.IO) { fetchManifest() }
                manifestFile.writeText(body)
                remote.value = parseManifest(body)
            } catch (e: IOException) {
                listFailed.value = remote.value.models.isEmpty()
            } catch (e: IllegalArgumentException) {
                listFailed.value = remote.value.models.isEmpty()
            } finally {
                loading.value = false
            }
        }
    }

    fun download(name: String) {
        val model = remote.value.models.firstOrNull { it.name == name } ?: return
        if (jobs[name]?.isActive == true) return
        jobs[name] = scope.launch {
            setTransfer(name, ModelTransfer.Running(null))
            try {
                withContext(Dispatchers.IO) { install(model) }
                setTransfer(name, null)
            } catch (e: CancellationException) {
                setTransfer(name, null)
                throw e
            } catch (e: IncompatibleModelException) {
                setTransfer(name, ModelTransfer.Incompatible)
            } catch (e: IOException) {
                setTransfer(name, ModelTransfer.Failed)
            } finally {
                disk.update { it + 1 }
            }
        }
    }

    fun cancel(name: String) {
        jobs[name]?.cancel()
    }

    fun delete(name: String) {
        jobs[name]?.cancel()
        modelFile(name).delete()
        File(dir, "$name.sha").delete()
        disk.update { it + 1 }
    }

    private fun setTransfer(name: String, transfer: ModelTransfer?) {
        transfers.update { if (transfer == null) it - name else it + (name to transfer) }
    }

    private fun rows(models: List<LocalModel>, moving: Map<String, ModelTransfer>): List<ModelRow> {
        val installed = installedNames().toSet()
        val known = models.map { it.name }.toSet()
        val local = installed.filter { it !in known }.map { LocalModel(it, 0L, "") }
        return (models + local).map { model ->
            val has = model.name in installed
            val outdated = has && model.sha.isNotEmpty() && File(dir, "${model.name}.sha").let { it.exists() && it.readText() != model.sha }
            ModelRow(model, has, outdated, moving[model.name])
        }
    }

    private suspend fun install(model: LocalModel) {
        if (!vadFile.exists()) fetch(VAD_FILE, null) { }
        val target = modelFile(model.name)
        val temp = File(dir, "${model.name}.part")
        try {
            fetch("${model.name}.tzf", temp) { percent -> setTransfer(model.name, ModelTransfer.Running(percent)) }
            try {
                NativeAsr.nativeFree(NativeAsr.nativeLoad(temp.absolutePath, vadFile.absolutePath))
            } catch (e: IOException) {
                throw IncompatibleModelException(e)
            }
            if (!temp.renameTo(target)) throw IOException("Model could not be saved")
            File(dir, "${model.name}.sha").writeText(model.sha)
        } finally {
            temp.delete()
        }
    }

    private suspend fun fetch(file: String, into: File?, onPercent: (Int?) -> Unit) {
        val destination = into ?: File(dir, "$file.part")
        val call = http.current().newCall(Request.Builder().url("$RAW_BASE$file.gz").build())
        coroutineScope {
            val watcher = launch {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                download(call, destination, onPercent)
                if (into == null) destination.renameTo(File(dir, file))
            } catch (e: IOException) {
                if (into == null) destination.delete()
                throw e
            } finally {
                watcher.cancel()
            }
        }
    }

    private suspend fun download(call: okhttp3.Call, destination: File, onPercent: (Int?) -> Unit) {
        run {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body
                val total = body.contentLength()
                val counted = CountingStream(body.byteStream())
                GZIPInputStream(counted, BUFFER_BYTES).use { source ->
                    destination.outputStream().buffered(BUFFER_BYTES).use { out ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = source.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            onPercent(if (total > 0) (counted.count * PERCENT / total).toInt().coerceIn(0, PERCENT) else null)
                        }
                    }
                }
            }
        }
    }

    private fun fetchManifest(): String {
        val request = Request.Builder().url(MANIFEST_URL).header("Accept", "application/vnd.github+json").build()
        http.current().newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body.string()
        }
    }

    private fun readManifest(): Manifest =
        if (manifestFile.exists()) runCatching { parseManifest(manifestFile.readText()) }.getOrDefault(Manifest()) else Manifest()

    private class CountingStream(source: InputStream) : FilterInputStream(source) {
        var count = 0L
            private set

        override fun read(): Int = super.read().also { if (it >= 0) count++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
    }

    private data class Manifest(val models: List<LocalModel> = emptyList())

    @Serializable
    private data class RemoteFile(val name: String, val size: Long = 0, val sha: String = "")

    private fun parseManifest(body: String): Manifest {
        val files = JSON.decodeFromString<List<RemoteFile>>(body)
        return Manifest(files.filter { it.name.endsWith(MODEL_SUFFIX) }.map { LocalModel(it.name.removeSuffix(MODEL_SUFFIX), it.size, it.sha) })
    }

    private class IncompatibleModelException(cause: Throwable) : IOException(cause)

    private companion object {
        const val DIR_NAME = "asr"
        const val MANIFEST_FILE = "manifest.json"
        const val VAD_FILE = "silero_vad.onnx"
        const val MODEL_SUFFIX = ".tzf.gz"
        const val RAW_BASE = "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/"
        const val MANIFEST_URL = "https://api.github.com/repos/dkaraush/tinyasr/contents/models"
        const val MANIFEST_TTL_MS = 6 * 60 * 60 * 1000L
        const val BUFFER_BYTES = 64 * 1024
        const val PERCENT = 100
        val JSON = Json { ignoreUnknownKeys = true }
    }
}

package dev.huecoder.md3agent.system.server

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Binder
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Process
import dev.huecoder.md3agent.data.settings.PhonePower
import dev.huecoder.md3agent.system.shell.AccessStatus
import dev.huecoder.md3agent.system.shell.ShizukuShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

class PhoneServerLink(private val context: Context, private val shizuku: ShizukuShell) {
    private val owner = Binder()
    private val connecting = Mutex()
    private val serviceArgs = Shizuku.UserServiceArgs(ComponentName(context.packageName, PhoneServer::class.java.name))
        .daemon(false)
        .processNameSuffix(PROCESS_SUFFIX)
        .version(SERVICE_VERSION)

    @Volatile
    private var server: IPhoneServer? = null

    @Volatile
    private var connectedBy = PhonePower.OFF

    @Volatile
    private var expected: Pair<String, CompletableDeferred<IPhoneServer>>? = null

    @Volatile
    var power = PhonePower.OFF
        private set

    val isOn: Boolean get() = power != PhonePower.OFF

    suspend fun use(chosen: PhonePower) {
        power = chosen
        connecting.withLock { if (connectedBy != chosen) release() }
    }

    suspend fun connect(): IPhoneServer = connecting.withLock {
        val wanted = power
        server?.takeIf { connectedBy == wanted && it.asBinder().pingBinder() }?.let { return it }
        release()
        start(wanted).also {
            server = it
            connectedBy = wanted
        }
    }

    suspend fun check(chosen: PhonePower) {
        if (chosen == power) {
            connect()
            return
        }
        connecting.withLock { runCatching { start(chosen).destroy() }.exceptionOrNull()?.takeUnless { it is DeadObjectException }?.let { throw it } }
    }

    private suspend fun start(chosen: PhonePower): IPhoneServer = withContext(Dispatchers.IO) {
        when (chosen) {
            PhonePower.OFF -> error("Control through Shizuku or root is off")
            PhonePower.SHIZUKU -> throughShizuku()
            PhonePower.ROOT -> throughRoot()
        }
    }

    suspend fun connectOrNull(): IPhoneServer? = if (!isOn) null else try {
        connect()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun accept(token: String?, offered: IPhoneServer): IBinder? {
        val (secret, waiting) = expected ?: return null
        if (token != secret) return null
        waiting.complete(offered)
        return owner
    }

    private fun release() {
        runCatching { server?.destroy() }
        server = null
        connectedBy = PhonePower.OFF
    }

    private suspend fun throughShizuku(): IPhoneServer {
        when (shizuku.status()) {
            AccessStatus.NOT_RUNNING -> error("Shizuku is not running, start it in the Shizuku app")
            AccessStatus.NEEDS_PERMISSION -> error("Shizuku access is not granted to MD3 Agent")
            AccessStatus.UNAVAILABLE -> error("This Shizuku version is too old")
            else -> Unit
        }
        val arrived = CompletableDeferred<IPhoneServer>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                arrived.complete(IPhoneServer.Stub.asInterface(binder))
            }

            override fun onServiceDisconnected(name: ComponentName) {
                server = null
            }
        }
        withContext(Dispatchers.Main) { Shizuku.bindUserService(serviceArgs, connection) }
        val connected = try {
            withTimeout(CONNECT_TIMEOUT_MS) { arrived.await() }
        } catch (e: TimeoutCancellationException) {
            error("Shizuku did not start the control service in time")
        }
        connected.own(owner)
        return connected
    }

    private suspend fun throughRoot(): IPhoneServer {
        val problems = mutableListOf<String>()
        listOf(listOf(SU, Process.SHELL_UID.toString(), "-c"), listOf(SU, "-c")).forEach { prefix ->
            startAsRoot(prefix, problems)?.let { return it }
        }
        error("Root did not start the control service: ${problems.lastOrNull { it.isNotBlank() } ?: "no answer from su"}")
    }

    private suspend fun startAsRoot(prefix: List<String>, problems: MutableList<String>): IPhoneServer? {
        val token = UUID.randomUUID().toString()
        val arrived = CompletableDeferred<IPhoneServer>()
        expected = token to arrived
        val user = Process.myUid() / UIDS_PER_USER
        val command = "export CLASSPATH='${context.packageCodePath}'; exec app_process /system/bin --nice-name=${context.packageName}:$PROCESS_SUFFIX " +
            "${PhoneServerMain::class.java.name} $token ${context.packageName}$AUTHORITY_SUFFIX $user"
        val process = try {
            ProcessBuilder(prefix + command).redirectErrorStream(true).start()
        } catch (e: IOException) {
            problems += "su is not available on this device"
            return null
        }
        process.outputStream.close()
        val output = StringBuilder()
        thread(isDaemon = true, name = "phone-server-output") {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(output) { if (output.length < MAX_OUTPUT) output.appendLine(line) }
                }
            }
            process.waitFor()
            if (process.exitValue() != 0) arrived.cancel()
        }
        val connected = try {
            withTimeoutOrNull(CONNECT_TIMEOUT_MS) { arrived.await() }
        } catch (e: CancellationException) {
            if (!arrived.isCancelled) throw e
            null
        } finally {
            expected = null
        }
        if (connected == null) {
            process.destroy()
            problems += synchronized(output) { output.trim().lines().lastOrNull().orEmpty() }
        }
        return connected
    }

    companion object {
        const val AUTHORITY_SUFFIX = ".phoneserver"
        private const val PROCESS_SUFFIX = "phone"
        private const val SERVICE_VERSION = 1
        private const val CONNECT_TIMEOUT_MS = 20_000L
        private const val SU = "su"
        private const val UIDS_PER_USER = 100_000
        private const val MAX_OUTPUT = 4_000
    }
}

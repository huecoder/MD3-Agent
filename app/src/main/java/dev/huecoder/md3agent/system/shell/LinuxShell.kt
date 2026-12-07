package dev.huecoder.md3agent.system.shell

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest

class LinuxShell(private val context: Context, private val workspace: File) : Shell {
    private val base = File(context.filesDir, "linux")
    private val rootfs = File(base, "rootfs")
    private val installedMarker = File(base, ".installed")
    private val tempDir = File(context.cacheDir, "proot")

    fun status(): AccessStatus = if (installedMarker.exists()) AccessStatus.READY else AccessStatus.NOT_INSTALLED

    suspend fun install() = withContext(Dispatchers.IO) {
        base.mkdirs()
        rootfs.deleteRecursively()
        rootfs.mkdirs()
        val archive = File(context.cacheDir, ARCHIVE_NAME)
        try {
            download(archive)
            val extracted = ProcessRunner.run(listOf(TAR, "-xzf", archive.path, "-C", rootfs.path), EXTRACT_TIMEOUT_MS)
            check(extracted.exitCode == 0) { "Unpacking failed: ${extracted.stderr.ifBlank { extracted.stdout }.take(300)}" }
            File(rootfs, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
            installedMarker.writeText(ROOTFS_VERSION)
        } catch (e: Exception) {
            rootfs.deleteRecursively()
            throw e
        } finally {
            archive.delete()
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) {
        installedMarker.delete()
        base.deleteRecursively()
    }

    override suspend fun run(command: String, timeoutMs: Long): ShellResult {
        check(status() == AccessStatus.READY) { "Linux environment is not installed. Install it in Device access settings" }
        return runInterruptible(Dispatchers.IO) {
            workspace.mkdirs()
            tempDir.mkdirs()
            val libs = context.applicationInfo.nativeLibraryDir
            ProcessRunner.run(
                listOf(
                    "$libs/libproot.so", "--kill-on-exit", "--link2symlink", "-0",
                    "-r", rootfs.path,
                    "-b", "/dev", "-b", "/proc", "-b", "/sys",
                    "-b", "${workspace.path}:$GUEST_WORKSPACE",
                    "-w", GUEST_WORKSPACE,
                    "/usr/bin/env", "-i",
                    "HOME=/root", "TERM=xterm-256color", "LANG=C.UTF-8", "TMPDIR=/tmp",
                    "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                    "/bin/sh", "-c", command,
                ),
                timeoutMs,
                environment = mapOf(
                    "PROOT_LOADER" to "$libs/libproot-loader.so",
                    "PROOT_TMP_DIR" to tempDir.path,
                    "LD_LIBRARY_PATH" to libs,
                ),
            )
        }
    }

    private fun download(target: File) {
        val connection = URL(ROOTFS_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "Download failed: HTTP ${connection.responseCode}" }
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(connection.inputStream, digest).use { input -> target.outputStream().use { input.copyTo(it) } }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            check(hash == ROOTFS_SHA256) { "Downloaded file is corrupted" }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val GUEST_WORKSPACE = "/workspace"
        const val TAR = "/system/bin/tar"
        const val ROOTFS_VERSION = "3.25.0"
        const val ARCHIVE_NAME = "alpine-minirootfs-$ROOTFS_VERSION-aarch64.tar.gz"
        const val ROOTFS_URL = "https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/aarch64/$ARCHIVE_NAME"
        const val ROOTFS_SHA256 = "d5b86450b26f7c28fd3a9384615e5b7054d1fb16addcabd8444478598dfb7672"
        const val NETWORK_TIMEOUT_MS = 30_000
        const val EXTRACT_TIMEOUT_MS = 180_000L
    }
}

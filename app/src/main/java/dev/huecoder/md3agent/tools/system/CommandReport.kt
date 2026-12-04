package dev.huecoder.md3agent.tools.system

import dev.huecoder.md3agent.system.shell.ShellResult

private const val MAX_STREAM_CHARS = 12_000

internal fun ShellResult.describe(killedAfterSeconds: Long): String = buildString {
    if (timedOut) appendLine("Killed after $killedAfterSeconds s without finishing") else appendLine("Exit code: ${exitCode ?: "unknown"}")
    if (stdout.isNotEmpty()) append("stdout:\n").appendLine(stdout.clipped())
    if (stderr.isNotEmpty()) append("stderr:\n").appendLine(stderr.clipped())
    if (stdout.isEmpty() && stderr.isEmpty()) appendLine("No output")
}.trimEnd()

private fun String.clipped(): String {
    if (length <= MAX_STREAM_CHARS) return trimEnd()
    val half = MAX_STREAM_CHARS / 2
    return take(half) + "\n… ${length - MAX_STREAM_CHARS} characters cut …\n" + takeLast(half).trimEnd()
}

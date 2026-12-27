package dev.huecoder.md3agent.tools.system

import dev.huecoder.md3agent.data.settings.ShellMode
import dev.huecoder.md3agent.data.settings.ToolPermission
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.system.shell.ShellAccess
import dev.huecoder.md3agent.tools.ContextualTool
import dev.huecoder.md3agent.tools.ToolContext
import dev.huecoder.md3agent.tools.ToolOutcome
import dev.huecoder.md3agent.tools.booleanProperty
import dev.huecoder.md3agent.tools.integerProperty
import dev.huecoder.md3agent.tools.objectSchema
import dev.huecoder.md3agent.tools.optionalBoolean
import dev.huecoder.md3agent.tools.optionalInt
import dev.huecoder.md3agent.tools.requireString
import dev.huecoder.md3agent.tools.stringProperty
import kotlinx.serialization.json.JsonObject

class RunCommandTool(private val access: ShellAccess) : ContextualTool {
    override val defaultPermission = ToolPermission.ASK

    override val timeoutMs = MAX_WAIT_S * MS_PER_SECOND + TIMEOUT_GRACE_MS

    override val spec = ToolSpec(
        name = NAME,
        description = "Runs a shell command on the user's phone and returns its exit code, stdout and stderr. " +
            "Each call is a fresh non-interactive process: no TTY, no prompts, state does not carry over between calls. " +
            "Chain steps with && in one command. See the device access notes for which shell runs it and what it can reach. " +
            "A command that does not finish within timeout_seconds is not killed: it moves to the background and the call returns its id. " +
            "When it finishes you receive its result as a new message, so do not poll or sleep. Use ${StopCommandTool.NAME} to kill it.",
        parameters = objectSchema(required = listOf("command")) {
            stringProperty("command", "Shell command line")
            integerProperty("timeout_seconds", "How long to wait for the result before the command moves to the background, default $DEFAULT_WAIT_S", 1, MAX_WAIT_S.toInt())
            booleanProperty("background", "Start the command in the background right away without waiting for it")
        },
    )

    override fun promptNote(settings: ToolSettings): String = when (settings.access.shell) {
        ShellMode.SANDBOX -> "$NAME runs /system/bin/sh (toybox) inside this app's own sandbox, without root. " +
            "The working directory is the app workspace ${access.workspace.path}; other apps' data and most of shared storage are not reachable."
        ShellMode.LINUX -> "$NAME runs /bin/sh in an Alpine Linux userland (proot, fake root, aarch64, musl) inside this app. " +
            "The working directory /workspace is the app workspace. Install packages with apk add (for example apk add git python3 nodejs curl ffmpeg), they persist between calls. " +
            "No systemd, no docker; syscall-heavy tools run a few times slower than native."
        ShellMode.TERMUX -> "$NAME runs bash inside Termux as the Termux user, starting in its home directory. " +
            "Termux packages are available and more can be installed with pkg install -y. No root."
        ShellMode.SHIZUKU -> "$NAME runs sh through Shizuku with adb shell privileges: pm, am, cmd, settings, dumpsys, input and similar tools work, but there is no root."
        ShellMode.ROOT -> "$NAME runs as root (uid 0) through su. Everything on the device is reachable, so double check destructive commands."
    }

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        val commands = context.commands ?: return ToolOutcome.error("Background commands are unavailable here")
        val command = arguments.requireString("command")
        if (settings.phoneUse.hasBackground) ScreenCommands.refusal(command, context.isSubagent)?.let { return ToolOutcome.error(it) }
        val waitSeconds = (arguments.optionalInt("timeout_seconds") ?: DEFAULT_WAIT_S.toInt()).toLong().coerceIn(1, MAX_WAIT_S)
        val waitMs = if (arguments.optionalBoolean("background") == true) 0L else waitSeconds * MS_PER_SECOND
        return when (val outcome = commands.run(context.chatId, command, access.shell(settings.access.shell), waitMs)) {
            is BackgroundCommands.Outcome.Finished -> ToolOutcome(outcome.result.describe(waitSeconds), isError = outcome.result.exitCode == null)
            is BackgroundCommands.Outcome.Detached -> ToolOutcome(
                "Command #${outcome.id} is running in the background. You will get its result as a new message when it finishes. " +
                    "Carry on with other work or tell the user it is running; do not poll. Stop it with ${StopCommandTool.NAME}.",
            )
        }
    }

    companion object {
        const val NAME = "run_command"
        private const val DEFAULT_WAIT_S = 60L
        private const val MAX_WAIT_S = 300L
        private const val MS_PER_SECOND = 1_000L
        private const val TIMEOUT_GRACE_MS = 10_000L
    }
}

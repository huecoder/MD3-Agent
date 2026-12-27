package dev.huecoder.md3agent.tools.system

object ScreenCommands {
    private val STARTS = Regex("""\b(?:am|cmd\s+activity|cmd\s+-w\s+activity)\s+(?:start|start-activity)\b""")
    private val TOUCHES = Regex("""\b(?:monkey\s+-|input\s+(?:-d\s+\S+\s+)?(?:\w+\s+)?(?:tap|swipe|text|keyevent|keycombination|motionevent|draganddrop|roll|press)\b|uiautomator\s+(?:runtest|events))""")
    private val PICKS_DISPLAY = Regex("""--display\s+\d+""")

    fun refusal(command: String, isSubagent: Boolean): String? {
        val touches = STARTS.containsMatchIn(command) || TOUCHES.containsMatchIn(command)
        if (!touches || (!isSubagent && PICKS_DISPLAY.containsMatchIn(command))) return null
        return if (isSubagent) SUBAGENT else MAIN
    }

    private const val SUBAGENT = "Not run: this command acts on the screen the user is using. Open apps with phone_action open_app or open_link, they go to your own screen. " +
        "If an app does not open there, do not look for a way around it: say so in your report."
    private const val MAIN = "Not run: this command acts on the screen the user is using. Use phone_action open_app or open_link with screen=background, or screen=phone if the user wants it in front of them. " +
        "If only a command can do it and the user asked for it, add --display 0 to am start."
}

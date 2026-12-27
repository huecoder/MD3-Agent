package dev.huecoder.md3agent.system.control

import android.content.Context
import android.graphics.Rect
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.assistant.AssistantPresence

class PhoneDesk internal constructor(
    private val context: Context,
    val session: PhoneUseSession,
    assistant: AssistantPresence,
    private val host: suspend () -> PhoneHost?,
) : ScriptPhone {
    internal val reader = ScreenReader(context, assistant)
    private val screenshots = PhoneScreenshots()
    private val executor = PhoneExecutor(context, session, assistant, reader)

    override fun begin(chatId: String) = session.begin(chatId)

    override fun say(caption: String) = session.say(caption)

    override suspend fun read(say: String?, detailed: Boolean, find: ElementSelector?): ScreenReading? {
        val active = host() ?: return null
        session.say(say ?: context.getString(R.string.phone_use_looking))
        return executor.read(active, detailed, find)
    }

    suspend fun readPage(say: String?): String? {
        val active = host() ?: return null
        session.say(say ?: context.getString(R.string.phone_use_looking))
        return executor.page(active)
    }

    suspend fun screenshot(region: ScreenRegion, marks: Boolean, say: String? = null): ScreenshotResult {
        val active = host() ?: return ScreenshotResult.Failed(PhoneControl.NOT_CONNECTED)
        session.say(say ?: context.getString(R.string.phone_use_screenshot))
        val numbered = if (marks) reader.snapshot(active).also { reader.markShown(it, session.chatId.value) }.elements else emptyList()
        val area = when (region) {
            ScreenRegion.Full -> null
            is ScreenRegion.Area -> Rect(region.x, region.y, region.x + region.width, region.y + region.height)
            is ScreenRegion.Element -> {
                val element = reader.shown?.elements?.getOrNull(region.number - 1)
                    ?: return ScreenshotResult.Failed("No element [${region.number}] on the last screen, read it again with phone_screen")
                element.bounds.toRect().apply { inset(-ELEMENT_CROP_PADDING_PX, -ELEMENT_CROP_PADDING_PX) }
            }
        }
        return session.withOverlayHidden { screenshots.capture(active, area, numbered) }
    }

    override suspend fun run(request: PhoneRequest): PhoneReport? = run(request, guard = null)

    suspend fun run(request: PhoneRequest, guard: ActionGuard?): PhoneReport? = host()?.let { executor.run(it, request, guard) }

    suspend fun awaitCondition(condition: WaitCondition, timeoutMs: Long): WaitOutcome? =
        host()?.let { executor.awaitCondition(it, condition, timeoutMs) }

    private companion object {
        const val ELEMENT_CROP_PADDING_PX = 16
    }
}

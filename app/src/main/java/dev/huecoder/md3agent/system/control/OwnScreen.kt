package dev.huecoder.md3agent.system.control

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Display
import dev.huecoder.md3agent.system.server.AppTask
import dev.huecoder.md3agent.system.server.IPhoneServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.min
import kotlin.math.roundToInt

class OwnScreen private constructor(private val server: IPhoneServer, val size: Point, private val reader: ImageReader, private val thread: HandlerThread) {
    val session = PhoneUseSession()
    private val shown = ArrayDeque<Image>()
    private val latest = MutableStateFlow<Bitmap?>(null)
    val frame: StateFlow<Bitmap?> = latest.asStateFlow()

    private val front = MutableStateFlow<String?>(null)
    val app: StateFlow<String?> = front.asStateFlow()

    var displayId = 0
        private set

    val isAlive: Boolean get() = server.asBinder().isBinderAlive

    internal val connection: IPhoneServer get() = server

    internal fun showsApp(packageName: String?) {
        front.value = packageName
    }

    internal fun returnTo(packageName: String): Boolean {
        val task = tasksOn(displayId).firstOrNull { it.packageName == packageName } ?: return false
        server.focusTask(task.id)
        return true
    }

    fun giveToUser(): Boolean {
        val task = tasksOn(displayId).firstOrNull() ?: return false
        server.moveTask(task.id, Display.DEFAULT_DISPLAY)
        front.value = tasksOn(displayId).firstOrNull()?.packageName
        return true
    }

    fun takeFromUser(ownPackage: String): String? {
        val task = tasksOn(Display.DEFAULT_DISPLAY).firstOrNull { it.isVisible && !it.isHome && it.packageName != ownPackage } ?: return null
        server.moveTask(task.id, displayId)
        front.value = task.packageName
        return task.packageName
    }

    private fun tasksOn(display: Int): List<AppTask> = server.tasks(display).map(AppTask::decode)

    fun preview(): Bitmap? = picture()?.let { full ->
        Bitmap.createScaledBitmap(full, PREVIEW_WIDTH_PX, PREVIEW_WIDTH_PX * full.height / full.width, true).also { if (it !== full) full.recycle() }
    }

    fun picture(): Bitmap? = synchronized(shown) { latest.value?.copy(Bitmap.Config.ARGB_8888, false) }

    fun touch(action: Int, x: Float, y: Float) {
        runCatching { server.pointer(displayId, action, x, y) }
    }

    fun press(keyCode: Int) {
        runCatching { server.key(displayId, keyCode) }
    }

    fun showKeyboard(shown: Boolean) {
        runCatching { server.keyboard(displayId, shown) }
    }

    fun close() {
        runCatching { server.closeDisplay(displayId) }
        latest.value = null
        reader.setOnImageAvailableListener(null, null)
        thread.quitSafely()
        synchronized(shown) {
            shown.forEach(Image::close)
            shown.clear()
            reader.close()
        }
    }

    private fun takeFrame() = synchronized(shown) {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        val buffer = image.hardwareBuffer
        val bitmap = buffer?.let { Bitmap.wrapHardwareBuffer(it, ColorSpace.get(ColorSpace.Named.SRGB)) }
        buffer?.close()
        if (bitmap == null) return image.close()
        shown.addLast(image)
        latest.value = bitmap
        while (shown.size > KEPT_IMAGES) shown.removeFirst().close()
    }

    companion object {
        private const val SHORT_SIDE_PX = 720
        private const val PREVIEW_WIDTH_PX = 360
        private const val KEPT_IMAGES = 2
        private const val MAX_IMAGES = 4

        fun open(server: IPhoneServer, phone: Point, dpi: Int): OwnScreen {
            val scale = min(1f, SHORT_SIDE_PX.toFloat() / min(phone.x, phone.y))
            val size = Point(even(phone.x * scale), even(phone.y * scale))
            val reader = ImageReader.newInstance(
                size.x, size.y, PixelFormat.RGBA_8888, MAX_IMAGES,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
            )
            val thread = HandlerThread("own-screen").apply { start() }
            val screen = OwnScreen(server, size, reader, thread)
            reader.setOnImageAvailableListener({ screen.takeFrame() }, Handler(thread.looper))
            try {
                screen.displayId = server.openDisplay(reader.surface, size.x, size.y, (dpi * scale).roundToInt())
            } catch (e: Exception) {
                thread.quitSafely()
                reader.close()
                throw e
            }
            return screen
        }

        private fun even(value: Float): Int = value.roundToInt() / 2 * 2
    }
}

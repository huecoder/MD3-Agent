package dev.huecoder.md3agent.data.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import dev.huecoder.md3agent.ui.media.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class MediaInfo(
    val title: String?,
    val artist: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val picture: Bitmap?,
) {
    val aspectRatio: Float? get() = if (width > 0 && height > 0) width.toFloat() / height else null
}

class MediaMetadataLoader(private val scope: CoroutineScope) {
    private val cache = LruCache<String, MediaInfo>(CACHE_ENTRIES)

    suspend fun load(source: MediaSource, kind: MediaKind): MediaInfo? {
        cache.get(source.location)?.let { return it }
        if (!source.isPlayable) return null
        val work = scope.async(Dispatchers.IO) { runCatching { read(source, kind) }.getOrNull() }
        val info = withTimeoutOrNull(TIMEOUT_MS) { work.await() }
        if (info == null) work.cancel() else cache.put(source.location, info)
        return info
    }

    private fun read(source: MediaSource, kind: MediaKind): MediaInfo {
        val retriever = MediaMetadataRetriever()
        try {
            source.file?.let { retriever.setDataSource(it.path) } ?: retriever.setDataSource(source.location, emptyMap())
            val duration = retriever.text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var width = retriever.text(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var height = retriever.text(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if ((retriever.text(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0) % HALF_TURN != 0) {
                width = height.also { height = width }
            }
            val picture = when (kind) {
                MediaKind.AUDIO -> retriever.embeddedPicture?.let(::decodeCover)
                MediaKind.VIDEO -> frame(retriever, duration, width, height)
            }
            return MediaInfo(
                title = retriever.text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = retriever.text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                durationMs = duration,
                width = width,
                height = height,
                picture = picture,
            )
        } catch (e: RuntimeException) {
            throw IOException("Could not read the media file", e)
        } finally {
            retriever.release()
        }
    }

    private fun MediaMetadataRetriever.text(key: Int): String? = extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }

    private fun frame(retriever: MediaMetadataRetriever, durationMs: Long, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val scale = min(1f, FRAME_MAX_SIDE_PX.toFloat() / max(width, height))
        val atMicros = min(FRAME_AT_MICROS, durationMs * MICROS_PER_MILLI / FRAME_FRACTION)
        return retriever.getScaledFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (width * scale).roundToInt(), (height * scale).roundToInt())
    }

    private fun decodeCover(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > COVER_MAX_SIDE_PX) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val CACHE_ENTRIES = 24
        const val TIMEOUT_MS = 8_000L
        const val HALF_TURN = 180
        const val COVER_MAX_SIDE_PX = 512
        const val FRAME_MAX_SIDE_PX = 720
        const val FRAME_AT_MICROS = 1_000_000L
        const val MICROS_PER_MILLI = 1000L
        const val FRAME_FRACTION = 4L
    }
}

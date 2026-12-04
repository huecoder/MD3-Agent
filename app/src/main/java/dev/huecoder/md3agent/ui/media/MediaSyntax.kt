package dev.huecoder.md3agent.ui.media

import dev.huecoder.md3agent.ui.pictures.PictureSyntax
import dev.huecoder.md3agent.ui.pictures.TitledPicture

data class MediaItem(
    val kind: MediaKind,
    val location: String,
    val title: String,
    val subtitle: String?,
    val compact: Boolean,
    val cover: String?,
)

object MediaSyntax {
    fun line(line: String): MediaItem? {
        val single = PictureSyntax.titled(line)?.singleOrNull() ?: return null
        val kind = MediaKind.ofLocation(single.picture.url) ?: return null
        return item(kind, single)
    }

    private fun item(kind: MediaKind, titled: TitledPicture): MediaItem {
        val whole = titled.title.orEmpty().trim()
        val bar = whole.indexOf(SUBTITLE_SEPARATOR)
        val head = if (bar >= 0) whole.substring(0, bar) else whole
        val options = Options.parse(head)
        val subtitle = when {
            options == null -> PictureSyntax.caption(whole)
            bar >= 0 -> PictureSyntax.caption(whole.substring(bar + 1))
            else -> null
        }
        val applied = options ?: Options()
        return MediaItem(kind, titled.picture.url, titled.picture.description, subtitle, applied.compact, applied.cover)
    }

    private data class Options(val compact: Boolean = false, val cover: String? = null) {
        companion object {
            private val SEPARATORS = Regex("""[\s,;]+""")
            private const val COMPACT = "compact"
            private val COVER_KEYS = listOf("cover=", "poster=")

            fun parse(text: String): Options? {
                var options = Options()
                for (token in text.split(SEPARATORS).filter { it.isNotEmpty() }) {
                    val coverKey = COVER_KEYS.firstOrNull { token.startsWith(it, ignoreCase = true) }
                    options = when {
                        token.equals(COMPACT, ignoreCase = true) -> options.copy(compact = true)
                        coverKey != null && token.length > coverKey.length -> options.copy(cover = token.substring(coverKey.length))
                        else -> return null
                    }
                }
                return options
            }
        }
    }

    private const val SUBTITLE_SEPARATOR = '|'
}

package dev.huecoder.md3agent.feature.recap

import android.content.Context
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import dev.huecoder.md3agent.R
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.min

class WideLine(val letters: List<Path>, val height: Float)

class WideRow(val text: String, val top: Float, val height: Float)

object WideType {
    private enum class Face(@param:FontRes val font: Int?) { LATIN(R.font.google_sans_flex), CYRILLIC(R.font.roboto_flex), SYSTEM(null) }

    private data class Key(val text: String, val width: Int, val height: Int)

    private val lines = LruCache<Key, WideLine>(CACHE_SIZE)
    private val typefaces = HashMap<Face, Typeface>()

    fun line(context: Context, text: String, width: Float, height: Float): WideLine {
        val key = Key(text, width.toInt(), height.toInt())
        return lines[key] ?: fit(context, text, width, height).also { lines.put(key, it) }
    }

    fun stack(context: Context, texts: List<String>, width: Float, height: Float, gap: Float): List<WideRow> {
        if (texts.isEmpty()) return emptyList()
        val natural = texts.map { line(context, it, width, height).height }
        val scale = min(1f, (height - gap * (texts.size - 1)) / natural.sum())
        var top = 0f
        return texts.mapIndexed { index, text ->
            val row = WideRow(text, top, natural[index] * scale)
            top += row.height + gap
            row
        }
    }

    fun breakWords(context: Context, words: List<String>, width: Float, height: Float, gap: Float, most: Int = 3): List<String> {
        var best = listOf(words.joinToString(" "))
        var bestScore = Float.NEGATIVE_INFINITY
        fun visit(index: Int, current: List<String>) {
            if (index == words.size) {
                val heights = current.map { line(context, it, width, height).height }
                val total = heights.sum() + gap * (current.size - 1)
                val score = heights.min() * min(1f, height / total) * READABLE_WEIGHT + min(height, total) * FILL_WEIGHT
                if (score > bestScore) {
                    bestScore = score
                    best = current
                }
                return
            }
            if (current.isNotEmpty()) visit(index + 1, current.dropLast(1) + "${current.last()} ${words[index]}")
            if (current.size < most) visit(index + 1, current + words[index])
        }
        visit(0, emptyList())
        return best
    }

    private fun fit(context: Context, text: String, width: Float, height: Float): WideLine {
        val face = faceOf(text)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = typeface(context, face) }
        val sample = if (face == Face.SYSTEM) text else CAPITAL
        paint.textSize = PROBE_SIZE
        var size = height * PROBE_SIZE / ink(paint, sample).height().coerceAtLeast(1f)
        fun inkAt(axis: Float): RectF {
            paint.textSize = size
            if (face != Face.SYSTEM) paint.fontVariationSettings = "'wdth' $axis"
            return ink(paint, text)
        }
        var bounds = inkAt(NARROWEST)
        if (bounds.width() > width) {
            size *= width / bounds.width()
            bounds = inkAt(NARROWEST)
        } else if (face != Face.SYSTEM) {
            val widest = when (text.length) {
                1 -> WIDEST_SINGLE
                2 -> WIDEST_PAIR
                else -> WIDEST
            }
            bounds = inkAt(widest)
            if (bounds.width() > width) {
                var low = NARROWEST
                var high = widest
                repeat(SEARCH_STEPS) {
                    val middle = (low + high) / 2f
                    if (inkAt(middle).width() > width) high = middle else low = middle
                }
                bounds = inkAt(low)
            }
        }
        val capHeight = ink(paint, sample).height().coerceAtLeast(1f)
        val scaleX = min(MAX_STRETCH_X, width / bounds.width().coerceAtLeast(1f))
        val above = if (face == Face.SYSTEM) 0f else (-bounds.top - capHeight).takeIf { it > capHeight * OVERSHOOT } ?: 0f
        val below = if (face == Face.SYSTEM) 0f else bounds.bottom.takeIf { it > capHeight * OVERSHOOT } ?: 0f
        val inkHeight = above + capHeight + below
        val scaleY = min(MAX_STRETCH_Y, height / inkHeight)
        val matrix = Matrix().apply {
            setTranslate(-bounds.left, if (face == Face.SYSTEM) -bounds.top else above + capHeight)
            postScale(scaleX, scaleY)
        }
        return WideLine(letters(paint, text).onEach { it.transform(matrix) }, inkHeight * scaleY)
    }

    private fun letters(paint: Paint, text: String): List<Path> {
        if (text.any { it.code in JOINED_SCRIPTS }) return listOf(Path().also { paint.getTextPath(text, 0, text.length, 0f, 0f, it) })
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        val paths = ArrayList<Path>(text.length)
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            if (!text.substring(start, end).isBlank()) {
                val x = paint.getRunAdvance(text, 0, text.length, 0, text.length, false, start)
                paths += Path().also { paint.getTextPath(text, start, end, x, 0f, it) }
            }
            start = end
            end = breaks.next()
        }
        return paths
    }

    private fun ink(paint: Paint, text: String): RectF {
        val path = Path()
        paint.getTextPath(text, 0, text.length, 0f, 0f, path)
        return RectF().also { path.computeBounds(it, true) }
    }

    private fun faceOf(text: String): Face = when {
        text.all { it.code < LATIN_END || it in LATIN_EXTENDED || it in SHARED_LETTERS } -> Face.LATIN
        text.all { it.code < LATIN_END || it in CYRILLIC_AND_GREEK || it in SHARED_LETTERS } -> Face.CYRILLIC
        else -> Face.SYSTEM
    }

    private fun typeface(context: Context, face: Face): Typeface = typefaces.getOrPut(face) {
        face.font?.let { ResourcesCompat.getFont(context, it) } ?: Typeface.create(Typeface.DEFAULT, SYSTEM_WEIGHT, false)
    }

    private const val CACHE_SIZE = 160
    private const val PROBE_SIZE = 200f
    private const val CAPITAL = "H"
    private const val NARROWEST = 25f
    private const val WIDEST = 151f
    private const val WIDEST_PAIR = 128f
    private const val WIDEST_SINGLE = 96f
    private const val SEARCH_STEPS = 9
    private const val MAX_STRETCH_X = 1.15f
    private const val MAX_STRETCH_Y = 1.28f
    private const val OVERSHOOT = 0.05f
    private const val SYSTEM_WEIGHT = 800
    private const val READABLE_WEIGHT = 1.2f
    private const val FILL_WEIGHT = 0.25f
    private const val LATIN_END = 0x180
    private val LATIN_EXTENDED = '\u1EA0'..'\u1EF9'
    private val CYRILLIC_AND_GREEK = '\u0370'..'\u052F'
    private val JOINED_SCRIPTS = 0x0590..0x109F
    private const val SHARED_LETTERS = "\u2018\u2019\u2026\u01A0\u01A1\u01AF\u01B0"
}

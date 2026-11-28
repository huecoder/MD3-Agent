package dev.huecoder.md3agent.ui.text

data class QuoteSpan(val start: Int, val end: Int, val quote: String)

data class QuotePill(val visualStart: Int, val visualEnd: Int, val span: QuoteSpan)

class QuoteDisplay(val replacements: List<Pair<QuoteSpan, String>>, val pills: List<QuotePill>)

object QuoteMarks {
    const val OPEN = '\uE020'
    const val CLOSE = '\uE021'
    private const val LABEL_CHARS = 15
    private const val ELLIPSIS = "…"
    private const val OPENING_QUOTE = '“'
    private const val CLOSING_QUOTE = '”'
    private const val ICON_ROOM = "\u2007\u2007\u2007"
    private const val CLOSE_ROOM = "\u2007\u2007\u2007"
    private const val NO_BREAK_SPACE = '\u00A0'
    private val WHITESPACE = Regex("""\s+""")
    private val EXTRA_BLANK_LINES = Regex("""\n{3,}""")

    fun hasQuotes(text: CharSequence): Boolean = text.contains(OPEN)

    fun token(quote: String): String = "$OPEN${quote.filterNot { it == OPEN || it == CLOSE }.trim()}$CLOSE"

    fun appended(text: String, quote: String): String = buildString {
        append(text)
        if (text.isNotEmpty() && !text.last().isWhitespace()) append(' ')
        append(token(quote))
        append(' ')
    }

    fun spans(text: CharSequence): List<QuoteSpan> {
        val spans = mutableListOf<QuoteSpan>()
        var open = -1
        text.forEachIndexed { index, char ->
            when (char) {
                OPEN -> open = index
                CLOSE -> if (open >= 0) {
                    spans += QuoteSpan(open, index + 1, text.substring(open + 1, index))
                    open = -1
                }
            }
        }
        return spans
    }

    fun label(quote: String): String {
        val flat = quote.replace(WHITESPACE, " ").trim()
        val cut = if (flat.length > LABEL_CHARS) flat.take(LABEL_CHARS).trimEnd() + ELLIPSIS else flat
        return cut.replace(' ', NO_BREAK_SPACE)
    }

    fun display(text: CharSequence): QuoteDisplay {
        val spans = spans(text)
        var shift = 0
        val replacements = mutableListOf<Pair<QuoteSpan, String>>()
        val pills = spans.map { span ->
            val shown = ICON_ROOM + label(span.quote) + CLOSE_ROOM
            replacements += span to shown
            val start = span.start + shift
            shift += shown.length - (span.end - span.start)
            QuotePill(start, start + shown.length, span)
        }
        return QuoteDisplay(replacements, pills)
    }

    fun brokenRanges(before: String, after: String): List<IntRange>? {
        val prefix = before.commonPrefixWith(after).length
        val suffix = before.substring(prefix).commonSuffixWith(after.substring(prefix)).length
        val removedEnd = before.length - suffix
        val insertedEnd = after.length - suffix
        val touched = spans(before).filter { it.start < removedEnd && it.end > prefix || (prefix == removedEnd && prefix > it.start && prefix < it.end) }
        if (touched.isEmpty()) return emptyList()
        if (prefix == removedEnd) return null
        val ranges = touched.flatMap { span ->
            listOfNotNull(
                (span.start until prefix).takeIf { span.start < prefix },
                (insertedEnd until insertedEnd + (span.end - removedEnd)).takeIf { span.end > removedEnd },
            )
        }
        return ranges.sortedBy { it.first }
    }

    fun withoutStrayMarks(text: String): String {
        if (!text.contains(OPEN) && !text.contains(CLOSE)) return text
        val kept = BooleanArray(text.length) { text[it] != OPEN && text[it] != CLOSE }
        spans(text).forEach { span ->
            kept[span.start] = true
            kept[span.end - 1] = true
        }
        return text.filterIndexed { index, _ -> kept[index] }
    }

    fun expand(text: String): String {
        if (!hasQuotes(text)) return text
        val out = StringBuilder()
        var copied = 0
        spans(text).forEach { span ->
            val before = text.substring(copied, span.start).trimEnd(' ', '\t')
            out.append(if (copied > 0) before.trimStart(' ', '\t') else before)
            val block = span.quote.trim().lines().joinToString("\n") { "> $it".trimEnd() }
            out.append("\n\n").append(block).append("\n\n")
            copied = span.end
        }
        out.append(text.substring(copied).trimStart(' ', '\t'))
        return withoutStrayMarks(out.toString()).replace(EXTRA_BLANK_LINES, "\n\n").trim()
    }

    fun withoutQuotes(text: String): String {
        if (!hasQuotes(text)) return text
        val out = StringBuilder()
        var copied = 0
        spans(text).forEach { span ->
            out.append(text, copied, span.start).append(' ')
            copied = span.end
        }
        out.append(text, copied, text.length)
        return withoutStrayMarks(out.toString())
    }

    fun plain(text: String): String {
        if (!hasQuotes(text)) return text
        val out = StringBuilder()
        var copied = 0
        spans(text).forEach { span ->
            out.append(text, copied, span.start).append(OPENING_QUOTE).append(span.quote.trim()).append(CLOSING_QUOTE)
            copied = span.end
        }
        out.append(text, copied, text.length)
        return withoutStrayMarks(out.toString())
    }
}

package dev.huecoder.md3agent.ui.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteMarksTest {
    private val quote = QuoteMarks.token("the cache is cleared on every launch")
    private val text = "Why $quote and not weekly?"

    @Test
    fun deletingThePillEdgeRemovesTheWholePill() {
        val closeAt = text.indexOf(QuoteMarks.CLOSE)
        val after = text.removeRange(closeAt, closeAt + 1)
        val ranges = QuoteMarks.brokenRanges(text, after)!!
        val healed = ranges.asReversed().fold(after) { current, range -> current.removeRange(range) }
        assertEquals("Why  and not weekly?", healed)
    }

    @Test
    fun typingAroundThePillIsUntouched() {
        assertEquals(emptyList<IntRange>(), QuoteMarks.brokenRanges(text, text.replace("Why", "So why")))
        assertNull(QuoteMarks.brokenRanges(text, text.replace("cache is", "cache really is")))
    }

    @Test
    fun sendingExpandsPillsIntoQuoteBlocksInPlace() {
        assertEquals("Why\n\n> the cache is cleared on every launch\n\nand not weekly?", QuoteMarks.expand(text))
        assertEquals("Why “the cache is cleared on every launch” and not weekly?", QuoteMarks.plain(text))
    }

    @Test
    fun labelsKeepFifteenCharactersOnOneLine() {
        val label = QuoteMarks.label("the cache is cleared on every launch")
        assertEquals("the cache is cl…", label.replace('\u00A0', ' '))
        assertTrue(' ' !in label)
        val pill = QuoteMarks.display(text).pills.single()
        assertEquals(4, pill.visualStart)
    }
}

package dev.huecoder.md3agent.voice.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranscriptBuilderTest {
    @Test
    fun committedWordsAreJoinedWithSpaces() {
        val builder = TranscriptBuilder()
        builder.apply("""[{"type":"commit","words":[{"text":"Hello,","start":0.5,"end":0.9},{"text":"world.","start":1.0,"end":1.4}]}]""")
        assertEquals("Hello, world.", builder.finalText)
    }

    @Test
    fun joinedWordsHaveNoSpaceBefore() {
        val builder = TranscriptBuilder()
        builder.apply("""[{"type":"commit","words":[{"text":"你","start":0,"end":1},{"text":"好","start":1,"end":2,"join":true}]}]""")
        assertEquals("你好", builder.finalText)
    }

    @Test
    fun partialIsLiveButNotFinal() {
        val builder = TranscriptBuilder()
        builder.apply("""[{"type":"commit","words":[{"text":"See","start":0,"end":1}]},{"type":"partial","open":[{"text":"you","start":1,"end":2}],"tail":[{"text":"soon","start":2,"end":3}]}]""")
        assertEquals("See", builder.finalText)
        assertEquals("See you soon", builder.liveText)
    }

    @Test
    fun commitClearsPartialAndReplaceRewritesText() {
        val builder = TranscriptBuilder()
        builder.apply("""[{"type":"partial","open":[{"text":"a","start":0,"end":1}],"tail":[]},{"type":"commit","words":[{"text":"A","start":0,"end":1}]}]""")
        assertEquals("A", builder.liveText)
        builder.apply("""[{"type":"replace","words":[{"text":"A","start":0,"end":1},{"text":"\n\n","start":1,"end":1,"join":true},{"text":"B","start":2,"end":3}]}]""")
        assertEquals("A\n\nB", builder.finalText)
    }

    @Test
    fun brokenJsonIsIgnored() {
        val builder = TranscriptBuilder()
        builder.apply("not json")
        builder.apply(null)
        assertEquals("", builder.finalText)
    }

    @Test
    fun routePrefersTheRequestedLanguage() {
        val installed = listOf("fr-de", "en-ru-uk")
        assertEquals(LocalRoute("en-ru-uk", "ru"), chooseRoute(installed, "ru-RU", "de"))
        assertEquals(LocalRoute("fr-de", null), chooseRoute(listOf("fr-de"), "de", "en").let { it?.copy(langs = null) })
    }

    @Test
    fun routeFallsBackToDeviceLanguageThenFirstModel() {
        val installed = listOf("fr-de", "en-ru-uk")
        assertEquals(LocalRoute("fr-de", null), chooseRoute(installed, "", "de"))
        assertEquals(LocalRoute("en-ru-uk", null), chooseRoute(installed, "", "ru"))
        assertEquals(LocalRoute("en-ru-uk", null), chooseRoute(installed, "ja", "ja"))
        assertNull(chooseRoute(emptyList(), "ru", "ru"))
    }

    @Test
    fun singleLanguageModelNeedsNoLanguageList() {
        assertEquals(LocalRoute("ja", null), chooseRoute(listOf("ja"), "ja", "en"))
    }
}

package dev.huecoder.md3agent.subagents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelMatchTest {
    private val models = listOf(
        ModelCandidate("router", "vendor/gemini-4-flash-lite", "Gemini 4 Flash Lite", preferred = false),
        ModelCandidate("router", "vendor/gemini-4-flash", "Gemini 4 Flash", preferred = false),
        ModelCandidate("own", "deepseek-flash", null, preferred = true),
        ModelCandidate("router", "vendor/deepseek-flash", "DeepSeek Flash", preferred = false),
    )

    @Test
    fun `an exact name wins over a longer one`() = assertEquals("vendor/gemini-4-flash", ModelMatch.pick("Gemini 4 Flash", models)?.modelId)

    @Test
    fun `words match in any form and the chat's provider goes first`() {
        assertEquals("vendor/gemini-4-flash", ModelMatch.pick("gemini flash", models)?.modelId)
        assertEquals("own", ModelMatch.pick("deepseek flash", models)?.providerId)
    }

    @Test
    fun `an unknown name gives suggestions`() {
        assertNull(ModelMatch.pick("gemini pro", models))
        assertEquals(listOf("vendor/gemini-4-flash-lite", "vendor/gemini-4-flash"), ModelMatch.suggestions("gemini pro", models))
    }
}

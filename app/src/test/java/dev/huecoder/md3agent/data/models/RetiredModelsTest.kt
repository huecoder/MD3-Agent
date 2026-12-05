package dev.huecoder.md3agent.data.models

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetiredModelsTest {
    @Test
    fun `retires the text gemini 2_5 flash models`() {
        assertTrue(RetiredModels.isRetired("gemini-2.5-flash"))
        assertTrue(RetiredModels.isRetired("gemini-2.5-flash-lite"))
        assertTrue(RetiredModels.isRetired("gemini-2.5-flash-preview-09-2025"))
    }

    @Test
    fun `keeps gemini 2_5 image and speech models and everything else`() {
        assertFalse(RetiredModels.isRetired("gemini-2.5-flash-image"))
        assertFalse(RetiredModels.isRetired("gemini-2.5-flash-preview-tts"))
        assertFalse(RetiredModels.isRetired("gemini-3.6-flash"))
        assertFalse(RetiredModels.isRetired("openai/gpt-4o"))
    }
}

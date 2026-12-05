package dev.huecoder.md3agent.llm.models

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelDisplayNameTest {
    @Test
    fun `deepseek ids keep their hyphens`() {
        assertEquals("DeepSeek-Flash", ModelDisplayName.of("deepseek-flash"))
        assertEquals("DeepSeek-V4-Pro", ModelDisplayName.of("deepseek-v4-pro"))
        assertEquals("DeepSeek-V4.1-Flash", ModelDisplayName.of("deepseek-v4.1-flash"))
        assertEquals("DeepSeek-V4-Flash", ModelDisplayName.of("deepseek-v4-flash"))
        assertEquals("DeepSeek-V4-Flash-Vision-Exp", ModelDisplayName.of("deepseek-v4-flash-vision-exp"))
    }

    @Test
    fun `gpt ids keep the version and separate a nickname`() {
        assertEquals("GPT-5.6 Luna", ModelDisplayName.of("gpt-5.6-luna"))
        assertEquals("GPT-5.6 Sol", ModelDisplayName.of("gpt-5.6-sol"))
        assertEquals("GPT-6 Astra", ModelDisplayName.of("gpt-6-astra"))
        assertEquals("GPT-Image-2", ModelDisplayName.of("gpt-image-2"))
        assertEquals("GPT-4o", ModelDisplayName.of("gpt-4o"))
        assertEquals("GPT-4o", ModelDisplayName.of("gpt4o"))
    }

    @Test
    fun `grok ids are spaced`() {
        assertEquals("Grok 4.7", ModelDisplayName.of("grok-4.7"))
        assertEquals("Grok Build 0.1", ModelDisplayName.of("grok-build-0.1"))
    }

    @Test
    fun `composer ids drop the vendor prefix`() {
        assertEquals("Composer 2.5", ModelDisplayName.of("grok-composer-2.5-fast"))
    }

    @Test
    fun `short drops compact, dashed and at sign dates`() {
        assertEquals("claude-sonnet-4-5", ModelDisplayName.short("claude-sonnet-4-5-20250929"))
        assertEquals("gpt-4o", ModelDisplayName.short("gpt-4o-2024-08-06"))
        assertEquals("claude-3-opus", ModelDisplayName.short("claude-3-opus@20240229"))
    }

    @Test
    fun `short keeps names without a date`() {
        assertEquals("kimi-k3", ModelDisplayName.short("kimi-k3"))
    }

    @Test
    fun `short does not erase a bare date`() {
        assertEquals("20250929", ModelDisplayName.short("20250929"))
    }

    @Test
    fun `date suffixes are dropped before formatting`() {
        assertEquals("GPT-4o", ModelDisplayName.of("gpt-4o-2024-08-06"))
        assertEquals("Claude Sonnet 4.5", ModelDisplayName.of("claude-sonnet-4-5-20250929"))
        assertEquals("Claude 3 Opus", ModelDisplayName.of("claude-3-opus@20240229"))
    }

    @Test
    fun `names with capitals or spaces are left alone`() {
        assertEquals("Friendly name", ModelDisplayName.of("Friendly name"))
        assertEquals("Claude Sonnet 4.5", ModelDisplayName.of("Claude Sonnet 4.5"))
        assertEquals("Gemini 2.5 Flash", ModelDisplayName.of("Gemini 2.5 Flash"))
    }

    @Test
    fun `provider namespaces are stripped`() {
        assertEquals("GPT-4o", ModelDisplayName.of("openai/gpt-4o"))
        assertEquals("DeepSeek-V4-Flash", ModelDisplayName.of("deepseek-ai/deepseek-v4-flash"))
    }

    @Test
    fun `spaced families name their series`() {
        assertEquals("Qwen 2.5 27B", ModelDisplayName.of("qwen-2-5-27b"))
        assertEquals("Kimi k3", ModelDisplayName.of("kimi-k3"))
        assertEquals("GLM 4.6", ModelDisplayName.of("glm-4.6"))
        assertEquals("Claude Sonnet 5.5", ModelDisplayName.of("claude-sonnet-5-5"))
    }

    @Test
    fun `o series keeps its lowercase prefix`() {
        assertEquals("o3 Mini", ModelDisplayName.of("o3-mini"))
    }

    @Test
    fun `latest suffixes are dropped`() {
        assertEquals("ChatGPT 4o", ModelDisplayName.of("chatgpt-4o-latest"))
        assertEquals("Gemini 2.5 Flash", ModelDisplayName.of("gemini-2.5-flash-latest"))
    }

    @Test
    fun `a bare date is not erased`() {
        assertEquals("20250929", ModelDisplayName.of("20250929"))
    }

    @Test
    fun `blank ids stay blank`() {
        assertEquals("", ModelDisplayName.of(""))
    }

    @Test
    fun `versions written without a dot are joined`() {
        assertEquals("DeepSeek-V4.1-Flash", ModelDisplayName.of("deepseek-v4-1-flash"))
        assertEquals("GPT-5.6", ModelDisplayName.of("gpt-5-6"))
        assertEquals("Qwen 27B", ModelDisplayName.of("qwen-27b"))
        // A tier that carries its own number is not a second half of the version.
        assertEquals("Claude Sonnet 5.5 Preview", ModelDisplayName.of("claude-sonnet-5-5-preview"))
    }

    @Test
    fun `ids outside the known families come back untouched`() {
        // No table describes these vendors, so the id is what the user sees: no capitalising, no
        // re-joining of numbers, no guessing at a series.
        assertEquals("acme-model-one", ModelDisplayName.of("acme-model-one"))
        assertEquals("zhipu-chatpro-1", ModelDisplayName.of("zhipu-chatpro-1"))
        assertEquals("some-thing-very-new-v2", ModelDisplayName.of("some-thing-very-new-v2"))
        assertEquals("foo-bar", ModelDisplayName.of("/v1/models/foo-bar"))
        assertEquals("latest", ModelDisplayName.of("latest"))
        assertEquals("internal-model-20260331", ModelDisplayName.of("internal-model-20260331"))
        assertEquals("7", ModelDisplayName.of("7"))
    }

    @Test
    fun `an unrecognised shape keeps the id exactly`() {
        listOf(
            "acme-model-one",
            "zhipu-chatpro-1",
            "some-thing-very-new-v2",
            "foo-2-0",
            "internal-model-20260331",
            "chatpro-2025-08-06",
            "acme-model-20260331",
            "7",
            "opt-1",
        ).forEach { id ->
            assertEquals("display of $id", id, ModelDisplayName.of(id))
        }
    }

    @Test
    fun `a version glued to a word is split but kept`() {
        assertEquals("Qwen 3 Max", ModelDisplayName.of("qwen3-max"))
        assertEquals("GLM 4", ModelDisplayName.of("glm4"))
    }
}

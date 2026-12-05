package dev.huecoder.md3agent.conversation

import dev.huecoder.md3agent.data.models.OPENROUTER_FREE_MODEL
import dev.huecoder.md3agent.data.settings.AgentSettings
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.AppSettings
import dev.huecoder.md3agent.data.settings.ChatSettings
import dev.huecoder.md3agent.data.settings.FailoverEntry
import dev.huecoder.md3agent.data.settings.FailoverSettings
import dev.huecoder.md3agent.data.settings.InterfaceSettings
import dev.huecoder.md3agent.data.settings.ModelSelection
import dev.huecoder.md3agent.data.settings.NetworkSettings
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.data.settings.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class FailoverPlanTest {
    private val gemini = ProviderProfile("gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta", format = ApiFormat.GEMINI)
    private val openRouter = ProviderProfile("or", "OpenRouter", "https://openrouter.ai/api/v1", format = ApiFormat.OPENAI)
    private val other = ProviderProfile("other", "Other", "https://api.example.com/v1", format = ApiFormat.OPENAI)

    private fun settings(
        providers: List<ProviderProfile>,
        failover: FailoverSettings = FailoverSettings(),
        active: ModelSelection? = null,
    ) = AppSettings(
        providers = providers,
        activeSelection = active,
        agents = AgentSettings(),
        network = NetworkSettings(),
        tools = ToolSettings(),
        chat = ChatSettings(),
        voice = VoiceSettings(),
        ui = InterfaceSettings(),
        failover = failover,
    )

    private fun target(provider: ProviderProfile, modelId: String) = ResolvedModel(provider, modelId, null)

    @Test
    fun `disabled failover keeps only the primary model`() {
        val base = target(gemini, "gemini-3.6-flash")
        val chain = FailoverPlan.chain(base, settings(listOf(gemini, openRouter), FailoverSettings(enabled = false)))

        assertEquals(listOf(base), chain)
    }

    @Test
    fun `a gemini flash primary falls back to flash lite and then the free openrouter model`() {
        val base = target(gemini, "gemini-3.6-flash")

        val chain = FailoverPlan.chain(base, settings(listOf(gemini, openRouter)))

        assertEquals(
            listOf("gemini-3.6-flash", "gemini-3.5-flash-lite", OPENROUTER_FREE_MODEL),
            chain.map { it.modelId },
        )
    }

    @Test
    fun `a gemini flash lite primary falls back to the larger flash model`() {
        val base = target(gemini, "gemini-3.5-flash-lite")

        val chain = FailoverPlan.chain(base, settings(listOf(gemini)))

        assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.6-flash"), chain.map { it.modelId })
    }

    @Test
    fun `configured backups come before implicit ones and duplicates collapse`() {
        val base = target(other, "primary")
        val failover = FailoverSettings(
            chain = listOf(
                FailoverEntry("gemini", "gemini-3.5-flash-lite"),
                FailoverEntry("other", "primary"),
                FailoverEntry("missing", "gone"),
            ),
        )

        val chain = FailoverPlan.chain(base, settings(listOf(other, gemini, openRouter), failover))

        assertEquals(
            listOf("primary", "gemini-3.5-flash-lite", "gemini-3.6-flash", OPENROUTER_FREE_MODEL),
            chain.map { it.modelId },
        )
    }
}

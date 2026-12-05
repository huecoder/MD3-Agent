package dev.huecoder.md3agent.conversation

import dev.huecoder.md3agent.data.models.OPENROUTER_FREE_MODEL
import dev.huecoder.md3agent.data.models.isOpenRouter
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.AppSettings
import dev.huecoder.md3agent.data.settings.ProviderProfile

/**
 * Builds the ordered list of models a reply may use. The primary model always
 * comes first. When failover is enabled, the user's configured backups follow,
 * then implicit Gemini and OpenRouter fallbacks when those providers exist.
 */
internal object FailoverPlan {
    const val GEMINI_PRIMARY_MODEL = "gemini-3.6-flash"
    const val GEMINI_BACKUP_MODEL = "gemini-3.5-flash-lite"

    fun chain(base: ResolvedModel, settings: AppSettings): List<ResolvedModel> {
        if (!settings.failover.enabled) return listOf(base)
        val targets = mutableListOf(base)
        settings.failover.chain.forEach { entry ->
            settings.provider(entry.providerId)?.let { provider ->
                targets += ResolvedModel(provider, entry.modelId, null)
            }
        }
        targets += implicit(base, settings.providers)
        return targets.distinctBy { it.provider.id to it.modelId }
    }

    fun implicit(base: ResolvedModel, providers: List<ProviderProfile>): List<ResolvedModel> {
        val fallbacks = mutableListOf<ResolvedModel>()
        val geminiProviders = providers.filter { it.format == ApiFormat.GEMINI }
        val gemini = geminiProviders.firstOrNull { it.id == base.provider.id } ?: geminiProviders.firstOrNull()
        if (gemini != null) {
            val alternate = if (base.modelId == GEMINI_PRIMARY_MODEL) GEMINI_BACKUP_MODEL else GEMINI_PRIMARY_MODEL
            if (alternate != base.modelId || gemini.id != base.provider.id) {
                fallbacks += ResolvedModel(gemini, alternate, null)
            }
        }
        providers.firstOrNull { it.isOpenRouter() }?.let { openRouter ->
            fallbacks += ResolvedModel(openRouter, OPENROUTER_FREE_MODEL, null)
        }
        return fallbacks
    }
}

package dev.huecoder.md3agent.data.models

import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.models.ModelInfo
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Model id that asks an OpenRouter provider to pick a free model at request time. */
const val OPENROUTER_FREE_MODEL = "openrouterfree"

const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"

fun ProviderProfile.isOpenRouter(): Boolean {
    val host = baseUrl.trim().toHttpUrlOrNull()?.host?.lowercase() ?: return false
    return host == "openrouter.ai" || host.endsWith(".openrouter.ai")
}

fun ModelInfo.isFreeModel(): Boolean {
    val price = pricing ?: return id.endsWith(FREE_SUFFIX, ignoreCase = true)
    return price.inputPerMillion == 0.0 && price.outputPerMillion == 0.0
}

/**
 * Picks a free model that is most likely to work as the agent's chat model:
 * tool support first, then the largest context window.
 */
fun List<ModelInfo>.bestFreeModel(): ModelInfo? = asSequence()
    .filter { it.isFreeModel() }
    .sortedWith(
        compareByDescending<ModelInfo> { it.toolUse == true }
            .thenByDescending { it.contextLength ?: 0 },
    )
    .firstOrNull()

private const val FREE_SUFFIX = ":free"

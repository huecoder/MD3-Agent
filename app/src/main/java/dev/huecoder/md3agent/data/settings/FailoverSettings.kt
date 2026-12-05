package dev.huecoder.md3agent.data.settings

import kotlinx.serialization.Serializable

/** One model that can answer when the primary model is out of quota. */
@Serializable
data class FailoverEntry(val providerId: String, val modelId: String)

/**
 * Ordered backup models used when the primary one fails with a quota error.
 * The chain is only ever consulted while [enabled] is true.
 */
@Serializable
data class FailoverSettings(
    val enabled: Boolean = true,
    val chain: List<FailoverEntry> = emptyList(),
)

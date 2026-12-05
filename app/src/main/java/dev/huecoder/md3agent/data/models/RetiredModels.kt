package dev.huecoder.md3agent.data.models

/**
 * Models that the provider still lists but refuses to serve to new accounts.
 * Keeping them out of the picker avoids a first reply that can only fail.
 */
object RetiredModels {
    private const val GEMINI_25_FLASH = "gemini-2.5-flash"

    fun isRetired(modelId: String): Boolean {
        if (!modelId.startsWith(GEMINI_25_FLASH)) return false
        if (modelId.contains("-image") || modelId.contains("-tts")) return false
        return true
    }
}

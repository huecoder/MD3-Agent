package dev.huecoder.md3agent.data.settings

import kotlinx.serialization.Serializable

@Serializable
data class ChatGptAuth(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val accountId: String,
) {
    fun expiresWithin(marginMillis: Long, nowMillis: Long): Boolean = expiresAtMillis - nowMillis <= marginMillis

    companion object {
        const val BASE_URL = "https://chatgpt.com/backend-api/codex"
    }
}

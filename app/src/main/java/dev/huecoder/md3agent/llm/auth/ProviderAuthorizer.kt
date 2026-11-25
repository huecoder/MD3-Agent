package dev.huecoder.md3agent.llm.auth

import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.data.settings.SettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun interface ProviderAuthorizer {
    suspend fun authorize(provider: ProviderProfile): ProviderProfile

    companion object {
        val None = ProviderAuthorizer { it }
    }
}

class ChatGptTokenAuthorizer(
    private val settings: SettingsRepository,
    private val authClient: ChatGptAuthClient,
    private val clock: () -> Long = System::currentTimeMillis,
) : ProviderAuthorizer {
    private val refreshLock = Mutex()

    override suspend fun authorize(provider: ProviderProfile): ProviderProfile {
        val current = provider.chatGptAuth ?: return provider
        if (!current.expiresWithin(REFRESH_MARGIN_MILLIS, clock())) return provider
        return refreshLock.withLock {
            val stored = settings.current().provider(provider.id)
            val latest = stored?.chatGptAuth ?: current
            if (!latest.expiresWithin(REFRESH_MARGIN_MILLIS, clock())) return@withLock provider.copy(chatGptAuth = latest)
            val renewed = authClient.refresh(latest)
            stored?.let { settings.upsertProvider(it.copy(chatGptAuth = renewed)) }
            provider.copy(chatGptAuth = renewed)
        }
    }

    private companion object {
        const val REFRESH_MARGIN_MILLIS = 5 * 60 * 1000L
    }
}

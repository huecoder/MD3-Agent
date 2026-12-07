package dev.huecoder.md3agent.llm

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.auth.ProviderAuthorizer
import dev.huecoder.md3agent.llm.models.ModelInfo
import dev.huecoder.md3agent.llm.models.ModelInfoParser
import dev.huecoder.md3agent.net.HttpClientProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

class ModelCatalogClient(
    private val httpClients: HttpClientProvider,
    private val authorizer: ProviderAuthorizer = ProviderAuthorizer.None,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listModels(provider: ProviderProfile): List<String> = listModelInfo(provider).map { it.id }

    suspend fun listModelInfo(provider: ProviderProfile, withDetails: Boolean = false): List<ModelInfo> = withContext(Dispatchers.IO) {
        val authorized = authorizer.authorize(provider)
        val endpoint = ProviderEndpoint(authorized)
        val url = endpoint.url(MODELS_PATH).newBuilder().apply {
            when (provider.format) {
                ApiFormat.OPENAI, ApiFormat.ELEVENLABS, ApiFormat.DEEPSEEK -> Unit
                ApiFormat.OPENAI_RESPONSES -> if (authorized.chatGptAuth != null) addQueryParameter("client_version", CODEX_CLIENT_VERSION)
                ApiFormat.ANTHROPIC -> addQueryParameter("limit", PAGE_SIZE)
                ApiFormat.GEMINI -> addQueryParameter("pageSize", PAGE_SIZE)
            }
        }.build()
        val request = endpoint.authorizedRequest(url).get().build()
        try {
            httpClients.current().newCall(request).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    throw ProviderException.Http(response.code, "HTTP ${response.code}: ${body.take(ERROR_PREVIEW_CHARS)}")
                }
                ModelInfoParser.parseList(json.parseToJsonElement(body), withDetails)
            }
        } catch (e: IOException) {
            throw ProviderException.Network(e)
        } catch (e: SerializationException) {
            throw ProviderException.MalformedResponse(UNKNOWN_FORMAT)
        } catch (e: IllegalArgumentException) {
            throw ProviderException.MalformedResponse(UNKNOWN_FORMAT)
        }
    }

    private companion object {
        const val MODELS_PATH = "models"
        const val CODEX_CLIENT_VERSION = "0.171.0"
        const val PAGE_SIZE = "1000"
        const val ERROR_PREVIEW_CHARS = 300
        const val UNKNOWN_FORMAT = "Server returned the model list in an unknown format"
    }
}

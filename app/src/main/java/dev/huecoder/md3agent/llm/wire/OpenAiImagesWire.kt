package dev.huecoder.md3agent.llm.wire

import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.llm.ChatTurn
import dev.huecoder.md3agent.llm.CompletionEvent
import dev.huecoder.md3agent.llm.ProviderEndpoint
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.TokenUsage
import dev.huecoder.md3agent.llm.isOfficialOpenAi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64

object OpenAiImagesWire {
    private const val GENERATIONS_PATH = "images/generations"
    private const val EDITS_PATH = "images/edits"
    private const val IMAGE_FIELD = "image[]"
    private const val GENERATED_MIME_TYPE = "image/png"
    private const val FINISH_STOP = "stop"
    private val IMAGE_MODEL = Regex("^gpt-image")

    fun handles(provider: ProviderProfile, model: String): Boolean =
        provider.format == ApiFormat.OPENAI && provider.isOfficialOpenAi && IMAGE_MODEL.containsMatchIn(model.lowercase())

    fun request(endpoint: ProviderEndpoint, chat: ChatRequest): Request {
        val turn = chat.turns.lastOrNull { it.role == ChatTurn.Role.USER }
            ?: throw ProviderException.InvalidConfiguration("Nothing to draw: the chat has no user message")
        val sources = turn.imageUrls.mapNotNull(InlineData::parse)
        return if (sources.isEmpty()) generation(endpoint, chat.model, turn.content) else edit(endpoint, chat.model, turn.content, sources)
    }

    fun events(raw: String): List<CompletionEvent> {
        val response = runCatching { wireJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: throw ProviderException.MalformedResponse("The image API returned non-JSON")
        val images = (response["data"] as? JsonArray).orEmpty().mapNotNull { item ->
            val picture = item as? JsonObject
            picture?.text("b64_json")?.let { InlineData.url(GENERATED_MIME_TYPE, it) } ?: picture?.text("url")
        }
        if (images.isEmpty()) throw ProviderException.MalformedResponse("The image API returned no pictures")
        return images.map(CompletionEvent::ImageOutput) + listOfNotNull(response.obj("usage")?.let(::usageOf)) + CompletionEvent.Finished(FINISH_STOP)
    }

    private fun generation(endpoint: ProviderEndpoint, model: String, prompt: String): Request {
        val body = buildJsonObject {
            put("model", model)
            put("prompt", prompt)
        }
        return endpoint.authorizedRequest(GENERATIONS_PATH).post(body.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
    }

    private fun edit(endpoint: ProviderEndpoint, model: String, prompt: String, sources: List<InlineData>): Request {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("prompt", prompt)
        sources.forEachIndexed { index, source ->
            val bytes = source.base64.decodeBase64()?.toByteArray()
                ?: throw ProviderException.InvalidConfiguration("An attached picture is not valid base64")
            form.addFormDataPart(IMAGE_FIELD, "image-$index.${source.mimeType.substringAfter('/')}", bytes.toRequestBody(source.mimeType.toMediaType()))
        }
        return endpoint.authorizedRequest(EDITS_PATH).post(form.build()).build()
    }

    private fun usageOf(usage: JsonObject): CompletionEvent.Usage? {
        val input = usage.int("input_tokens") ?: return null
        val output = usage.int("output_tokens") ?: return null
        return CompletionEvent.Usage(TokenUsage(input, output))
    }
}

package dev.huecoder.md3agent.tools.web

import dev.huecoder.md3agent.data.settings.FetchBackend
import dev.huecoder.md3agent.data.settings.FetchSettings
import dev.huecoder.md3agent.net.HttpClientProvider
import dev.huecoder.md3agent.net.fetchText
import dev.huecoder.md3agent.tools.ToolArgumentException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

data class FetchedPage(val title: String?, val text: String)

class PageFetcher(private val httpClients: HttpClientProvider) {
    suspend fun fetch(url: HttpUrl, settings: FetchSettings): FetchedPage = when (settings.backend) {
        FetchBackend.DIRECT -> direct(url)
        FetchBackend.JINA_READER -> throughReader(FetchSettings.JINA_READER_URL, settings.jinaApiKey, url)
        FetchBackend.FIRECRAWL -> firecrawl(url, settings)
        FetchBackend.CUSTOM -> throughReader(settings.customUrl, settings.customApiKey, url)
    }

    private suspend fun firecrawl(url: HttpUrl, settings: FetchSettings): FetchedPage {
        val address = settings.firecrawlUrl.trim().toHttpUrlOrNull()
            ?: throw ToolArgumentException("Firecrawl address is not a valid URL: \"${settings.firecrawlUrl.trim()}\"")
        val payload = buildJsonObject {
            put("url", url.toString())
            put("formats", buildJsonArray { add("markdown") })
            put("onlyMainContent", true)
        }
        val request = Request.Builder().url(address)
            .apply { settings.firecrawlApiKey.trim().takeIf { it.isNotEmpty() }?.let { header("Authorization", "Bearer $it") } }
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val data = Json.parseToJsonElement(httpClients.current().fetchText(request)).jsonObject["data"]?.jsonObject
        val markdown = data?.get("markdown")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (markdown.isEmpty()) throw ToolArgumentException("Firecrawl returned no page text, check the address and key in tool settings")
        return FetchedPage(data?.get("metadata")?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull, markdown)
    }

    private suspend fun direct(url: HttpUrl): FetchedPage {
        val request = Request.Builder().url(url).header("Accept", "text/html,text/plain;q=0.9,*/*;q=0.5").build()
        return pageOf(httpClients.current().fetchText(request))
    }

    private suspend fun throughReader(template: String, apiKey: String, url: HttpUrl): FetchedPage {
        val readerUrl = readerAddress(template, url)
        val request = Request.Builder().url(readerUrl)
            .apply { apiKey.trim().takeIf { it.isNotEmpty() }?.let { header("Authorization", "Bearer $it") } }
            .build()
        return pageOf(httpClients.current().fetchText(request))
    }

    private fun readerAddress(template: String, url: HttpUrl): HttpUrl {
        val trimmed = template.trim()
        if (trimmed.isEmpty()) throw ToolArgumentException("Page reader address is not set in tool settings")
        val filled = if (FetchSettings.URL_PLACEHOLDER in trimmed) {
            trimmed.replace(FetchSettings.URL_PLACEHOLDER, url.toString())
        } else {
            trimmed + url.toString()
        }
        return filled.toHttpUrlOrNull() ?: throw ToolArgumentException("Page reader address is not a valid URL: \"$trimmed\"")
    }

    private fun pageOf(body: String): FetchedPage =
        if (looksLikeHtml(body)) FetchedPage(HtmlText.title(body), HtmlText.document(body)) else FetchedPage(null, body.trim())

    private fun looksLikeHtml(body: String): Boolean {
        val head = body.trimStart().take(HTML_SNIFF_CHARS).lowercase()
        return head.startsWith("<!doctype html") || head.startsWith("<html") || "<body" in head
    }

    private companion object {
        const val HTML_SNIFF_CHARS = 1_024
    }
}

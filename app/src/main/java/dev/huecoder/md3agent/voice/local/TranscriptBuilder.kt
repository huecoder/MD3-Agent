package dev.huecoder.md3agent.voice.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class TranscriptBuilder {
    private data class Word(val text: String, val join: Boolean)

    private val committed = ArrayList<Word>()
    private var pending: List<Word> = emptyList()

    val finalText: String get() = render(committed)

    val liveText: String get() = render(committed + pending)

    fun apply(events: String?) {
        if (events.isNullOrEmpty()) return
        val parsed = try {
            Json.parseToJsonElement(events).jsonArray
        } catch (e: IllegalArgumentException) {
            return
        }
        parsed.forEach { event ->
            val obj = event as? JsonObject ?: return@forEach
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "commit" -> {
                    committed += words(obj["words"])
                    pending = emptyList()
                }
                "replace" -> {
                    committed.clear()
                    committed += words(obj["words"])
                    pending = emptyList()
                }
                "partial" -> pending = words(obj["open"]) + words(obj["tail"])
            }
        }
    }

    private fun words(element: JsonElement?): List<Word> =
        (element as? JsonArray).orEmpty().mapNotNull { item ->
            val word = item as? JsonObject ?: return@mapNotNull null
            val text = word["text"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            Word(text, word["join"]?.jsonPrimitive?.booleanOrNull == true)
        }

    private fun render(words: List<Word>): String {
        val out = StringBuilder()
        words.forEach { word ->
            if (out.isNotEmpty() && !word.join && out.last() != '\n') out.append(' ')
            out.append(word.text)
        }
        return out.toString().trim()
    }
}

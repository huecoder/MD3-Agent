package dev.huecoder.md3agent.llm.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

object ModelInfoParser {
    private const val IMAGE = "image"
    private const val TEXT = "text"
    private const val MODALITY_ARROW = "->"
    private const val GEMINI_MODEL_PREFIX = "models/"
    private const val DESCRIPTION_LIMIT = 400
    private const val PER_TOKEN_CEILING = 0.001
    private const val TOKENS_PER_MILLION = 1_000_000.0
    private val CONTEXT_KEYS = listOf(
        "context_length", "context_window", "max_context_length", "inputTokenLimit", "max_model_len",
        "max_input_tokens", "contextLength", "context_size", "max_context_tokens", "context",
    )
    private val CONTEXT_LIMIT_KEYS = listOf("context", "context_length", "input")
    private val PRICE_TABLE_KEYS = listOf("pricing", "price", "prices", "cost")
    private val INPUT_PRICE_KEYS = arrayOf("prompt", "input", "input_tokens", "prompt_tokens", "input_price", "in")
    private val OUTPUT_PRICE_KEYS = arrayOf("completion", "output", "output_tokens", "completion_tokens", "output_price", "out")
    private val CACHED_PRICE_KEYS = arrayOf("input_cache_read", "cache_read", "cached_input", "cached_prompt", "cache_read_input_tokens")
    private val FLAT_INPUT_PRICE_KEYS = arrayOf("input_price", "prompt_price", "input_cost_per_token", "price_input", "input_cost_per_million")
    private val FLAT_OUTPUT_PRICE_KEYS = arrayOf("output_price", "completion_price", "output_cost_per_token", "price_output", "output_cost_per_million")
    private val FLAT_CACHED_PRICE_KEYS = arrayOf("cache_read_input_token_cost", "cached_input_price")

    fun parseList(root: JsonElement, withDetails: Boolean = false): List<ModelInfo> {
        val entries = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] ?: root["models"]) as? JsonArray
            else -> null
        } ?: throw IllegalArgumentException("No model list in the response")
        return entries.mapNotNull { (it as? JsonObject)?.let { entry -> parse(entry, withDetails) } }.distinctBy { it.id }.sortedBy { it.id }
    }

    fun parse(entry: JsonObject, withDetails: Boolean = false): ModelInfo? {
        val geminiName = entry.string("name")?.takeIf { it.startsWith(GEMINI_MODEL_PREFIX) }
        val id = entry.string("id") ?: entry.string("model_id") ?: entry.string("slug") ?: geminiName?.removePrefix(GEMINI_MODEL_PREFIX) ?: return null
        val architecture = entry.obj("architecture")
        val capabilities = entry.obj("capabilities")
        val parameters = entry.strings("supported_parameters")
        val inputs = architecture?.strings("input_modalities") ?: entry.obj("modalities")?.strings("input")
            ?: entry.strings("input_modalities") ?: architecture?.string("modality")?.modalitySide(input = true)
        val outputs = architecture?.strings("output_modalities") ?: entry.obj("modalities")?.strings("output")
            ?: entry.strings("output_modalities") ?: architecture?.string("modality")?.modalitySide(input = false)

        val effortField = parameters?.contains("reasoning_effort") == true
        val reasoningObject = parameters?.any { it == "reasoning" || it == "include_reasoning" } == true
        val reasoning = capabilities?.flag("reasoning", "thinking") ?: entry.flag("supports_reasoning", "reasoning", "thinking")
            ?: parameters?.let { effortField || reasoningObject }
        val efforts = (entry.strings("supported_reasoning_efforts") ?: entry.obj("reasoning")?.strings("efforts")
            ?: capabilities?.strings("reasoning_efforts")).orEmpty().mapNotNull(ReasoningEffort::fromWire)

        return ModelInfo(
            id = id,
            name = entry.string("displayName") ?: entry.string("name")?.takeIf { geminiName == null } ?: entry.string("display_name"),
            contextLength = CONTEXT_KEYS.firstNotNullOfOrNull { entry.int(it) }
                ?: entry.obj("top_provider")?.int("context_length")
                ?: (entry.obj("limit") ?: entry.obj("limits"))?.let { limits -> CONTEXT_LIMIT_KEYS.firstNotNullOfOrNull { limits.int(it) } },
            vision = capabilities?.flag("vision", "image_input") ?: entry.flag("supports_vision", "vision") ?: inputs?.contains(IMAGE),
            reasoning = reasoning,
            output = outputs?.let(::outputOf) ?: capabilities?.flag("image_generation")?.let { if (it) ModelOutput.TEXT_AND_IMAGE else null },
            reasoningEfforts = efforts,
            reasoningControl = when {
                reasoningObject -> ReasoningControl.REASONING_OBJECT
                effortField -> ReasoningControl.EFFORT_FIELD
                else -> null
            },
            toolUse = parameters?.contains("tools") ?: capabilities?.flag("function_calling", "tools") ?: entry.flag("supports_tools"),
            details = if (withDetails) detailsOf(entry) else null,
            pricing = priceOf(entry),
        )
    }

    internal fun priceOf(entry: JsonObject): ModelPrice? {
        val table = PRICE_TABLE_KEYS.firstNotNullOfOrNull { entry.obj(it) }
        val input = table?.number(*INPUT_PRICE_KEYS) ?: entry.number(*FLAT_INPUT_PRICE_KEYS) ?: return null
        val output = table?.number(*OUTPUT_PRICE_KEYS) ?: entry.number(*FLAT_OUTPUT_PRICE_KEYS) ?: return null
        val cached = table?.number(*CACHED_PRICE_KEYS) ?: entry.number(*FLAT_CACHED_PRICE_KEYS)
        if (input < 0 || output < 0) return null
        val scale = if (maxOf(input, output) < PER_TOKEN_CEILING) TOKENS_PER_MILLION else 1.0
        return ModelPrice(input * scale, output * scale, cached?.takeIf { it >= 0 }?.times(scale))
    }

    private fun detailsOf(entry: JsonObject): ModelDetails? {
        val details = ModelDetails(
            description = entry.string("description")?.take(DESCRIPTION_LIMIT),
            outputTokenLimit = entry.int("outputTokenLimit"),
            methods = (entry["supportedGenerationMethods"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
            owner = entry.string("owned_by"),
            createdAt = (entry["created"] as? JsonPrimitive)?.longOrNull,
            languages = (entry["languages"] as? JsonArray)?.mapNotNull { language ->
                (language as? JsonObject)?.string("name") ?: (language as? JsonPrimitive)?.contentOrNull
            }.orEmpty(),
            maxInputCharacters = entry.int("maximum_text_length_per_request"),
            costFactor = (entry["token_cost_factor"] as? JsonPrimitive)?.doubleOrNull,
            canSpeak = entry.flag("can_do_text_to_speech"),
        )
        return details.takeUnless { it == ModelDetails() }
    }

    private fun outputOf(modalities: List<String>): ModelOutput? {
        val image = IMAGE in modalities
        val text = TEXT in modalities
        return when {
            image && text -> ModelOutput.TEXT_AND_IMAGE
            image -> ModelOutput.IMAGE
            text -> ModelOutput.TEXT
            else -> null
        }
    }

    private fun String.modalitySide(input: Boolean): List<String>? {
        if (!contains(MODALITY_ARROW)) return null
        val side = if (input) substringBefore(MODALITY_ARROW) else substringAfter(MODALITY_ARROW)
        return side.split('+').map { it.trim().lowercase() }
    }

    private fun JsonObject.obj(name: String) = this[name] as? JsonObject

    private fun JsonObject.string(name: String) = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.number(vararg names: String): Double? =
        names.firstNotNullOfOrNull { name -> (this[name] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() } }

    private fun JsonObject.strings(name: String) =
        (this[name] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }

    private fun JsonObject.flag(vararg names: String): Boolean? =
        names.firstNotNullOfOrNull { (this[it] as? JsonPrimitive)?.booleanOrNull }
}

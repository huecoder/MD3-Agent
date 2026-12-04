package dev.huecoder.md3agent.llm.models

/**
 * Builds a human label for a model that only exposes a machine id, e.g. `deepseek-v4-flash`
 * becomes `DeepSeek-V4-Flash` and `gpt-5.6-luna` becomes `GPT-5.6 Luna`.
 *
 * The formatter follows the way each vendor writes its own models: DeepSeek keeps hyphens,
 * GPT separates the version from a nickname with a space, and xAI's Composer line drops the
 * vendor prefix.
 *
 * Only machine ids are rewritten, and only for the families this file describes. An id that
 * already reads like a name (spaces, capitals) is returned untouched, and so is an id whose family
 * is unknown: it is shown exactly as the provider sent it.
 */
object ModelDisplayName {
    private val DATE_SUFFIX = Regex("[-@](?:\\d{8}|\\d{4}-\\d{2}-\\d{2})$")

    /** Ids the formatter may rewrite: lowercase words, versions and separators only. */
    private val RAW_ID = Regex("^[a-z0-9][a-z0-9._@-]*$")

    private val SIZE = Regex("^(\\d+(?:\\.\\d+)?)([bkm])$")

    private val O_SERIES = Regex("^o[1-9]\\d*$")

    /** A token that may start a version: `4`, `4.1` or `v4`. */
    private val FULL_VERSION = Regex("^(?:[a-z])?\\d+(?:\\.\\d+)*$")

    /** `4.1` or `4.1.2` written out with the dots already in place. */
    private val DOTTED_VERSION = Regex("^\\d+(?:\\.\\d+)+$")

    /** A version the vendor writes with a letter in front: `v4`, `v4.1`. */
    private val LETTERED_VERSION = Regex("^v\\d+(?:\\.\\d+)*$")

    /** Separates a word from a version glued onto it: `glm4` -> `glm 4`. */
    private val GLUE = Regex("(?<=[a-z])(?=\\d)")

    /** A bare number a version can still swallow: `2`, `10`; a leading zero is a date. */
    private val BARE_VERSION = Regex("^[1-9]\\d{0,3}$")

    private val WORD_CASE = mapOf(
        "gpt" to "GPT",
        "chatgpt" to "ChatGPT",
        "glm" to "GLM",
        "ai" to "AI",
        "api" to "API",
        "tts" to "TTS",
        "asr" to "ASR",
        "ocr" to "OCR",
        "vl" to "VL",
        "vlm" to "VLM",
        "mllm" to "MLLM",
        "minimax" to "MiniMax",
        "mimo" to "MiMo",
        "xai" to "xAI",
        "qwq" to "QwQ",
        "qvq" to "QvQ",
        "id" to "ID",
    )

    /** Vocabulary that stays hyphenated inside a GPT id, e.g. `gpt-image-2`. */
    private val GPT_COMPOUNDS = setOf("image", "audio", "realtime", "tts", "asr", "transcribe", "vision", "omni")

    /**
     * Whether the whole of [part] is one token. Spelled out rather than left as `matches`, so a
     * regex can never be misread as a partial search: these patterns all start with `^` and end
     * with `$` on purpose.
     */
    private fun Regex.matchesFull(part: String): Boolean = matchEntire(part) != null

    /** Trims a trailing date such as `-20250929`, `-2025-09-29` or `@20240229`. */
    fun short(name: String): String = name.replace(DATE_SUFFIX, "").ifBlank { name }

    /**
     * Returns [idOrName] as a display label. An id whose family is not described here is returned
     * exactly as it came in, and so is anything that does not look like a machine id at all (a
     * real name, a user label). The formatter can only fill a gap, never invent a label.
     */
    fun of(idOrName: String): String {
        val bare = idOrName.substringAfterLast('/').trim()
        if (bare.isEmpty()) return idOrName
        // A name with capitals or spaces is already a label: leave every character of it alone.
        if (!RAW_ID.matchesFull(bare)) return short(bare)
        // Kept before `short` is applied: an id this file does not describe has to come back
        // exactly as it arrived, trailing date included.
        val original = bare
        val stamped = short(bare)
        val tokens = stamped.split('-', '_', '@').filter { it.isNotEmpty() }
            .map { splitGlued(it) }
            .flatten()
            .let { if (it.size > 1 && it.last() == "latest") it.dropLast(1) else it }
        if (tokens.isEmpty()) return original
        return render(tokens, original)
    }

    /** `glm4` -> `glm 4`; a token that is only a version, such as `v4` or `27b`, is kept whole. */
    private fun splitGlued(token: String): List<String> {
        if (FULL_VERSION.matchesFull(token) || SIZE.matchesFull(token)) return listOf(token)
        return token.split(GLUE).filter { it.isNotEmpty() }
    }

    private fun render(tokens: List<String>, original: String): String {
        val head = tokens.first()
        val rest = tokens.drop(1)
        val branch = when (head.first()) {
            'c' -> when (head) {
                "chatgpt" -> phrase("ChatGPT", rest)
                "claude" -> spaced("Claude", rest)
                "command" -> spaced("Command", rest)
                else -> null
            }
            'd' -> if (head == "deepseek") hyphenated("DeepSeek", rest.dropWhile { it == "ai" }) else null
            'g' -> when (head) {
                "gpt" -> gpt(rest)
                "gemma" -> spaced("Gemma", rest)
                "gemini" -> spaced("Gemini", rest)
                "grok" -> if (tokens.getOrNull(1) == "composer") {
                    phrase("Composer", tokens.drop(2).filterNot { it == "fast" })
                } else {
                    spaced("Grok", rest)
                }
                "glm" -> spaced("GLM", rest)
                else -> null
            }
            'k' -> if (head == "kimi") spaced("Kimi", rest) else null
            'l' -> when (head) {
                "llama" -> spaced("Llama", rest)
                else -> null
            }
            'm' -> when (head) {
                "mistral" -> spaced("Mistral", rest)
                "mixtral" -> spaced("Mixtral", rest)
                "mimo" -> spaced("MiMo", rest)
                "minimax" -> spaced("MiniMax", rest)
                else -> null
            }
            'n' -> if (head == "nemotron") spaced("Nemotron", rest) else null
            'o' -> if (O_SERIES.matchesFull(head)) spaced(head, rest) else null
            'p' -> if (head == "phi") spaced("Phi", rest) else null
            'q' -> if (head == "qwen") spaced("Qwen", rest) else null
            's' -> when (head) {
                "sonar" -> spaced("Sonar", rest)
                "seed" -> spaced("Seed", rest)
                else -> null
            }
            else -> null
        }
        return branch ?: original
    }

    /** A family written with spaces: `claude-sonnet-4-5` -> `Claude Sonnet 4.5`. */
    private fun spaced(head: String, rest: List<String>): String =
        phrase(head, mergeVersions(rest))

    /** DeepSeek writes its models as `DeepSeek-V4-Flash`, so the hyphens carry through. */
    private fun hyphenated(brand: String, rest: List<String>): String =
        if (rest.isEmpty()) brand else mergeVersions(rest).joinToString("-", prefix = "$brand-") { title(it) }

    /** `GPT-<version>` stays hyphenated; a following nickname is set apart with a space. */
    private fun gpt(rest: List<String>): String {
        if (rest.isEmpty()) return "GPT"
        val merged = mergeVersions(rest)
        val out = StringBuilder("GPT")
        var index = 0
        val first = merged.first()
        if (first[0].isDigit() || (first.startsWith("v") && first.getOrNull(1)?.isDigit() == true)) {
            out.append('-').append(title(first))
            index = 1
        }
        while (index < merged.size) {
            val token = merged[index]
            if (token in GPT_COMPOUNDS) {
                out.append('-').append(title(token))
                index++
                while (index < merged.size && merged[index].all { it.isDigit() }) {
                    out.append('-').append(merged[index])
                    index++
                }
            } else {
                out.append(' ').append(title(token))
                index++
            }
        }
        return out.toString()
    }

    private fun phrase(brand: String, rest: List<String>): String =
        if (rest.isEmpty()) brand else "$brand ${rest.joinToString(" ") { title(it) }}"

    private fun title(token: String): String {
        WORD_CASE[token]?.let { return it }
        if (!token.any { it.isLetter() }) return token
        // A version the vendor writes with a letter keeps that letter's case: `k3` stays `k3`,
        // while `v4` becomes `V4`, the way DeepSeek writes it in `DeepSeek-V4`.
        if (LETTERED_VERSION.matchesFull(token)) return capitalise(token)
        if (FULL_VERSION.matchesFull(token) || DOTTED_VERSION.matchesFull(token)) return token
        if (SIZE.matchesFull(token)) return token.dropLast(1) + token.last().uppercaseChar()
        return token.split('.').joinToString(".") { part -> capitalise(part) }
    }

    private fun capitalise(token: String): String =
        token.replaceFirstChar { it.uppercaseChar() }

    /**
     * Joins a version written without its dot: `v4-1` and `gpt-4-1` become `v4.1`, `4-1` becomes
     * `4.1`. A pair of bare numbers with no version in front of them (`foo-2-0`) is left alone,
     * because nothing in the id says those are one version. A leading zero (`0613` dates) never
     * joins.
     */
    private fun mergeVersions(tokens: List<String>): List<String> {
        val merged = mutableListOf<String>()
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            val next = tokens.getOrNull(index + 1)
            val joinable = next != null &&
                (FULL_VERSION.matchesFull(token) || DOTTED_VERSION.matchesFull(token)) &&
                BARE_VERSION.matchesFull(next)
            if (joinable) {
                merged += "$token.$next"
                index += 2
            } else {
                merged += token
                index++
            }
        }
        return merged
    }
}

package dev.huecoder.md3agent.subagents

data class ModelCandidate(val providerId: String, val modelId: String, val name: String?, val preferred: Boolean)

object ModelMatch {
    private const val MAX_SUGGESTIONS = 8
    private val SEPARATORS = Regex("""[\s\-_./:]+""")

    fun pick(query: String, candidates: List<ModelCandidate>): ModelCandidate? {
        val words = wordsOf(query)
        val exact = candidates.filter { wordsOf(it.modelId) == words || wordsOf(it.modelId.substringAfterLast('/')) == words || wordsOf(it.name.orEmpty()) == words }
        return best(exact) ?: best(candidates.filter { matches(query, it) })
    }

    fun suggestions(query: String, candidates: List<ModelCandidate>): List<String> {
        val words = wordsOf(query)
        val close = candidates.filter { candidate -> words.any { it in haystack(candidate) } }
        return (close.ifEmpty { candidates }).sortedByDescending { it.preferred }.map { it.modelId }.distinct().take(MAX_SUGGESTIONS)
    }

    private fun best(found: List<ModelCandidate>): ModelCandidate? = found.minWithOrNull(compareBy({ !it.preferred }, { it.modelId.length }))

    private fun matches(query: String, candidate: ModelCandidate): Boolean = wordsOf(query).let { words -> words.isNotEmpty() && words.all { it in haystack(candidate) } }

    private fun haystack(candidate: ModelCandidate) = "${candidate.modelId} ${candidate.name.orEmpty()}".lowercase()

    private fun wordsOf(query: String) = query.lowercase().split(SEPARATORS).filter(String::isNotEmpty)
}

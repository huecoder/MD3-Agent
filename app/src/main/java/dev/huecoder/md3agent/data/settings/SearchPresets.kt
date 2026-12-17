package dev.huecoder.md3agent.data.settings

data class SearchPreset(val name: String, val template: CustomSearch) {
    fun applyTo(current: CustomSearch): CustomSearch = template.copy(apiKey = current.apiKey)
}

object SearchPresets {
    val EXA = SearchPreset(
        name = "Exa",
        template = CustomSearch(
            url = "https://api.exa.ai/search",
            method = SearchMethod.POST,
            headers = listOf(HeaderEntry("x-api-key", CustomSearch.KEY_PLACEHOLDER)),
            body = """{"query": "${CustomSearch.QUERY_PLACEHOLDER}", "numResults": ${CustomSearch.COUNT_PLACEHOLDER}, "type": "auto", "contents": {"highlights": true}}""",
            snippetFields = "highlights,text",
        ),
    )

    val KEENABLE = SearchPreset(
        name = "Keenable",
        template = CustomSearch(
            url = "https://api.keenable.ai/v1/search/public",
            method = SearchMethod.POST,
            headers = listOf(HeaderEntry("X-Keenable-Title", "MD3 Agent")),
            body = """{"query": "${CustomSearch.QUERY_PLACEHOLDER}", "max_results": ${CustomSearch.COUNT_PLACEHOLDER}}""",
            snippetFields = "snippet,description",
        ),
    )

    val FIRECRAWL = SearchPreset(
        name = "Firecrawl",
        template = CustomSearch(
            url = "https://api.firecrawl.dev/v2/search",
            method = SearchMethod.POST,
            headers = listOf(HeaderEntry("Authorization", "Bearer ${CustomSearch.KEY_PLACEHOLDER}")),
            body = """{"query": "${CustomSearch.QUERY_PLACEHOLDER}", "limit": ${CustomSearch.COUNT_PLACEHOLDER}}""",
            resultsPath = "data.web",
            snippetFields = "description",
        ),
    )

    val all = listOf(EXA, KEENABLE, FIRECRAWL)
}

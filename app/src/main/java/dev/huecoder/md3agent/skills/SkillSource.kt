package dev.huecoder.md3agent.skills

sealed interface SkillSource {
    data class GitHubRepo(val owner: String, val repo: String, val ref: String?, val path: String?) : SkillSource {
        val zipUrl: String
            get() = "https://api.github.com/repos/$owner/$repo/zipball" + (ref?.let { "/$it" } ?: "")
    }

    data class SingleFile(val url: String) : SkillSource

    data class Archive(val url: String) : SkillSource

    companion object {
        private const val HTTPS = "https://"
        private const val GITHUB_HOST = "github.com"
        private const val RAW_HOST = "raw.githubusercontent.com"
        private const val TREE = "tree"
        private const val BLOB = "blob"
        private const val GIT_SUFFIX = ".git"
        private const val OWNER_AND_REPO_INDEX = 2
        private const val REF_INDEX = 3
        private const val PATH_INDEX = 4
        private val SHORTHAND = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

        fun parse(link: String): SkillSource? {
            val text = link.trim()
            if (SHORTHAND.matches(text)) return repository(text.split('/'))
            if (!text.startsWith(HTTPS)) return null
            val withoutScheme = text.removePrefix(HTTPS).substringBefore('?').substringBefore('#').trimEnd('/')
            val host = withoutScheme.substringBefore('/')
            val segments = withoutScheme.substringAfter('/', "").split('/').filter(String::isNotEmpty)
            return when {
                host == GITHUB_HOST -> fromGitHub(segments)
                host == RAW_HOST -> SingleFile("$HTTPS$withoutScheme")
                withoutScheme.endsWith(".zip") -> Archive("$HTTPS$withoutScheme")
                else -> SingleFile("$HTTPS$withoutScheme")
            }
        }

        private fun fromGitHub(segments: List<String>): SkillSource? {
            if (segments.size < OWNER_AND_REPO_INDEX) return null
            val kind = segments.getOrNull(OWNER_AND_REPO_INDEX)
            val ref = segments.getOrNull(REF_INDEX)
            val path = segments.drop(PATH_INDEX).takeIf { it.isNotEmpty() }?.joinToString("/")
            return when {
                kind == BLOB && ref != null && path != null ->
                    SingleFile("$HTTPS$RAW_HOST/${segments[0]}/${segments[1]}/$ref/$path")
                kind == TREE && ref != null -> repository(segments).copy(ref = ref, path = path)
                else -> repository(segments)
            }
        }

        private fun repository(parts: List<String>) =
            GitHubRepo(parts[0], parts[1].removeSuffix(GIT_SUFFIX), ref = null, path = null)
    }
}

package dev.huecoder.md3agent.skills

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class SkillBundle(
    val path: String,
    val name: String,
    val description: String,
    val files: Map<String, ByteArray>,
) {
    val directory: String get() = path.substringAfterLast('/')
}

enum class SkillInstallFailure { INVALID_LINK, DOWNLOAD_FAILED, TOO_LARGE, NO_SKILLS }

class SkillInstallException(val failure: SkillInstallFailure) : Exception(failure.name)

object SkillArchive {
    const val SKILL_FILE = "SKILL.md"
    const val MAX_ARCHIVE_BYTES = 25L * 1024 * 1024
    const val MAX_FILE_BYTES = 1024 * 1024
    const val MAX_FILES_PER_SKILL = 300
    private const val MAX_TOTAL_BYTES = 40L * 1024 * 1024
    private val IGNORED_SEGMENTS = setOf("__MACOSX", ".git")

    fun single(text: String): SkillBundle? {
        val parsed = SkillFrontmatter.parse(text) ?: return null
        return SkillBundle("", parsed.name, parsed.description, mapOf(SKILL_FILE to text.toByteArray()))
    }

    fun bundles(zip: ByteArray, stripRoot: Boolean): List<SkillBundle> {
        val entries = readEntries(zip, stripRoot)
        val roots = entries.keys.filter { it == SKILL_FILE || it.endsWith("/$SKILL_FILE") }.map { it.removeSuffix(SKILL_FILE).removeSuffix("/") }
        return roots.mapNotNull { root -> bundleAt(root, entries, roots) }
    }

    private fun bundleAt(root: String, entries: Map<String, ByteArray>, roots: List<String>): SkillBundle? {
        val prefix = if (root.isEmpty()) "" else "$root/"
        val deeper = roots.filter { it.length > root.length && (root.isEmpty() || it.startsWith(prefix)) }
        val files = entries
            .filterKeys { path -> path.startsWith(prefix) && deeper.none { path.startsWith("$it/") } }
            .mapKeys { it.key.removePrefix(prefix) }
            .toSortedMap()
            .entries.take(MAX_FILES_PER_SKILL).associate { it.key to it.value }
        val parsed = files[SKILL_FILE]?.let { SkillFrontmatter.parse(String(it)) } ?: return null
        return SkillBundle(root, parsed.name, parsed.description, files)
    }

    private fun readEntries(zip: ByteArray, stripRoot: Boolean): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                val path = if (entry.isDirectory) null else safePath(entry.name, stripRoot)
                if (path == null) continue
                val bytes = stream.readUpTo(MAX_FILE_BYTES.toLong()) ?: continue
                total += bytes.size
                if (total > MAX_TOTAL_BYTES) throw SkillInstallException(SkillInstallFailure.TOO_LARGE)
                entries[path] = bytes
            }
        }
        return entries
    }

    private fun safePath(name: String, stripRoot: Boolean): String? {
        val segments = name.replace('\\', '/').split('/').filter(String::isNotEmpty)
        if (segments.any { it == ".." || it == "." || it in IGNORED_SEGMENTS }) return null
        val kept = if (stripRoot) segments.drop(1) else segments
        return kept.takeIf { it.isNotEmpty() }?.joinToString("/")
    }
}

private const val COPY_BUFFER_BYTES = 8192

fun InputStream.readUpTo(limit: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > limit) return null
    }
    return out.toByteArray()
}

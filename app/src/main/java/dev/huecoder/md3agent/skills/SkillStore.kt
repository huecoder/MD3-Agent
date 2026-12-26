package dev.huecoder.md3agent.skills

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

data class Skill(val name: String, val description: String, val enabled: Boolean, val builtIn: Boolean = false)

class SkillInstructions(val body: String, val files: List<String>)

class SkillStore(private val root: File, private val builtIn: () -> Map<String, String> = { emptyMap() }) {
    private val shipped by lazy { builtIn().mapNotNull { (name, text) -> SkillFrontmatter.parse(text)?.let { name to it } }.toMap() }
    private val state by lazy { MutableStateFlow(scan()) }

    val skills: StateFlow<List<Skill>> get() = state

    fun enabled(): List<Skill> = state.value.filter { it.enabled }

    fun find(name: String): Skill? = enabled().firstOrNull { it.name == name }

    fun invoked(message: String): Skill? {
        val word = message.trimStart().takeIf { it.startsWith(SLASH) }?.drop(1)?.takeWhile { !it.isWhitespace() }
        return word?.let(::find)
    }

    fun instructions(name: String): SkillInstructions? {
        val directory = directoryOf(name) ?: return shipped[name]?.let { SkillInstructions(it.body, emptyList()) }
        val parsed = SkillFrontmatter.parse(File(directory, SkillArchive.SKILL_FILE).readText()) ?: return null
        return SkillInstructions(parsed.body, filesIn(directory))
    }

    fun readFile(name: String, path: String): String? {
        val directory = directoryOf(name) ?: return null
        val target = File(directory, path).canonicalFile
        val inside = target.path.startsWith(directory.canonicalPath + File.separator)
        return target.takeIf { inside && it.isFile && it.length() <= SkillArchive.MAX_FILE_BYTES }?.readText()
    }

    fun filesOf(name: String): Map<String, File> {
        val directory = directoryOf(name) ?: return emptyMap()
        return directory.walkTopDown().filter { it.isFile }.associateBy { it.relativeTo(directory).invariantSeparatorsPath }
    }

    fun install(bundle: SkillBundle) {
        val staging = File(root, "$STAGING_PREFIX${bundle.name}")
        staging.deleteRecursively()
        bundle.files.forEach { (path, bytes) ->
            val target = File(staging, path).canonicalFile
            if (target.path.startsWith(staging.canonicalPath + File.separator)) {
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
        }
        val destination = File(root, bundle.name)
        destination.deleteRecursively()
        staging.renameTo(destination)
        refresh()
    }

    fun delete(name: String) {
        directoryOf(name)?.deleteRecursively()
        writeDisabled(readDisabled() - name)
        refresh()
    }

    fun setEnabled(name: String, enabled: Boolean) {
        writeDisabled(if (enabled) readDisabled() - name else readDisabled() + name)
        refresh()
    }

    private fun refresh() {
        state.value = scan()
    }

    private fun scan(): List<Skill> {
        val disabled = readDisabled()
        val installed = root.listFiles { file -> file.isDirectory && !file.name.startsWith(".") }.orEmpty()
            .mapNotNull { directory ->
                val parsed = File(directory, SkillArchive.SKILL_FILE).takeIf(File::isFile)?.let { SkillFrontmatter.parse(it.readText()) }
                parsed?.let { Skill(directory.name, it.description, directory.name !in disabled) }
            }
        val own = installed.mapTo(HashSet()) { it.name }
        val bundled = shipped.filterKeys { it !in own }.map { (name, parsed) -> Skill(name, parsed.description, name !in disabled, builtIn = true) }
        return (installed + bundled).sortedBy { it.name }
    }

    private fun directoryOf(name: String): File? =
        File(root, name).takeIf { SkillFrontmatter.isValidName(name) && it.isDirectory }

    private fun filesIn(directory: File): List<String> = directory.walkTopDown()
        .filter { it.isFile && it.name != SkillArchive.SKILL_FILE }
        .map { it.relativeTo(directory).invariantSeparatorsPath }
        .sorted()
        .take(MAX_LISTED_FILES)
        .toList()

    private fun readDisabled(): Set<String> =
        File(root, DISABLED_FILE).takeIf(File::isFile)?.readLines()?.filter(String::isNotBlank)?.toSet().orEmpty()

    private fun writeDisabled(names: Set<String>) {
        root.mkdirs()
        File(root, DISABLED_FILE).writeText(names.joinToString("\n"))
    }

    private companion object {
        const val SLASH = "/"
        const val STAGING_PREFIX = ".installing-"
        const val DISABLED_FILE = ".disabled"
        const val MAX_LISTED_FILES = 100
    }
}

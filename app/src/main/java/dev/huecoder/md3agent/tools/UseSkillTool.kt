package dev.huecoder.md3agent.tools

import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.llm.ToolSpec
import dev.huecoder.md3agent.skills.SkillStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

class UseSkillTool(private val store: SkillStore) : Tool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Loads the full instructions of one of your skills, listed in the system prompt. " +
            "Call it before starting a task that matches a skill's description, then follow the instructions. " +
            "Pass file to read a file that ships with the skill, using a path named in its instructions.",
        parameters = objectSchema(required = listOf("name")) {
            stringProperty("name", "Skill name exactly as listed")
            stringProperty("file", "Path of a file inside the skill, optional")
        },
    )

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings): ToolOutcome = withContext(Dispatchers.IO) {
        val name = arguments.requireString("name")
        val skill = store.find(name) ?: return@withContext ToolOutcome.error(unknownSkill(name))
        val file = arguments.optionalString("file")
        if (file != null) return@withContext readBundledFile(skill.name, file)
        val instructions = store.instructions(skill.name) ?: return@withContext ToolOutcome.error(unknownSkill(name))
        ToolOutcome(
            buildString {
                append(instructions.body.take(MAX_CHARS))
                if (instructions.files.isNotEmpty()) {
                    append("\n\nFiles in this skill, read one with use_skill and file:\n")
                    instructions.files.forEach { append("- ").append(it).append('\n') }
                }
            },
        )
    }

    private fun readBundledFile(skill: String, path: String): ToolOutcome {
        val text = store.readFile(skill, path) ?: return ToolOutcome.error("File \"$path\" is not in skill \"$skill\" or is not readable text")
        return ToolOutcome(text.take(MAX_CHARS))
    }

    private fun unknownSkill(name: String): String {
        val available = store.enabled().joinToString { it.name }
        return "No skill named \"$name\". Available: ${available.ifEmpty { "none" }}"
    }

    companion object {
        const val NAME = "use_skill"
        private const val MAX_CHARS = 60_000
    }
}

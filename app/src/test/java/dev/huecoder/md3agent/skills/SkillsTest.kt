package dev.huecoder.md3agent.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SkillsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun skillText(name: String, description: String = "Does $name things") =
        "---\nname: $name\ndescription: $description\n---\n\n# $name\n\nSteps here.\n"

    private fun zipOf(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (path, text) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `frontmatter reads inline folded and quoted descriptions`() {
        assertEquals("Does x things", SkillFrontmatter.parse(skillText("x"))?.description)
        val folded = "---\nname: pdf-tools\ndescription: >\n  Use this for PDFs.\n  Also forms.\nlicense: MIT\nmetadata:\n  author: me\n---\nBody"
        assertEquals("Use this for PDFs. Also forms.", SkillFrontmatter.parse(folded)?.description)
        val quoted = "---\nname: q\ndescription: \"Say: hello\"\n---\nBody"
        assertEquals("Say: hello", SkillFrontmatter.parse(quoted)?.description)
        assertEquals("Body", SkillFrontmatter.parse(quoted)?.body)
    }

    @Test
    fun `frontmatter rejects bad names and missing parts`() {
        assertNull(SkillFrontmatter.parse("# no frontmatter"))
        assertNull(SkillFrontmatter.parse("---\nname: Bad Name\ndescription: d\n---\nb"))
        assertNull(SkillFrontmatter.parse("---\nname: ok\n---\nb"))
        assertNull(SkillFrontmatter.parse("---\nname: ok\ndescription: d\nb"))
    }

    @Test
    fun `links resolve to the right source`() {
        assertEquals(SkillSource.GitHubRepo("anthropics", "skills", null, null), SkillSource.parse("anthropics/skills"))
        assertEquals(SkillSource.GitHubRepo("a", "b", null, null), SkillSource.parse("https://github.com/a/b.git"))
        assertEquals(SkillSource.GitHubRepo("a", "b", "main", "skills/pdf"), SkillSource.parse("https://github.com/a/b/tree/main/skills/pdf"))
        assertEquals(
            SkillSource.SingleFile("https://raw.githubusercontent.com/a/b/main/skills/x/SKILL.md"),
            SkillSource.parse("https://github.com/a/b/blob/main/skills/x/SKILL.md"),
        )
        assertEquals(SkillSource.Archive("https://example.com/x.zip"), SkillSource.parse("https://example.com/x.zip"))
        assertNull(SkillSource.parse("http://example.com/x"))
        assertEquals("https://api.github.com/repos/a/b/zipball/dev", SkillSource.GitHubRepo("a", "b", "dev", null).zipUrl)
    }

    @Test
    fun `archive finds every skill, keeps its files and refuses path escapes`() {
        val zip = zipOf(
            "repo-abc/skills/pdf/SKILL.md" to skillText("pdf"),
            "repo-abc/skills/pdf/REFERENCE.md" to "ref",
            "repo-abc/skills/docx/SKILL.md" to skillText("docx"),
            "repo-abc/skills/docx/../../evil.txt" to "bad",
            "repo-abc/README.md" to "readme",
        )

        val bundles = SkillArchive.bundles(zip, stripRoot = true).sortedBy { it.name }

        assertEquals(listOf("docx", "pdf"), bundles.map { it.name })
        assertEquals(listOf("REFERENCE.md", "SKILL.md"), bundles.last().files.keys.toList())
        assertEquals("skills/pdf", bundles.last().path)
        assertTrue(bundles.none { bundle -> bundle.files.keys.any { it.contains("evil") } })
    }

    @Test
    fun `store installs lists toggles reads and deletes`() {
        val store = SkillStore(folder.newFolder("skills"))
        val bundle = SkillArchive.bundles(zipOf("pdf/SKILL.md" to skillText("pdf"), "pdf/notes/a.md" to "alpha"), stripRoot = false).single()

        store.install(bundle)

        assertEquals(listOf("pdf"), store.enabled().map { it.name })
        assertEquals(listOf("notes/a.md"), store.instructions("pdf")?.files)
        assertEquals("alpha", store.readFile("pdf", "notes/a.md"))
        assertNull(store.readFile("pdf", "../outside"))
        assertEquals("pdf", store.invoked("/pdf summarize this")?.name)
        assertNull(store.invoked("please /pdf"))

        store.setEnabled("pdf", false)
        assertTrue(store.enabled().isEmpty())
        assertNull(store.invoked("/pdf"))

        store.delete("pdf")
        assertTrue(store.skills.value.isEmpty())
    }

    @Test
    fun `slash suggestions follow what is typed`() {
        val skills = listOf(Skill("pdf", "d", true), Skill("plan", "d", true), Skill("docx", "d", true))
            .map { dev.huecoder.md3agent.feature.chat.SlashEntry(it.name, it.description) }
        assertEquals(listOf("pdf", "plan"), dev.huecoder.md3agent.feature.chat.SlashCommands.matches("/p", skills).map { it.name })
        assertEquals(3, dev.huecoder.md3agent.feature.chat.SlashCommands.matches("/", skills).size)
        assertTrue(dev.huecoder.md3agent.feature.chat.SlashCommands.matches("/pdf now", skills).isEmpty())
        assertTrue(dev.huecoder.md3agent.feature.chat.SlashCommands.matches("pdf", skills).isEmpty())
    }

    @Test
    fun `a built-in skill is listed can be turned off and gives way to the user's own`() {
        val store = SkillStore(folder.newFolder("built-in")) { mapOf("swarm" to skillText("swarm")) }

        assertTrue(store.skills.value.single().builtIn)
        assertEquals("swarm", store.invoked("/swarm check phones")?.name)
        assertNotNull(store.instructions("swarm"))
        store.setEnabled("swarm", false)
        assertNull(store.find("swarm"))

        store.install(SkillArchive.bundles(zipOf("swarm/SKILL.md" to skillText("swarm")), stripRoot = false).single())
        assertEquals(listOf(false), store.skills.value.map { it.builtIn })
    }
}

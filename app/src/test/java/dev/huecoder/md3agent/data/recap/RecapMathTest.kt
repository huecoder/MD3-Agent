package dev.huecoder.md3agent.data.recap

import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class RecapMathTest {
    private val season = RecapSeason(2026)

    private fun at(month: Int, day: Int, hour: Int = 12) = LocalDateTime.of(2026, month, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun row(role: MessageRole, time: Long, chat: String = "a", agent: String? = null, tokens: Int? = null, tools: Boolean = false, subagent: Boolean = false) =
        RecapRow(chat, agent, "p", subagent, role, MessageStatus.COMPLETE, time, time + 1_000, "vendor/claude-opus-5-6", tokens, tokens, tools, false)

    @Test
    fun countsTheYear() {
        val settings = AgentSettings(listOf(AgentProfile(), AgentProfile(id = "chef", name = "Chef")))
        val rows = listOf(
            row(MessageRole.USER, at(10, 14, 23)),
            row(MessageRole.ASSISTANT, at(10, 14, 23) + 1, tokens = 10, tools = true),
            row(MessageRole.ASSISTANT, at(10, 14, 23) + 2, tokens = 20),
            row(MessageRole.ASSISTANT, at(11, 2), chat = "b", agent = "chef", tokens = 100, subagent = true),
            row(MessageRole.ASSISTANT, at(11, 3), chat = "c", agent = "chef", tokens = 5),
            row(MessageRole.ASSISTANT, at(11, 3), chat = "d", agent = "deleted", tokens = 5),
        )
        val now = LocalDateTime.of(2027, 1, 5, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val stats = RecapMath.build(season, rows, emptyList(), emptyList(), RecapDeeds(), settings, now, ZoneOffset.UTC)!!
        assertEquals(79, stats.days)
        assertEquals(listOf(18, 30, 31), stats.months.map { it.days })
        assertEquals(280L, stats.tokens)
        assertEquals(140L, stats.writtenTokens)
        assertEquals(1, stats.userMessages)
        assertEquals(3, stats.turns)
        assertEquals(listOf("Chef" to 1, AgentProfile.DEFAULT_AGENT_NAME to 1), stats.agents.map { it.profile.name to it.chats })
        assertEquals(RecapKind.NIGHT_OWL, stats.kind)
    }

    @Test
    fun opensOnlyAroundNewYear() {
        assertEquals(2026, RecapSeason.on(LocalDate.of(2027, 1, 1))?.year)
        assertEquals(2026, RecapSeason.on(LocalDate.of(2026, 12, 25))?.year)
        assertNull(RecapSeason.on(LocalDate.of(2027, 2, 1)))
        assertNull(RecapSeason.on(LocalDate.of(2026, 12, 24)))
    }

    @Test
    fun shortensNumbers() {
        val shown = listOf(0L, 9_999L, 10_000L, 128_400L, 999_960L, 1_284_500L, 48_240_000_000L).map(RecapNumbers::short)
        assertEquals(listOf("0", "9999", "10K", "128K", "1M", "1.3M", "48B"), shown)
    }

    @Test
    fun cleansModelNames() {
        assertEquals(listOf("QWEN3", "NEXT", "235B", "A22B", "THINKING"), RecapModelName.words("qwen/qwen3-next-235b-a22b-thinking-2507:free"))
        assertEquals(listOf("OPUS", "5.6"), RecapModelName.words("anthropic/claude-opus-5-6"))
        assertEquals(listOf("SONNET", "4.5"), RecapModelName.words("claude-sonnet-4-5-20250929"))
        assertEquals(listOf("GPT", "5"), RecapModelName.words("gpt-5"))
    }

    @Test
    fun picksWordsThatMatter() {
        val texts = listOf("The gradle build and the button", "Gradle again, see https://site.com/button and `code`", "и снова кнопка, кнопки").mapIndexed { index, text ->
            RecapText("chat$index", "p", MessageRole.USER, index.toLong(), text)
        }
        val words = TopWords(setOf("the", "and", "again", "снова", "build")).of(texts, 3)
        assertEquals("gradle", words.first())
        assertEquals(1, words.count { it.startsWith("кнопк") })
    }

    @Test
    fun readsTheStory() {
        val story = RecapStory.parse("Sure! {\"type\": \"Night builder.\", \"about\": \"You build.\", \"interests\": [\"Music\"], \"letter\": \"Hi\\n\\n- Assistant\"}")!!
        assertEquals("Night builder", story.type)
        assertEquals("Hi\n\n- Assistant", story.letter)
        assertNull(RecapStory.parse("no json"))
        assertNull(RecapStory.parse("{\"type\": \"\", \"about\": \"x\"}"))
    }
}

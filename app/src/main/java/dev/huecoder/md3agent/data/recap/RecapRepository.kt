package dev.huecoder.md3agent.data.recap

import android.content.res.AssetManager
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.tools.files.WriteFileTool
import dev.huecoder.md3agent.tools.phone.PhoneActionTool
import dev.huecoder.md3agent.tools.reminders.SetAlarmTool
import dev.huecoder.md3agent.tools.reminders.SetReminderTool
import dev.huecoder.md3agent.tools.reminders.SetTimerTool
import dev.huecoder.md3agent.tools.web.WebSearchTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

class RecapRepository(private val dao: RecapDao, private val settings: SettingsRepository, private val assets: AssetManager) {
    suspend fun seasonToShow(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): RecapSeason? {
        val season = RecapSeason.on(today) ?: return null
        return season.takeIf { dao.userMessages(it.start(zone), it.end(zone)) >= ENOUGH_MESSAGES }
    }

    suspend fun stats(season: RecapSeason, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): RecapStats? =
        withContext(Dispatchers.Default) {
            val from = season.start(zone)
            val to = season.end(zone)
            val texts = texts(season, zone)
            val words = TopWords(stopWords())
            RecapMath.build(
                season = season,
                rows = dao.rows(from, to),
                userWords = words.of(texts.filter { it.role == MessageRole.USER }, USER_WORDS),
                agentWords = words.of(texts.filter { it.role == MessageRole.ASSISTANT }, AGENT_WORDS),
                deeds = deeds(from, to),
                settings = settings.current().agents,
                now = now,
                zone = zone,
            )
        }

    suspend fun texts(season: RecapSeason, zone: ZoneId): List<RecapText> = dao.texts(season.start(zone), season.end(zone), TEXT_CHARS, TEXT_COUNT)

    suspend fun titles(season: RecapSeason, zone: ZoneId, providerId: String): List<String> = dao.titles(providerId, season.start(zone), season.end(zone), TITLE_COUNT)

    suspend fun rows(season: RecapSeason, zone: ZoneId): List<RecapRow> = dao.rows(season.start(zone), season.end(zone))

    private suspend fun deeds(from: Long, to: Long): RecapDeeds {
        suspend fun calls(name: String, until: Long = to) = if (until > from) dao.toolCalls("\"name\":\"$name\"", from, until) else 0
        val historyStart = dao.firstRevisionAt() ?: to
        return RecapDeeds(
            files = dao.createdFiles(from, to) + calls(WriteFileTool.NAME, minOf(historyStart, to)),
            searches = calls(WebSearchTool.NAME),
            reminders = calls(SetReminderTool.NAME) + calls(SetAlarmTool.NAME) + calls(SetTimerTool.NAME),
            phoneActions = calls(PhoneActionTool.NAME),
        )
    }

    private suspend fun stopWords(): Set<String> = withContext(Dispatchers.IO) { assets.open(STOP_WORDS).bufferedReader().useLines { it.toHashSet() } }

    private companion object {
        const val ENOUGH_MESSAGES = 5
        const val USER_WORDS = 4
        const val AGENT_WORDS = 3
        const val TEXT_CHARS = 3_000
        const val TEXT_COUNT = 5_000
        const val TITLE_COUNT = 80
        const val STOP_WORDS = "recap/stopwords.txt"
    }
}

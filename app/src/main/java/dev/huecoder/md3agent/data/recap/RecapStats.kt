package dev.huecoder.md3agent.data.recap

import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentSettings
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class RecapAgent(val profile: AgentProfile, val tokens: Long, val chats: Int)

data class RecapModel(val id: String, val percent: Int)

data class RecapMonth(val month: YearMonth, val days: Int)

data class RecapDeeds(val files: Int = 0, val searches: Int = 0, val reminders: Int = 0, val phoneActions: Int = 0) {
    val isEmpty: Boolean get() = files + searches + reminders + phoneActions == 0
}

enum class RecapKind { NIGHT_OWL, EARLY_BIRD, BUILDER, RESEARCHER, COMMANDER, PLANNER, THINKER }

data class RecapStats(
    val season: RecapSeason,
    val tokens: Long,
    val writtenTokens: Long,
    val agents: List<RecapAgent>,
    val userMessages: Int,
    val agentMessages: Int,
    val turns: Int,
    val since: LocalDate,
    val days: Int,
    val months: List<RecapMonth>,
    val userWords: List<String>,
    val agentWords: List<String>,
    val models: List<RecapModel>,
    val deeds: RecapDeeds,
    val kind: RecapKind,
)

object RecapMath {
    private const val NIGHT_SHARE = 0.3
    private const val MORNING_SHARE = 0.3
    private val NIGHT_HOURS = setOf(23, 0, 1, 2, 3, 4)
    private val MORNING_HOURS = 5..8
    private const val TOP_MODELS = 3
    private const val FULL_PERCENT = 100

    fun build(
        season: RecapSeason,
        rows: List<RecapRow>,
        userWords: List<String>,
        agentWords: List<String>,
        deeds: RecapDeeds,
        settings: AgentSettings,
        now: Long,
        zone: ZoneId,
    ): RecapStats? {
        val first = rows.firstOrNull() ?: return null
        val since = Instant.ofEpochMilli(first.createdAt).atZone(zone).toLocalDate()
        val until = minOf(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), season.lastDay)
        val main = rows.filterNot { it.fromSubagent }
        val replies = main.filter { it.role == MessageRole.ASSISTANT && it.status == MessageStatus.COMPLETE }
        return RecapStats(
            season = season,
            tokens = rows.sumOf { (it.promptTokens ?: 0).toLong() + (it.completionTokens ?: 0) },
            writtenTokens = rows.sumOf { (it.completionTokens ?: 0).toLong() },
            agents = agents(rows, settings),
            userMessages = main.count { it.role == MessageRole.USER },
            agentMessages = main.count { it.role == MessageRole.ASSISTANT && !it.isBlank },
            turns = replies.count { !it.callsTools },
            since = since,
            days = (ChronoUnit.DAYS.between(since, until) + 1).toInt().coerceAtLeast(1),
            months = months(since, until),
            userWords = userWords,
            agentWords = agentWords,
            models = models(replies),
            deeds = deeds,
            kind = kind(main.filter { it.role == MessageRole.USER }.map { it.createdAt }, deeds, zone),
        )
    }

    private fun agents(rows: List<RecapRow>, settings: AgentSettings): List<RecapAgent> =
        rows.groupBy { it.agentId ?: AgentProfile.MAIN_AGENT_ID }
            .mapNotNull { (id, used) ->
                val profile = settings.find(id) ?: return@mapNotNull null
                val tokens = used.sumOf { (it.promptTokens ?: 0).toLong() + (it.completionTokens ?: 0) }
                RecapAgent(profile, tokens, used.filterNot { it.fromSubagent }.mapTo(HashSet()) { it.chatId }.size)
            }
            .filter { it.tokens > 0 && it.chats > 0 }
            .sortedByDescending { it.tokens }

    internal fun months(since: LocalDate, until: LocalDate): List<RecapMonth> =
        generateSequence(YearMonth.from(since)) { it.plusMonths(1) }
            .takeWhile { it <= YearMonth.from(until) }
            .map { month ->
                val from = maxOf(since, month.atDay(1))
                val to = minOf(until, month.atEndOfMonth())
                RecapMonth(month, (ChronoUnit.DAYS.between(from, to) + 1).toInt())
            }
            .toList()

    private fun models(replies: List<RecapRow>): List<RecapModel> {
        val named = replies.mapNotNull { it.modelId?.takeIf(String::isNotBlank) }
        if (named.isEmpty()) return emptyList()
        return named.groupingBy { it.substringAfterLast('/').lowercase() }.eachCount().entries
            .sortedByDescending { it.value }
            .take(TOP_MODELS)
            .map { (key, count) ->
                RecapModel(named.last { it.substringAfterLast('/').lowercase() == key }, (count * FULL_PERCENT / named.size).coerceAtLeast(1))
            }
    }

    internal fun kind(sentAt: List<Long>, deeds: RecapDeeds, zone: ZoneId): RecapKind {
        val hours = sentAt.map { Instant.ofEpochMilli(it).atZone(zone).hour }
        if (hours.isNotEmpty()) {
            if (hours.count { it in NIGHT_HOURS } >= hours.size * NIGHT_SHARE) return RecapKind.NIGHT_OWL
            if (hours.count { it in MORNING_HOURS } >= hours.size * MORNING_SHARE) return RecapKind.EARLY_BIRD
        }
        if (deeds.isEmpty) return RecapKind.THINKER
        val scores = listOf(
            RecapKind.BUILDER to deeds.files * 3,
            RecapKind.RESEARCHER to deeds.searches,
            RecapKind.COMMANDER to deeds.phoneActions / 5,
            RecapKind.PLANNER to deeds.reminders * 3,
        )
        return scores.maxBy { it.second }.first
    }
}

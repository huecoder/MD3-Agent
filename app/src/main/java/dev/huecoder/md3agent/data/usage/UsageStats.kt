package dev.huecoder.md3agent.data.usage

import dev.huecoder.md3agent.data.db.UsageRow
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

enum class UsagePeriod(val days: Long?) { DAY(1), WEEK(7), MONTH(30), ALL(null) }

enum class UsageMetric { COST, TOKENS }

enum class BucketUnit { HOUR, DAY, MONTH }

data class ModelShare(val modelId: String, val costUsd: Double, val inputTokens: Long, val outputTokens: Long) {
    val tokens: Long get() = inputTokens + outputTokens

    fun value(metric: UsageMetric): Double = if (metric == UsageMetric.COST) costUsd else tokens.toDouble()
}

data class UsageBucket(val start: Long, val costUsd: Double, val tokens: Long) {
    fun value(metric: UsageMetric): Double = if (metric == UsageMetric.COST) costUsd else tokens.toDouble()
}

data class UsageSummary(
    val costUsd: Double,
    val replies: Int,
    val unpricedReplies: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val cachedTokens: Long,
    val models: List<ModelShare>,
    val buckets: List<UsageBucket>,
    val unit: BucketUnit,
) {
    val hasCost: Boolean get() = replies > unpricedReplies

    val tokens: Long get() = inputTokens + outputTokens
}

object UsageStats {
    private const val UNKNOWN_MODEL = "?"
    private const val MAX_MONTHS = 36L

    fun since(period: UsagePeriod, now: Long, zone: ZoneId): Long {
        val days = period.days ?: return 0L
        val current = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        return if (period == UsagePeriod.DAY) {
            current.truncatedTo(ChronoUnit.HOURS).minusHours(HOURS_PER_DAY - 1).toInstant().toEpochMilli()
        } else {
            current.truncatedTo(ChronoUnit.DAYS).minusDays(days - 1).toInstant().toEpochMilli()
        }
    }

    fun summarize(rows: List<UsageRow>, period: UsagePeriod, now: Long, zone: ZoneId): UsageSummary {
        val from = since(period, now, zone)
        val inRange = rows.filter { it.createdAt in from..now }
        val unit = when (period) {
            UsagePeriod.DAY -> BucketUnit.HOUR
            UsagePeriod.WEEK, UsagePeriod.MONTH -> BucketUnit.DAY
            UsagePeriod.ALL -> BucketUnit.MONTH
        }
        val starts = bucketStarts(unit, inRange.minOfOrNull { it.createdAt } ?: now, from, now, zone)
        val buckets = starts.map { start -> UsageBucket(start, 0.0, 0L) }.toMutableList()
        inRange.forEach { row ->
            val index = starts.indexOfLast { it <= row.createdAt }.takeIf { it >= 0 } ?: return@forEach
            val bucket = buckets[index]
            buckets[index] = bucket.copy(costUsd = bucket.costUsd + (row.costUsd ?: 0.0), tokens = bucket.tokens + row.promptTokens + row.completionTokens)
        }
        val models = inRange.groupBy { it.modelId?.substringAfterLast('/')?.ifBlank { null } ?: UNKNOWN_MODEL }
            .map { (model, used) ->
                ModelShare(model, used.sumOf { it.costUsd ?: 0.0 }, used.sumOf { it.promptTokens.toLong() }, used.sumOf { it.completionTokens.toLong() })
            }
            .sortedWith(compareByDescending<ModelShare> { it.costUsd }.thenByDescending { it.tokens })
        return UsageSummary(
            costUsd = inRange.sumOf { it.costUsd ?: 0.0 },
            replies = inRange.size,
            unpricedReplies = inRange.count { it.costUsd == null },
            inputTokens = inRange.sumOf { it.promptTokens.toLong() },
            outputTokens = inRange.sumOf { it.completionTokens.toLong() },
            cachedTokens = inRange.sumOf { (it.cachedTokens ?: 0).toLong() },
            models = models,
            buckets = buckets,
            unit = unit,
        )
    }

    private fun bucketStarts(unit: BucketUnit, earliest: Long, from: Long, now: Long, zone: ZoneId): List<Long> {
        val end = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        return when (unit) {
            BucketUnit.HOUR -> stepsBack(end.truncatedTo(ChronoUnit.HOURS), HOURS_PER_DAY) { it.minusHours(1) }
            BucketUnit.DAY -> {
                val days = ChronoUnit.DAYS.between(ZonedDateTime.ofInstant(Instant.ofEpochMilli(from), zone).truncatedTo(ChronoUnit.DAYS), end.truncatedTo(ChronoUnit.DAYS)) + 1
                stepsBack(end.truncatedTo(ChronoUnit.DAYS), days) { it.minusDays(1) }
            }
            BucketUnit.MONTH -> {
                val month = end.truncatedTo(ChronoUnit.DAYS).withDayOfMonth(1)
                val first = ZonedDateTime.ofInstant(Instant.ofEpochMilli(earliest), zone).truncatedTo(ChronoUnit.DAYS).withDayOfMonth(1)
                val months = (ChronoUnit.MONTHS.between(first, month) + 1).coerceIn(1, MAX_MONTHS)
                stepsBack(month, months) { it.minusMonths(1) }
            }
        }
    }

    private fun stepsBack(last: ZonedDateTime, count: Long, previous: (ZonedDateTime) -> ZonedDateTime): List<Long> =
        generateSequence(last, previous).take(count.toInt()).map { it.toInstant().toEpochMilli() }.toList().asReversed()

    private const val HOURS_PER_DAY = 24L
}

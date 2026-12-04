package dev.huecoder.md3agent.data.usage

import dev.huecoder.md3agent.data.db.UsageRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class UsageStatsTest {
    private val zone = ZoneId.of("UTC")
    private val now = ZonedDateTime.of(2026, 11, 28, 15, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L

    private fun row(model: String, ago: Long, cost: Double?) = UsageRow(model, now - ago, 1_000, 200, null, cost)

    @Test
    fun weekSplitsIntoDaysAndModels() {
        val rows = listOf(
            row("openrouter/anthropic/claude-sonnet-5", 1 * hour, 0.02),
            row("gpt-5-mini", 26 * hour, null),
            row("gpt-5-mini", 30 * 24 * hour, 1.0),
        )
        val week = UsageStats.summarize(rows, UsagePeriod.WEEK, now, zone)
        assertEquals(7, week.buckets.size)
        assertEquals(2, week.replies)
        assertEquals(1, week.unpricedReplies)
        assertEquals(0.02, week.costUsd, 1e-9)
        assertEquals(listOf("claude-sonnet-5", "gpt-5-mini"), week.models.map { it.modelId })
        assertEquals(1_200L, week.buckets.last().tokens)
        assertTrue(week.hasCost)
    }

    @Test
    fun dayHasHourlyBucketsAndAllTimeHasMonths() {
        val rows = listOf(row("m", 2 * hour, null), row("m", 70 * 24 * hour, null))
        val day = UsageStats.summarize(rows, UsagePeriod.DAY, now, zone)
        assertEquals(24, day.buckets.size)
        assertEquals(1, day.replies)
        assertFalse(day.hasCost)
        val all = UsageStats.summarize(rows, UsagePeriod.ALL, now, zone)
        assertEquals(BucketUnit.MONTH, all.unit)
        assertEquals(3, all.buckets.size)
        assertEquals(2, all.replies)
    }
}

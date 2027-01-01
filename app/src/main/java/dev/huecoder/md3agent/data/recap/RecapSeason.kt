package dev.huecoder.md3agent.data.recap

import java.time.LocalDate
import java.time.ZoneId

data class RecapSeason(val year: Int) {
    val firstDay: LocalDate get() = LocalDate.of(year, 1, 1)
    val lastDay: LocalDate get() = LocalDate.of(year, 12, 31)

    fun start(zone: ZoneId): Long = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()

    fun end(zone: ZoneId): Long = lastDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        private const val OPENS_IN_DECEMBER = 25

        fun on(today: LocalDate): RecapSeason? = when {
            today.monthValue == 1 -> RecapSeason(today.year - 1)
            today.monthValue == 12 && today.dayOfMonth >= OPENS_IN_DECEMBER -> RecapSeason(today.year)
            else -> null
        }
    }
}

package com.ryhandd.searchscreenshot.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Date filter. Both ends are whole days and both are included. */
data class DateRange(val from: LocalDate, val to: LocalDate) {

    fun startMillis(zone: ZoneId): Long = from.atStartOfDay(zone).toInstant().toEpochMilli()

    /** First moment after the range. */
    fun endMillis(zone: ZoneId): Long = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        fun lastDays(days: Int, today: LocalDate) = DateRange(today.minusDays(days - 1L), today)
        fun thisYear(today: LocalDate) = DateRange(today.withDayOfYear(1), today)
    }
}

/** The choices of the date filter. */
sealed interface Period {
    fun range(today: LocalDate): DateRange?

    data object All : Period { override fun range(today: LocalDate) = null }
    data object Today : Period { override fun range(today: LocalDate) = DateRange(today, today) }
    data object Week : Period { override fun range(today: LocalDate) = DateRange.lastDays(7, today) }
    data object Month : Period { override fun range(today: LocalDate) = DateRange.lastDays(30, today) }
    data object Year : Period { override fun range(today: LocalDate) = DateRange.thisYear(today) }
    data class Custom(val range: DateRange) : Period { override fun range(today: LocalDate) = range }
}

/** Reads the moment a screenshot was taken from its file name. */
object NameDate {
    private val PATTERN =
        Regex("(20\\d{2})[-_. ]?(\\d{2})[-_. ]?(\\d{2})(?:[-_. ]+(?:at[-_. ]+)?|T)?(\\d{2})[-_.:]?(\\d{2})[-_.:]?(\\d{2})")

    /**
     * File names survive a move to a new phone, while the media store then only knows the copy date.
     * Returns null when the name has no believable time.
     */
    fun parse(name: String, zone: ZoneId, now: Instant): Long? {
        val g = PATTERN.find(name)?.groupValues ?: return null
        val taken = try {
            LocalDateTime.of(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].toInt())
                .atZone(zone).toInstant()
        } catch (_: DateTimeException) {
            return null
        }
        return taken.takeIf { it <= now.plusSeconds(86_400) }?.toEpochMilli()
    }
}

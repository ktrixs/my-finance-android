package app.myfinance.ui

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Dates and times as the provider stated them (Kigali time for MoMo and I&M). */
object Format {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val DATE_TIME = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.ENGLISH)
    private val DAY_THIS_YEAR = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
    private val DAY_OTHER_YEAR = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
    private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun at(epochMs: Long, offsetSeconds: Int): OffsetDateTime =
        Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds))

    fun time(epochMs: Long, offsetSeconds: Int): String = at(epochMs, offsetSeconds).format(TIME)

    fun dateTime(epochMs: Long, offsetSeconds: Int): String = at(epochMs, offsetSeconds).format(DATE_TIME)

    fun date(date: LocalDate): String = date.format(DATE)

    /** "Today", "Yesterday", "Saturday 19 December", or with the year when it isn't this year. */
    fun dayHeader(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (day.year == today.year) day.format(DAY_THIS_YEAR) else day.format(DAY_OTHER_YEAR)
    }
}

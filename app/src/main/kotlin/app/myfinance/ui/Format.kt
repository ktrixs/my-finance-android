package app.myfinance.ui

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Stays in one piece when the text it is part of goes over two lines: "Today 14:47", "5,000 RWF". */
fun String.unbroken(): String = replace(' ', '\u00A0')

/** Dates and times as the provider stated them (Kigali time for MoMo and I&M). */
object Format {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val DATE_TIME = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.ENGLISH)
    private val DAY_THIS_YEAR = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
    private val DAY_OTHER_YEAR = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
    private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun at(epochMs: Long, offsetSeconds: Int): OffsetDateTime =
        Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds))

    fun time(epochMs: Long, offsetSeconds: Int): String = at(epochMs, offsetSeconds).format(TIME)

    fun dateTime(epochMs: Long, offsetSeconds: Int): String = at(epochMs, offsetSeconds).format(DATE_TIME)

    fun date(date: LocalDate): String = date.format(DATE)

    /** "Today 14:20", "Yesterday 09:05", "Sat 19 Dec, 14:20". */
    fun shortDayTime(epochMs: Long, offsetSeconds: Int, today: LocalDate): String {
        val at = at(epochMs, offsetSeconds)
        val day = at.toLocalDate()
        val time = at.format(TIME)
        return when (day) {
            today -> "Today $time"
            today.minusDays(1) -> "Yesterday $time"
            else -> "${day.format(SHORT_DAY)}, $time"
        }
    }

    /** For the corner of a list row: "15:58" today, then "Yesterday", "19 Dec", or "19 Dec 2025" in another year. */
    fun rowTime(epochMs: Long, offsetSeconds: Int, today: LocalDate): String {
        val at = at(epochMs, offsetSeconds)
        val day = at.toLocalDate()
        return when {
            day == today -> at.format(TIME)
            day == today.minusDays(1) -> "Yesterday"
            day.year == today.year -> day.format(DAY_MONTH)
            else -> day.format(DATE)
        }
    }

    /** "Today", "Tomorrow", "Sat 2 Jan", for dates near today. */
    fun nearDay(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> day.format(SHORT_DAY)
    }

    /** "19 Dec". */
    fun dayMonth(day: LocalDate): String = day.format(DAY_MONTH)

    /** "Today", "Yesterday", "Saturday 19 December", or with the year when it isn't this year. */
    fun dayHeader(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (day.year == today.year) day.format(DAY_THIS_YEAR) else day.format(DAY_OTHER_YEAR)
    }
}

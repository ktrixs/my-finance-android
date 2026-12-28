package app.myfinance.insights

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** How often you pay someone, in words: "every Saturday", "every month, around the 2nd", "about twice a week". */
object Rhythm {
    /** Older visits say little about how it is now. */
    private const val LOOKBACK_DAYS = 185L
    private const val DAYS_IN_MONTH = 365.25 / 12
    private val WORKING_DAYS = DayOfWeek.MONDAY..DayOfWeek.FRIDAY

    /** [days] are those you paid on; null when they are too few, too far apart or too long ago to say. */
    fun of(days: Collection<LocalDate>, today: LocalDate): String? {
        val visits = days.filter { !it.isAfter(today) && it.isAfter(today.minusDays(LOOKBACK_DAYS)) }.distinct().sorted()
        if (visits.size < 3) return null
        val gaps = visits.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
        val gap = gaps.sorted()[gaps.size / 2]
        // What you stopped doing is no habit any more.
        if (ChronoUnit.DAYS.between(visits.last(), today) > maxOf(gap * 2.5, 10.0)) return null
        val steady = gaps.count { abs(it - gap) <= maxOf(1.0, gap * 0.25) } >= gaps.size * 0.7

        val (day, onDay) = visits.groupingBy { it.dayOfWeek }.eachCount().maxBy { it.value }
        val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val share = onDay / visits.size.toDouble()
        val rate = (visits.size - 1) / ChronoUnit.DAYS.between(visits.first(), visits.last()).toDouble()
        return when {
            rate >= 0.8 -> "almost every day"
            visits.size >= 6 && rate >= 0.55 && visits.all { it.dayOfWeek in WORKING_DAYS } -> "almost every working day"
            steady && gap in 6..8 -> if (share >= 0.75) "every $name" else "every week"
            steady && gap in 13..15 -> if (share >= 0.75) "every other $name" else "every two weeks"
            steady && gap in 26..35 -> around(visits)?.let { "every month, around the $it" } ?: "every month"
            share >= 0.7 && visits.size >= 5 -> "mostly on ${name}s"
            else -> often(rate)
        }
    }

    /** "2nd", when they all fall around the same day of the month. */
    private fun around(visits: List<LocalDate>): String? {
        val days = visits.map { it.dayOfMonth }
        val usual = days.sorted()[days.size / 2]
        fun apart(day: Int) = abs(day - usual).let { minOf(it, (DAYS_IN_MONTH - it).roundToInt()) }
        return if (days.all { apart(it) <= 3 }) ordinal(usual) else null
    }

    private fun often(rate: Double): String? {
        val week = rate * 7
        val month = rate * DAYS_IN_MONTH
        return when {
            week >= 1.5 -> "about ${times(week.roundToInt())} a week"
            month >= 0.75 -> "about ${times(month.roundToInt())} a month"
            else -> null
        }
    }

    private fun times(count: Int): String = when (count) {
        1 -> "once"
        2 -> "twice"
        else -> "$count times"
    }

    fun ordinal(day: Int): String = "$day" + when {
        day % 100 in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
}

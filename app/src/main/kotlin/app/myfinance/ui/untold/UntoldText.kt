package app.myfinance.ui.untold

import app.myfinance.data.Money
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightKind
import app.myfinance.insights.Untold
import app.myfinance.ui.Format
import app.myfinance.ui.unbroken
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** What there is to say about money that moved on I&M without an alert. */
object UntoldText {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    /** A month's figures miss it once it is this part of what was spent, and not a small amount. */
    private const val PART = 50
    private const val SMALL = 5_000L

    /** "Left on 12 Nov", "Came between 4 and 19 Oct". */
    fun title(u: Untold): String = "${if (u.minor < 0) "Left" else "Came"} ${days(u)}"

    /** "on 12 Nov", "between 28 Oct and 3 Nov". */
    private fun days(u: Untold): String {
        val from = u.after.toLocalDate()
        val to = u.before.toLocalDate()
        return when {
            from == to -> "on ${day(to)}"
            YearMonth.from(from) == u.month -> "between ${from.dayOfMonth} and ${day(to)}"
            else -> "between ${day(from)} and ${day(to)}"
        }
    }

    /** A date that never breaks over two lines. */
    private fun day(date: LocalDate) = Format.dayMonth(date).unbroken()

    /** What shows it: "I&M had 240,300 RWF after the alert of 07:30, and 60,260 RWF before the one of 19:40." */
    fun proof(u: Untold): String {
        fun amount(minor: Long) = Money.format(minor, "RWF")
        val sameDay = u.after.toLocalDate() == u.before.toLocalDate()
        fun whenItCame(at: LocalDateTime) = (if (sameDay) "" else day(at.toLocalDate()) + ", ") + at.format(TIME)
        val known = u.toMinor - u.fromMinor - u.minor
        val days = ChronoUnit.DAYS.between(u.after.toLocalDate(), u.before.toLocalDate())
        return listOfNotNull(
            "I&M had ${amount(u.fromMinor)} after the alert of ${whenItCame(u.after)}, and ${amount(u.toMinor)} before the one of ${whenItCame(u.before)}.",
            known.takeIf { it != 0L }?.let { "The app knows of ${amount(abs(it))} that ${if (it > 0) "came" else "left"} in between." },
            "No alert came for $days days, so it can be more than one payment.".takeIf { days > A_FEW },
        ).joinToString(" ")
    }

    /** The one that is most to know about, for the way in from I&M's page. */
    fun largest(all: List<Untold>): String {
        val largest = all.maxBy { abs(it.minor) }
        val said = "${Money.format(abs(largest.minor), "RWF")} ${wentWhere(largest)} ${days(largest)}"
        return if (all.size == 1) "$said. No page counts it." else "${all.size} times. The largest: $said. No page counts them."
    }

    /** What moved in [month], for what Insights says stands out. Null when that is next to nothing beside what was [spentMinor]. */
    fun insight(all: List<Untold>, month: YearMonth, spentMinor: Long): Insight? {
        val mine = all.filter { it.month == month }
        val left = -mine.filter { it.minor < 0 }.sumOf { it.minor }
        val came = mine.filter { it.minor > 0 }.sumOf { it.minor }
        if (left + came < maxOf(SMALL, spentMinor / PART)) return null
        val said = listOfNotNull(
            left.takeIf { it > 0 }?.let { "${Money.format(it, "RWF")} left I&M" },
            came.takeIf { it > 0 }?.let { "${Money.format(it, "RWF")} came" + if (left > 0) "" else " to I&M" },
        ).joinToString(" and ")
        val largest = mine.maxBy { abs(it.minor) }
        val which = if (mine.size == 1) "It" else "The largest, ${Money.format(abs(largest.minor), "RWF")},"
        return Insight(
            InsightKind.UNTOLD,
            "$said without an alert",
            "The bank's balances show it, but nothing says what it was for, so no figure here counts it. $which ${wentWhere(largest)} ${days(largest)}.",
        )
    }

    private fun wentWhere(u: Untold) = if (u.minor < 0) "left" else "came"

    private const val A_FEW = 3
}

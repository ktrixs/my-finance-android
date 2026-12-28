package app.myfinance.ui.home

import app.myfinance.data.Money
import app.myfinance.insights.LeftToday
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SetAside
import app.myfinance.ui.Format
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** What today's one figure says. Home, its page and the widget have the same words. */
object LeftText {
    private const val CURRENCY = "RWF"

    /** The figure: what is left of today, or by how much it is over, or what is missing before payday. */
    fun figure(left: LeftToday): Long = if (left.shortMinor > 0) left.shortMinor else abs(left.leftMinor)

    /** What follows the figure and its currency: "left today", "over today" or "short". */
    fun says(left: LeftToday): String = when {
        left.shortMinor > 0 -> "short"
        left.leftMinor < 0 -> "over today"
        else -> "left today"
    }

    /**
     * The line under it: "21,600 of 39,400 RWF spent", with what went to bills, which take nothing from the day. Or why
     * there is nothing for today.
     */
    fun under(left: LeftToday, today: LocalDate, hideAmounts: Boolean): String {
        val money = { minor: Long -> if (hideAmounts) "•••" else Money.format(minor, CURRENCY) }
        val safe = left.safe
        return when {
            safe != null && left.shortMinor > 0 -> "before ${payday(safe)}"
            left.shareMinor > 0 && left.takenMinor > 0 -> {
                val taken = if (hideAmounts) "•••" else Money.number(left.takenMinor, CURRENCY)
                "$taken of ${money(left.shareMinor)} spent" + if (left.billsMinor > 0) ", besides ${money(left.billsMinor)} for bills" else ""
            }
            left.shareMinor > 0 -> if (left.billsMinor > 0) "Only ${money(left.billsMinor)} for bills so far" else "Nothing spent yet"
            left.goesByBudget -> "${month(today)}'s budget is used up"
            safe != null -> "Nothing is left until ${payday(safe)}"
            else -> ""
        }
    }

    /** "payday on 25 Dec", or "the end of December" without a salary. */
    fun payday(safe: SafeToSpend): String =
        if (safe.paydayFromSalary) "payday on ${Format.dayMonth(safe.payday)}" else "the end of ${month(safe.payday.minusDays(1))}"

    fun month(day: LocalDate): String = day.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
}

/** What the money until payday has to do first. */
object SafeText {
    /** "until payday on 25 Dec (4 days)", or "until the end of December (11 days)" without a salary. */
    fun until(safe: SafeToSpend): String = "until ${LeftText.payday(safe)} (${days(safe.daysLeft)})"

    fun days(count: Int): String = if (count == 1) "1 day" else "$count days"

    /** "Not set aside: 450,000 RWF for Tuition about 3 Jan. You last paid it from Binance, and that much is there." Null without any. */
    fun fromBinance(safe: SafeToSpend, hideAmounts: Boolean): String? {
        if (safe.fromBinance.isEmpty()) return null
        val each = safe.fromBinance.map { (if (hideAmounts) "•••" else Money.format(it.amountMinor, "RWF")) + " for " + named(it) }
        return "Not set aside: ${joined(each)}. You last paid ${if (each.size == 1) "it" else "them"} from Binance, and that much is there."
    }

    /** "Bank loan", or "Tuition about 3 Jan" once the app knows when it comes again. */
    fun named(payment: SetAside): String = payment.name + (payment.about?.let { " about ${Format.dayMonth(it)}" } ?: "")

    private fun joined(parts: List<String>): String =
        if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}

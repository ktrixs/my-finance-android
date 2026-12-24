package app.myfinance.reminders

import app.myfinance.data.Money
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.RecurringPayment
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayeeKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Where tapping a reminder, or a shortcut on the app's icon, takes you. Reminders are numbered by these, so new ones
 * go at the end.
 */
enum class Opens(
    /** Opens the screen to pay from, on this kind of payee and with nothing filled in: who and how much is yours to say. */
    val pays: PayeeKind? = null,
) {
    HOME,
    INSIGHTS,
    SEND(PayeeKind.NUMBER),
    PAY_SHOP(PayeeKind.SHOP),
    TO_BANK(PayeeKind.BANK),
}

/**
 * One reminder. [key] makes sure it is sent once; a locked screen shows only [publicTitle], so amounts stay
 * private there.
 */
data class ReminderNote(
    val key: String,
    val title: String,
    val text: String,
    val publicTitle: String,
    val opens: Opens = Opens.HOME,
)

/** What the morning reminders say. Amounts are in RWF. */
object ReminderText {
    private const val CURRENCY = "RWF"

    /** The month in review goes out on the 1st, or on the next two days if the phone was off. */
    const val REVIEW_UNTIL_DAY = 3

    /** The regular payments expected tomorrow, in one reminder; null when none is. */
    fun billsDue(recurring: List<RecurringPayment>, today: LocalDate): ReminderNote? {
        val tomorrow = today.plusDays(1)
        val due = recurring.filter { it.nextDate == tomorrow }.sortedByDescending { it.typicalMinor }
        if (due.isEmpty()) return null
        val key = "bills|$tomorrow"
        if (due.size == 1) {
            val bill = due.single()
            return ReminderNote(
                key = key,
                title = "${bill.name} is due tomorrow",
                text = "Usually ${money(bill.typicalMinor)}, ${bill.cadence.label.lowercase(Locale.ENGLISH)}.",
                publicTitle = "A bill is due tomorrow",
            )
        }
        return ReminderNote(
            key = key,
            title = "${due.size} bills due tomorrow: ${money(due.sumOf { it.typicalMinor })}",
            text = joinAnd(due.map { "${it.name} ${money(it.typicalMinor)}" }) + ".",
            publicTitle = "Bills are due tomorrow",
        )
    }

    /**
     * Last month in a few lines: what you spent against the month before, where most of it went, what came
     * in and what you saved. Only in the first [REVIEW_UNTIL_DAY] days of a month; null if the month had nothing.
     */
    fun monthReview(all: List<Categorized>, today: LocalDate): ReminderNote? {
        if (today.dayOfMonth > REVIEW_UNTIL_DAY) return null
        val month = YearMonth.from(today).minusMonths(1)
        val summary = Analytics.month(all, month, CURRENCY, month.atEndOfMonth())
        val saved = all.filter {
            it.category == Categories.SAVINGS && it.txn.direction == Direction.DEBIT && it.txn.currency == CURRENCY &&
                it.txn.wallet != Wallet.BINANCE && it.txn.isIn(month)
        }.sumOf { it.txn.amountMinor }
        if (summary.spentMinor == 0L && summary.incomeMinor == 0L && saved == 0L) return null

        val name = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val before = month.minusMonths(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val lines = buildList {
            val previous = summary.previousSpentMinor
            if (previous > 0 && summary.spentMinor > 0) {
                val change = ((summary.spentMinor - previous) * 100.0 / previous).roundToInt()
                add(
                    when {
                        change > 0 -> "$change% more than $before."
                        change < 0 -> "${-change}% less than $before."
                        else -> "The same as $before."
                    },
                )
            }
            summary.categories.firstOrNull()?.let { add("Most went to ${it.category.name}: ${money(it.amountMinor)}.") }
            if (summary.incomeMinor > 0) add("Money in: ${money(summary.incomeMinor)}.")
            if (saved > 0) add("Saved: ${money(saved)}.")
        }
        return ReminderNote(
            key = "month|$month",
            title = "Your $name: ${money(summary.spentMinor)} spent",
            text = lines.joinToString(" "),
            publicTitle = "Your $name in review",
            opens = Opens.INSIGHTS,
        )
    }

    private fun money(minor: Long) = Money.format(minor, CURRENCY)

    private fun joinAnd(parts: List<String>) =
        if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}

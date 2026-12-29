package app.myfinance.insights

import java.time.format.TextStyle
import java.util.Locale

enum class InsightKind { BUDGET, UNSORTED, OVERDRAFT, UNTOLD }

/** One short observation about the month, in plain words. */
data class Insight(
    val kind: InsightKind,
    val title: String,
    val text: String,
    /** The category it is about, so the card can open it. */
    val categoryKey: String? = null,
)

/** Spending against the month before, for the line under the month's total. */
data class Comparison(
    /** Rounded percentage change; negative when you spent less. */
    val percent: Int,
    /** "29% more", or "About the same". */
    val change: String,
    /** What that is measured against: "than at this point last month". */
    val against: String,
) {
    val text: String get() = "$change $against"
}

/** Turns a month's figures into short sentences. [money] formats an amount in the month's currency. */
class InsightWriter(private val money: (Long) -> String) {
    fun comparison(summary: MonthSummary): Comparison? {
        val before = summary.previousSpentSameDayMinor
        if (before <= 0 || summary.daysElapsed == 0) return null
        val change = Change(summary.spentMinor, before)
        return Comparison(change.percent, change.words, change.against(if (summary.isCurrent) "at this point last month" else monthName(summary.month.minusMonths(1))))
    }

    /** What asks for something to be done about it, or is seldom enough to be told. What the page has a part for isn't here. */
    fun write(summary: MonthSummary, budgets: List<BudgetStatus> = emptyList()): List<Insight> = buildList {
        budgetInsight(budgets, summary)?.let(::add)
        if (summary.unsortedMinor > 0 && summary.unsortedMinor * 20 >= summary.spentMinor.coerceAtLeast(1)) {
            add(Insight(InsightKind.UNSORTED, "Help sort ${money(summary.unsortedMinor)}", unsorted(summary.unsortedPayees, summary.unsortedNameless)))
        }
        if (summary.overdraftUses > 0) {
            val times = if (summary.overdraftUses == 1) "once" else "${summary.overdraftUses} times"
            add(
                Insight(
                    InsightKind.OVERDRAFT,
                    "You used the MoMo overdraft $times",
                    "It cost you ${money(summary.overdraftFeesMinor)} in fees and interest ${period(summary)}.",
                    Categories.FEES.key,
                ),
            )
        }
    }

    /** Where it went, and what to do about it. A payment without a name, such as one the bank sent no alert for, has no payee to remember. */
    private fun unsorted(payees: Int, nameless: Int): String {
        val payments = if (nameless == 1) "one payment" else "$nameless payments"
        if (payees == 0) return "This was $payments without a name, so only you can say what ${if (nameless == 1) "it was" else "they were"} for."
        val known = if (payees == 1) "one payee" else "$payees payees"
        val also = if (nameless > 0) ", and $payments without a name" else ""
        return "This went to $known the app doesn't know yet$also. Give each a category once and the app remembers."
    }

    private fun budgetInsight(budgets: List<BudgetStatus>, summary: MonthSummary): Insight? {
        // Once the month is over, nothing is left to watch in it: only what went over its budget is worth a word.
        val worst = budgets.filter { it.state == BudgetState.OVER || (summary.isCurrent && it.state != BudgetState.ON_TRACK) }
            .maxByOrNull { if (it.state == BudgetState.OVER) 10 + it.used else it.used } ?: return null
        val name = worst.category?.name ?: "monthly"
        return when (worst.state) {
            BudgetState.OVER -> Insight(
                InsightKind.BUDGET,
                "Over your $name budget",
                (if (summary.isCurrent) "You've spent" else "You spent") +
                    " ${money(worst.spentMinor)} of ${money(worst.limitMinor)}, ${money(-worst.leftMinor)} more than planned.",
                worst.category?.key,
            )
            else -> if (worst.projectedMinor > worst.limitMinor) {
                Insight(
                    InsightKind.BUDGET,
                    "Slow down on ${worst.category?.name ?: "spending"}",
                    "At this pace you'll spend ${money(worst.projectedMinor)} by the end of the month, " +
                        "${money(worst.projectedMinor - worst.limitMinor)} over your budget.",
                    worst.category?.key,
                )
            } else {
                Insight(
                    InsightKind.BUDGET,
                    "${worst.percentUsed}% of your $name budget used",
                    "${money(worst.leftMinor)} left for the rest of the month.",
                    worst.category?.key,
                )
            }
        }
    }

    private fun period(summary: MonthSummary) = if (summary.isCurrent) "this month" else "in ${monthName(summary.month)}"

    private fun monthName(month: java.time.YearMonth) = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
}

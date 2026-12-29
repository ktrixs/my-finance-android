package app.myfinance.insights

import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class InsightKind { BUDGET, UNSORTED, OVERDRAFT }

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
        val change = (summary.spentMinor - before).toDouble() / before
        val percent = (change * 100).roundToInt()
        val reference = if (summary.isCurrent) "at this point last month" else monthName(summary.month.minusMonths(1))
        return when {
            abs(percent) < 3 -> Comparison(percent, "About the same", "as $reference")
            percent < 0 -> Comparison(percent, "${-percent}% less", "than $reference")
            else -> Comparison(percent, "$percent% more", "than $reference")
        }
    }

    /** What asks for something to be done about it, or is seldom enough to be told. What the page has a part for isn't here. */
    fun write(summary: MonthSummary, budgets: List<BudgetStatus> = emptyList()): List<Insight> = buildList {
        budgetInsight(budgets, summary)?.let(::add)
        if (summary.unsortedMinor > 0 && summary.unsortedMinor * 20 >= summary.spentMinor.coerceAtLeast(1)) {
            val payees = if (summary.unsortedPayees == 1) "one payee" else "${summary.unsortedPayees} payees"
            add(
                Insight(
                    InsightKind.UNSORTED,
                    "Help sort ${money(summary.unsortedMinor)}",
                    "This went to $payees the app doesn't know yet. Give each a category once and the app remembers.",
                ),
            )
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

    private fun budgetInsight(budgets: List<BudgetStatus>, summary: MonthSummary): Insight? {
        val worst = budgets.filter { it.state != BudgetState.ON_TRACK }
            .maxByOrNull { if (it.state == BudgetState.OVER) 10 + it.used else it.used } ?: return null
        val name = worst.category?.name ?: "monthly"
        return when (worst.state) {
            BudgetState.OVER -> Insight(
                InsightKind.BUDGET,
                "Over your $name budget",
                "You've spent ${money(worst.spentMinor)} of ${money(worst.limitMinor)}, ${money(-worst.leftMinor)} more than planned.",
                worst.category?.key,
            )
            else -> if (summary.isCurrent && worst.projectedMinor > worst.limitMinor) {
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
                    "${(worst.used * 100).roundToInt()}% of your $name budget used",
                    "${money(worst.leftMinor)} left for the rest of the month.",
                    worst.category?.key,
                )
            }
        }
    }

    private fun period(summary: MonthSummary) = if (summary.isCurrent) "this month" else "in ${monthName(summary.month)}"

    private fun monthName(month: java.time.YearMonth) = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
}

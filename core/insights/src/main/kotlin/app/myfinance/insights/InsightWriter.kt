package app.myfinance.insights

import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class InsightKind { BUDGET, UNSORTED, CATEGORY_UP, CATEGORY_DOWN, FEES, TOP_PLACE, OVERDRAFT }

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
        biggestMove(summary, up = true)?.let(::add)
        if (summary.feesMinor > 0) {
            val top = summary.fees.first()
            val part = if (top.amountMinor * 2 > summary.feesMinor) "Most of it" else "The largest part"
            val rest = if (summary.fees.size > 1) " $part was ${top.label.replaceFirstChar(Char::lowercase)}, ${money(top.amountMinor)}." else ""
            add(
                Insight(
                    InsightKind.FEES,
                    "Fees cost you ${money(summary.feesMinor)}",
                    "That's what MoMo and the bank charged ${period(summary)}.$rest",
                    Categories.FEES.key,
                ),
            )
        }
        summary.places.firstOrNull()?.takeIf { it.count >= 2 }?.let { place ->
            add(
                Insight(
                    InsightKind.TOP_PLACE,
                    "Your top payee: ${place.name}",
                    "${place.count} payments, ${money(place.amountMinor)} in total ${period(summary)}" +
                        if (place.backMinor > 0) ", with what came back taken off." else ".",
                    place.category.key,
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
        biggestMove(summary, up = false)?.let(::add)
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

    /** The category that moved most against the month before, when the move is big enough to matter. */
    private fun biggestMove(summary: MonthSummary, up: Boolean): Insight? {
        val reference = if (summary.isCurrent) "last month" else monthName(summary.month.minusMonths(1))
        val candidates = summary.categories.filter { it.category != Categories.FEES && it.previousMinor > 0 }
        val move = if (up) {
            candidates.filter { it.amountMinor > it.previousMinor }.maxByOrNull { it.amountMinor - it.previousMinor }
        } else {
            // Going down only means something for a finished month, or near the end of this one.
            if (summary.isCurrent && summary.daysElapsed < summary.daysInMonth - 3) return null
            candidates.filter { it.amountMinor < it.previousMinor }.maxByOrNull { it.previousMinor - it.amountMinor }
        } ?: return null
        val delta = abs(move.amountMinor - move.previousMinor)
        val percent = (delta * 100.0 / move.previousMinor).roundToInt()
        if (percent < 20 || delta < MIN_MOVE_MINOR) return null
        return if (up) {
            Insight(
                InsightKind.CATEGORY_UP,
                "${move.category.name} is up $percent%",
                "${money(move.amountMinor)} so far against ${money(move.previousMinor)} in all of $reference.",
                move.category.key,
            )
        } else {
            Insight(
                InsightKind.CATEGORY_DOWN,
                "${move.category.name} is down $percent%",
                "${money(move.amountMinor)} against ${money(move.previousMinor)} in $reference. Nice.",
                move.category.key,
            )
        }
    }

    private fun period(summary: MonthSummary) = if (summary.isCurrent) "this month" else "in ${monthName(summary.month)}"

    private fun monthName(month: java.time.YearMonth) = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    private companion object {
        const val MIN_MOVE_MINOR = 5_000L
    }
}

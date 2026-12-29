package app.myfinance.insights

import java.time.YearMonth
import kotlin.math.ceil
import kotlin.math.roundToLong

/** A monthly limit for one category, or for all spending when [categoryKey] is null. */
data class Budget(
    val categoryKey: String?,
    val limitMinor: Long,
    val currency: String = "RWF",
    /** The month you set it in. What the months before that cost, no one had planned. Null counts for every month. */
    val since: YearMonth? = null,
) {
    fun countsIn(month: YearMonth): Boolean = since == null || !month.isBefore(since)
}

enum class BudgetState {
    ON_TRACK,

    /** 80% used, or the month's pace points past the limit. */
    WATCH,
    OVER,
}

data class BudgetStatus(
    val budget: Budget,
    /** Null for the overall budget. */
    val category: Category?,
    val spentMinor: Long,
    val limitMinor: Long,
    /** Spent divided by the limit; above 1 when over. */
    val used: Double,
    /** Where spending lands at the end of the month if it keeps this pace. */
    val projectedMinor: Long,
    val leftMinor: Long,
    val daysLeft: Int,
    val state: BudgetState,
) {
    /** How much of it is used, never rounded up: only one that is used up says 100. */
    val percentUsed: Int get() = (used * 100).toInt()
}

object BudgetMath {
    const val WATCH_AT = 0.8

    fun status(budget: Budget, summary: MonthSummary): BudgetStatus {
        val category = Categories.byKey(budget.categoryKey)
        val spent = if (budget.categoryKey == null) {
            summary.spentMinor
        } else {
            summary.categories.firstOrNull { it.category.key == budget.categoryKey }?.amountMinor ?: 0L
        }.coerceAtLeast(0)
        val used = if (budget.limitMinor > 0) spent.toDouble() / budget.limitMinor else 0.0
        val elapsed = summary.daysElapsed.coerceAtLeast(1)
        val projected = if (summary.isCurrent) {
            (spent.toDouble() / elapsed * summary.daysInMonth).roundToLong().coerceAtLeast(spent)
        } else {
            spent
        }
        // Early in the month one big payment says little about the pace, so wait a week before warning on it.
        val paceSaysOver = summary.isCurrent && summary.daysElapsed >= 7 && projected > budget.limitMinor
        val state = when {
            spent > budget.limitMinor -> BudgetState.OVER
            used >= WATCH_AT || paceSaysOver -> BudgetState.WATCH
            else -> BudgetState.ON_TRACK
        }
        return BudgetStatus(
            budget = budget,
            category = category,
            spentMinor = spent,
            limitMinor = budget.limitMinor,
            used = used,
            projectedMinor = projected,
            leftMinor = budget.limitMinor - spent,
            daysLeft = if (summary.isCurrent) summary.daysInMonth - summary.daysElapsed else 0,
            state = state,
        )
    }

    /** A round number a little above what a month [usually][Analytics.usual] costs, to start a budget from. */
    fun suggest(usualMinor: Long?): Long? {
        if (usualMinor == null || usualMinor <= 0) return null
        val step = when {
            usualMinor < 20_000 -> 1_000.0
            usualMinor < 200_000 -> 5_000.0
            else -> 10_000.0
        }
        return (ceil(usualMinor * 1.05 / step) * step).roundToLong()
    }

    /** [suggest] for one category. How much betting would suit you isn't for the app to say. */
    fun suggestFor(category: Category, usualMinor: Long?): Long? = if (category == Categories.BETTING) null else suggest(usualMinor)
}

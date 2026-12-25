package app.myfinance.insights

import kotlin.math.ceil
import kotlin.math.roundToLong

/** A monthly limit for one category, or for all spending when [categoryKey] is null. */
data class Budget(val categoryKey: String?, val limitMinor: Long, val currency: String = "RWF")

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
)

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

    /** A round number a little above the recent average, to start a budget from. */
    fun suggest(averageMinor: Long?): Long? {
        if (averageMinor == null || averageMinor <= 0) return null
        val step = when {
            averageMinor < 20_000 -> 1_000.0
            averageMinor < 200_000 -> 5_000.0
            else -> 10_000.0
        }
        return (ceil(averageMinor * 1.05 / step) * step).roundToLong()
    }

    /** [suggest] for one category. How much betting would suit you isn't for the app to say. */
    fun suggestFor(category: Category, averageMinor: Long?): Long? = if (category == Categories.BETTING) null else suggest(averageMinor)
}

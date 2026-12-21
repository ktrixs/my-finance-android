package app.myfinance.ui.budgets

import app.myfinance.data.Ledger
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.PlannedStatus
import app.myfinance.insights.SalaryPlanner
import app.myfinance.parser.Direction
import java.time.LocalDate
import java.time.YearMonth

/** A category without a budget yet, with what it usually costs. */
data class BudgetCandidate(val category: Category, val averageMinor: Long?, val suggestedMinor: Long?, val spentMinor: Long)

data class BudgetsUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val summary: MonthSummary? = null,
    val overall: BudgetStatus? = null,
    val overallAverageMinor: Long? = null,
    val overallSuggestedMinor: Long? = null,
    val categories: List<BudgetStatus> = emptyList(),
    val candidates: List<BudgetCandidate> = emptyList(),
    val alertsOn: Boolean = true,
    /** The salary your plan uses, and the share it saves; null salary until you make a plan. */
    val salaryMinor: Long? = null,
    val savePercent: Int = SalaryPlanner.DEFAULT_SAVE_PERCENT,
    /** This month's payments to make (school fees, a loan), paid or not. */
    val payments: List<PlannedStatus> = emptyList(),
    /** Saved this month: money filed under Savings & crypto, less what came back out. */
    val savedMinor: Long = 0,
)

object BudgetsStateBuilder {
    private const val CURRENCY = "RWF"

    /** What went into Savings & crypto in [month], less what came back out; never below 0. */
    fun savedIn(ledger: Ledger, month: YearMonth): Long = ledger.categorized
        .filter { it.category == Categories.SAVINGS && it.txn.currency == CURRENCY && YearMonth.from(it.txn.date) == month }
        .sumOf { if (it.txn.direction == Direction.DEBIT) it.txn.amountMinor else -it.txn.amountMinor }
        .coerceAtLeast(0)

    fun build(
        ledger: Ledger,
        budgets: List<Budget>,
        alertsOn: Boolean,
        today: LocalDate,
        salaryMinor: Long? = null,
        savePercent: Int = SalaryPlanner.DEFAULT_SAVE_PERCENT,
    ): BudgetsUiState {
        // Payments to make are set aside by the plan, so budgets leave them out.
        val all = ledger.budgetable
        val month = YearMonth.from(today)
        val summary = Analytics.month(all, month, CURRENCY, today)
        val statuses = budgets.filter { it.currency == CURRENCY }.map { BudgetMath.status(it, summary) }
        val withBudget = statuses.mapNotNull { it.budget.categoryKey }.toSet()
        val spentBy = summary.categories.associate { it.category.key to it.amountMinor }
        val candidates = Categories.of(CategoryType.SPENDING)
            .filter { it.key !in withBudget }
            .map { category ->
                val average = Analytics.averageMonthly(all, category.key, month, 3, CURRENCY)
                BudgetCandidate(category, average, BudgetMath.suggest(average), spentBy[category.key] ?: 0L)
            }
            .sortedWith(compareByDescending<BudgetCandidate> { maxOf(it.averageMinor ?: 0L, it.spentMinor) }.thenBy { it.category.name })
        val overallAverage = Analytics.averageMonthly(all, null, month, 3, CURRENCY)
        return BudgetsUiState(
            loading = false,
            today = today,
            summary = summary,
            overall = statuses.firstOrNull { it.budget.categoryKey == null },
            overallAverageMinor = overallAverage,
            overallSuggestedMinor = BudgetMath.suggest(overallAverage),
            // Closest to running out first.
            categories = statuses.filter { it.budget.categoryKey != null }.sortedByDescending { it.used },
            candidates = candidates,
            alertsOn = alertsOn,
            salaryMinor = salaryMinor,
            savePercent = savePercent,
            payments = ledger.planned.forMonth(month),
            savedMinor = savedIn(ledger, month),
        )
    }
}

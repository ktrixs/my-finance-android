package app.myfinance.ui.insights

import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Comparison
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightWriter
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import java.time.LocalDate
import java.time.YearMonth

data class InsightsUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val month: YearMonth = YearMonth.now(),
    val currentMonth: YearMonth = YearMonth.now(),
    val currencies: List<String> = listOf("RWF"),
    val currency: String = "RWF",
    val summary: MonthSummary? = null,
    val comparison: Comparison? = null,
    val insights: List<Insight> = emptyList(),
    val overallBudget: BudgetStatus? = null,
    /** Money in and out for the six months ending with the chosen one. */
    val flows: List<MonthFlow> = emptyList(),
    /** Regular payments, shown for the current month. */
    val recurring: List<RecurringPayment> = emptyList(),
    val recurringMonthlyMinor: Long = 0,
)

object InsightsStateBuilder {
    fun build(
        ledger: Ledger,
        budgets: List<Budget>,
        month: YearMonth,
        currency: String,
        today: LocalDate,
        hideAmounts: Boolean = false,
    ): InsightsUiState {
        val all = ledger.categorized
        val currencies = Analytics.currencies(all).ifEmpty { listOf("RWF") }
        val chosen = currency.takeIf { it in currencies } ?: currencies.first()
        val current = YearMonth.from(today)
        val shownMonth = if (month.isAfter(current)) current else month
        val summary = Analytics.month(all, shownMonth, chosen, today)
        val statuses = budgets.filter { it.currency == chosen }.map { BudgetMath.status(it, summary) }
        val writer = InsightWriter { if (hideAmounts) "•••" else Money.format(it, chosen) }
        val recurring = if (shownMonth == current) RecurringDetector.detect(all, today, chosen) else emptyList()
        return InsightsUiState(
            loading = false,
            today = today,
            month = shownMonth,
            currentMonth = current,
            currencies = currencies,
            currency = chosen,
            summary = summary,
            comparison = writer.comparison(summary),
            insights = writer.write(summary, statuses),
            overallBudget = statuses.firstOrNull { it.budget.categoryKey == null },
            flows = Analytics.cashFlow(all, shownMonth, 6, chosen),
            recurring = recurring.sortedBy { it.nextDate },
            recurringMonthlyMinor = recurring.sumOf { it.monthlyMinor },
        )
    }
}

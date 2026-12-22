package app.myfinance.ui.insights

import app.myfinance.data.IndependenceInputs
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Comparison
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightWriter
import app.myfinance.insights.LoanStep
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import app.myfinance.ui.independence.IndependenceText
import java.time.LocalDate
import java.time.YearMonth

/** Loans in the chosen month: kept out of spending and income, so shown on their own. */
data class LoanMonthUi(
    val lentMinor: Long,
    val paidYouBackMinor: Long,
    val borrowedMinor: Long,
    val youPaidBackMinor: Long,
    val owedToYouNowMinor: Long,
    val youOweNowMinor: Long,
)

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
    /** Spending this month that went to payments to make: in the total, left out of the budget. */
    val paymentsSpentMinor: Long = 0,
    /** Money in and out for the six months ending with the chosen one. */
    val flows: List<MonthFlow> = emptyList(),
    /** Regular payments, shown for the current month. */
    val recurring: List<RecurringPayment> = emptyList(),
    val recurringMonthlyMinor: Long = 0,
    val loans: LoanMonthUi? = null,
    /** How long until your savings could pay for your life; shown with the current month, in RWF. */
    val independence: IndependenceUi? = null,
)

/** The way into "Live off your savings": its answer, and what that is based on. */
data class IndependenceUi(val headline: String, val note: String)

object InsightsStateBuilder {
    fun build(
        ledger: Ledger,
        budgets: List<Budget>,
        month: YearMonth,
        currency: String,
        today: LocalDate,
        hideAmounts: Boolean = false,
        independence: IndependenceInputs? = null,
    ): InsightsUiState {
        val all = ledger.categorized
        val currencies = Analytics.currencies(all).ifEmpty { listOf("RWF") }
        val chosen = currency.takeIf { it in currencies } ?: currencies.first()
        val current = YearMonth.from(today)
        val shownMonth = if (month.isAfter(current)) current else month
        val summary = Analytics.month(all, shownMonth, chosen, today)
        val budgetSummary = ledger.budgetMonth(shownMonth, chosen, today, summary)
        val statuses = budgets.filter { it.currency == chosen }.map { BudgetMath.status(it, budgetSummary) }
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
            paymentsSpentMinor = (summary.spentMinor - budgetSummary.spentMinor).coerceAtLeast(0),
            flows = Analytics.cashFlow(all, shownMonth, 6, chosen),
            recurring = recurring.sortedBy { it.nextDate },
            recurringMonthlyMinor = recurring.sumOf { it.monthlyMinor },
            loans = loanMonth(ledger, shownMonth, chosen),
            independence = independence?.takeIf { shownMonth == current && chosen == "RWF" }?.let(::independence),
        )
    }

    private fun independence(inputs: IndependenceInputs): IndependenceUi? {
        val start = inputs.start ?: return null
        val keeping = if (inputs.basis.keptPercent != null) "if you keep saving" else "if you saved"
        return IndependenceUi(IndependenceText.headline(start.years), "$keeping ${start.percent}% of what comes in")
    }

    private fun loanMonth(ledger: Ledger, month: YearMonth, currency: String): LoanMonthUi? {
        val steps = ledger.loans.accounts.filter { it.currency == currency }
            .flatMap { it.entries }
            .filter { YearMonth.from(it.at) == month }
        if (steps.isEmpty()) return null
        fun sum(step: LoanStep) = steps.filter { it.step == step }.sumOf { it.amountMinor }
        return LoanMonthUi(
            lentMinor = sum(LoanStep.LENT),
            paidYouBackMinor = sum(LoanStep.PAID_YOU_BACK),
            borrowedMinor = sum(LoanStep.BORROWED),
            youPaidBackMinor = sum(LoanStep.YOU_PAID_BACK),
            owedToYouNowMinor = ledger.loans.owedToYou(currency),
            youOweNowMinor = ledger.loans.youOwe(currency),
        )
    }
}

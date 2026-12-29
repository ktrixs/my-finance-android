package app.myfinance.ui.insights

import androidx.compose.runtime.Immutable
import app.myfinance.data.IndependenceInputs
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Categorized
import app.myfinance.insights.CategoryChange
import app.myfinance.insights.Comparison
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightWriter
import app.myfinance.insights.LoanStep
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import app.myfinance.insights.Rhythm
import app.myfinance.ui.independence.IndependenceText
import app.myfinance.ui.untold.UntoldText
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** Loans in the chosen month: kept out of spending and income, so shown on their own. */
data class LoanMonthUi(
    val lentMinor: Long,
    val paidYouBackMinor: Long,
    val borrowedMinor: Long,
    val youPaidBackMinor: Long,
    val owedToYouNowMinor: Long,
    val youOweNowMinor: Long,
)

/**
 * Why the month cost more or less than the one before by the same day. Each line has what it came to in both, so that the
 * difference can be worked out from what stands there; what is [shown] and the [rest] add up to both and so to [minor].
 */
@Immutable
data class DifferenceUi(
    /** What the month came to, */
    val nowMinor: Long,
    /** and the one before by the same day. */
    val beforeMinor: Long,
    /** "December so far", */
    val now: String,
    /** and "November by the 21st". */
    val before: String,
    /** "Dec" */
    val nowShort: String,
    /** and "Nov by the 21st", or "Nov" for all of it, for beside the two amounts of every line. */
    val beforeShort: String,
    /** The largest first. */
    val shown: List<CategoryChange>,
    /** Too many or too small to have a line each at first. */
    val rest: List<CategoryChange>,
) {
    val minor: Long get() = nowMinor - beforeMinor
    val restMinor: Long get() = rest.sumOf { it.minor }
    val restNowMinor: Long get() = rest.sumOf { it.nowMinor }
    val restBeforeMinor: Long get() = rest.sumOf { it.beforeMinor }
}

data class InsightsUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val month: YearMonth = YearMonth.now(),
    val currentMonth: YearMonth = YearMonth.now(),
    val currencies: List<String> = listOf("RWF"),
    val currency: String = "RWF",
    val summary: MonthSummary? = null,
    val comparison: Comparison? = null,
    val difference: DifferenceUi? = null,
    val insights: List<Insight> = emptyList(),
    val overallBudget: BudgetStatus? = null,
    /** Spending this month that went to payments to make: in the total, left out of the budget. */
    val paymentsSpentMinor: Long = 0,
    /** Every month there is anything of, the newest first. */
    val months: List<MonthFlow> = emptyList(),
    /** Money in and out for the six months ending with the chosen one. */
    val flows: List<MonthFlow> = emptyList(),
    /** Regular payments, shown for the current month. */
    val recurring: List<RecurringPayment> = emptyList(),
    val recurringMonthlyMinor: Long = 0,
    val loans: LoanMonthUi? = null,
    /** How long until your savings could pay for your life; shown with the current month, in RWF. */
    val independence: IndependenceUi? = null,
    /** None of this is yours yet. */
    val example: Boolean = false,
)

/** The way into "Live off your savings": its answer, and what that is based on. */
data class IndependenceUi(val headline: String, val note: String)

object InsightsStateBuilder {
    /** So many categories say why at first, */
    private const val REASONS = 5
    /** and none that is less than this part of the largest. */
    private const val SMALL = 50

    fun build(
        ledger: Ledger,
        budgets: List<Budget>,
        month: YearMonth,
        currency: String,
        today: LocalDate,
        independence: IndependenceInputs? = null,
    ): InsightsUiState {
        val currencies = Analytics.currencies(ledger.categorized).ifEmpty { listOf("RWF") }
        val chosen = currency.takeIf { it in currencies } ?: currencies.first()
        val all = ledger.countedIn(chosen)
        val current = YearMonth.from(today)
        val shownMonth = if (month.isAfter(current)) current else month
        val summary = Analytics.month(all, shownMonth, chosen, today, ledger.people)
        val budgetSummary = ledger.budgetMonth(shownMonth, chosen, today, summary)
        val statuses = (ledger.example?.budgets ?: budgets).filter { it.currency == chosen && it.countsIn(shownMonth) }.map { BudgetMath.status(it, budgetSummary) }
        val writer = InsightWriter { Money.format(it, chosen) }
        val comparison = writer.comparison(summary)
        val recurring = if (shownMonth == current) RecurringDetector.detect(all, today, chosen) else emptyList()
        return InsightsUiState(
            loading = false,
            today = today,
            month = shownMonth,
            currentMonth = current,
            currencies = currencies,
            currency = chosen,
            summary = summary,
            comparison = comparison,
            difference = if (comparison == null) null else difference(summary, today),
            insights = writer.write(summary, statuses) + listOfNotNull(
                if (chosen == "RWF") UntoldText.insight(ledger.untold(today), shownMonth, summary.spentMinor) else null,
            ),
            overallBudget = statuses.firstOrNull { it.budget.categoryKey == null },
            paymentsSpentMinor = (summary.spentMinor - budgetSummary.spentMinor).coerceAtLeast(0),
            months = months(all, current, chosen),
            flows = Analytics.cashFlow(all, shownMonth, 6, chosen),
            recurring = recurring.sortedBy { it.nextDate },
            recurringMonthlyMinor = recurring.sumOf { it.monthlyMinor },
            loans = loanMonth(ledger, shownMonth, chosen),
            independence = independence?.takeIf { shownMonth == current && chosen == "RWF" && ledger.example == null }?.let(::independence),
            example = ledger.example != null,
        )
    }

    /** What makes [summary] cost more or less than the month before, by the same day for the one that isn't over. */
    private fun difference(summary: MonthSummary, today: LocalDate): DifferenceUi? {
        val changes = summary.changes.ifEmpty { return null }
        // What cost the same is no reason: it comes last, and goes with everything else.
        val large = changes.takeWhile { it.minor != 0L && abs(it.minor) * SMALL >= abs(changes.first().minor) }.take(REASONS)
        // One line for a single other category had better have its name.
        val shown = if (changes.size == large.size + 1) changes else large
        val before = summary.month.minusMonths(1)
        val inPart = summary.isCurrent && today.dayOfMonth < before.lengthOfMonth()
        return DifferenceUi(
            nowMinor = summary.spentMinor,
            beforeMinor = summary.previousSpentSameDayMinor,
            now = monthName(summary.month) + if (summary.isCurrent) " so far" else "",
            before = monthName(before) + if (inPart) " by the ${Rhythm.ordinal(today.dayOfMonth)}" else "",
            nowShort = shortName(summary.month),
            // Each line says so too: its amount for the month before is one that no other page has.
            beforeShort = shortName(before) + if (inPart) " by the ${Rhythm.ordinal(today.dayOfMonth)}" else "",
            shown = shown,
            rest = changes.drop(shown.size),
        )
    }

    private fun shortName(month: YearMonth): String = month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

    /** From this month back to the first with anything in it. */
    private fun months(all: List<Categorized>, current: YearMonth, currency: String): List<MonthFlow> {
        val first = all.filter { it.txn.currency == currency }.minOfOrNull { YearMonth.from(it.txn.date) } ?: return emptyList()
        val count = ChronoUnit.MONTHS.between(first, current).toInt() + 1
        return Analytics.cashFlow(all, current, count, currency).asReversed()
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

package app.myfinance.ui.budgets

import app.myfinance.data.BinanceState
import app.myfinance.data.Ledger
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.insights.LeftToday
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.PlannedStatus
import app.myfinance.insights.SalaryPlanner
import app.myfinance.parser.Wallet
import app.myfinance.ui.home.LeftNow
import app.myfinance.ui.home.PlanSettings
import java.time.LocalDate
import java.time.YearMonth

/** A category without a budget yet, with what it usually costs; see [Analytics.usual]. */
data class BudgetCandidate(val category: Category, val usualMinor: Long?, val suggestedMinor: Long?, val spentMinor: Long)

data class BudgetsUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val summary: MonthSummary? = null,
    val overall: BudgetStatus? = null,
    /** What is left to spend today: the same figure as on Home. */
    val left: LeftToday? = null,
    /** What a usual month costs, without the payments to make. */
    val overallUsualMinor: Long? = null,
    val overallSuggestedMinor: Long? = null,
    val categories: List<BudgetStatus> = emptyList(),
    val candidates: List<BudgetCandidate> = emptyList(),
    val alertsOn: Boolean = true,
    /** The salary your plan uses, and the share it saves; null salary until you make a plan. */
    val salaryMinor: Long? = null,
    val savePercent: Int = SalaryPlanner.DEFAULT_SAVE_PERCENT,
    /** This month's payments to make (school fees, a loan), paid or not. */
    val payments: List<PlannedStatus> = emptyList(),
    /** Saved this month: money filed under Savings & crypto, less what came back out and what you spent from Binance. */
    val savedMinor: Long = 0,
    /** Some of this month was paid from Binance, which came off [savedMinor]. */
    val spentFromBinance: Boolean = false,
    /** None of this is yours yet, budgets included. */
    val example: Boolean = false,
)

object BudgetsStateBuilder {
    private const val CURRENCY = "RWF"

    fun build(
        ledger: Ledger,
        budgets: List<Budget>,
        alertsOn: Boolean,
        today: LocalDate,
        plan: PlanSettings = PlanSettings(),
        /** With [binance], what the money until payday goes by. */
        summaries: List<WalletSummary> = emptyList(),
        binance: BinanceState? = null,
    ): BudgetsUiState {
        val example = ledger.example ?: return of(ledger, budgets, alertsOn, today, plan, summaries, binance)
        return of(ledger, example.budgets, alertsOn, today, PlanSettings(), example.accounts(summaries), binance).copy(example = true)
    }

    /**
     * What a budget for one category, or with a null key for everything, starts from: a usual one of the last three full
     * months, without what paid a payment to make then, since the plan sets that aside.
     */
    fun usual(ledger: Ledger, categoryKey: String?, current: YearMonth): Long? =
        Analytics.usual(Analytics.monthsBefore(ledger.everyday, categoryKey, current, 3, CURRENCY))

    private fun of(
        ledger: Ledger,
        budgets: List<Budget>,
        alertsOn: Boolean,
        today: LocalDate,
        plan: PlanSettings,
        summaries: List<WalletSummary>,
        binance: BinanceState?,
    ): BudgetsUiState {
        // Payments to make are set aside by the plan, so budgets leave them out.
        val all = ledger.budgetable
        val month = YearMonth.from(today)
        val summary = Analytics.month(all, month, CURRENCY, today)
        val statuses = budgets.filter { it.currency == CURRENCY }.map { BudgetMath.status(it, summary) }
        val overall = statuses.firstOrNull { it.budget.categoryKey == null }
        val withBudget = statuses.mapNotNull { it.budget.categoryKey }.toSet()
        val spentBy = summary.categories.associate { it.category.key to it.amountMinor }
        // What is filed under a category that pays something every month is all set aside, so a budget there would never count anything.
        val candidates = Categories.of(CategoryType.SPENDING)
            .filter { it.key !in withBudget && it !in ledger.planned.monthlyCategories }
            .map { category ->
                val usual = usual(ledger, category.key, month)
                BudgetCandidate(category, usual, BudgetMath.suggestFor(category, usual), spentBy[category.key] ?: 0L)
            }
            .sortedWith(compareByDescending<BudgetCandidate> { maxOf(it.usualMinor ?: 0L, it.spentMinor) }.thenBy { it.category.name })
        val overallUsual = usual(ledger, null, month)
        return BudgetsUiState(
            loading = false,
            today = today,
            summary = summary,
            overall = overall,
            left = LeftNow.of(summaries, ledger, overall, plan, today, binance),
            overallUsualMinor = overallUsual,
            overallSuggestedMinor = BudgetMath.suggest(overallUsual),
            // Closest to running out first.
            categories = statuses.filter { it.budget.categoryKey != null }.sortedByDescending { it.used },
            candidates = candidates,
            alertsOn = alertsOn,
            salaryMinor = plan.salaryMinor,
            savePercent = plan.savePercent,
            payments = ledger.planned.forMonth(month),
            savedMinor = Analytics.savedIn(ledger.inRwf, month, CURRENCY),
            spentFromBinance = ledger.inRwf.any { it.txn.wallet == Wallet.BINANCE && it.category.type == CategoryType.SPENDING && it.txn.isIn(month) },
        )
    }
}

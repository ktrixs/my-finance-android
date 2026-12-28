package app.myfinance.ui.home

import app.myfinance.data.BinanceState
import app.myfinance.data.Ledger
import app.myfinance.data.MoneyTotal
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Categorized
import app.myfinance.insights.LeftToday
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.PlannedBook
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SafeToSpendCalculator
import app.myfinance.insights.SalaryPlanner
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.YearMonth

/** What is left to spend today, as every page, the widget and a payment you are about to make have it. */
object LeftNow {
    private const val CURRENCY = "RWF"

    /**
     * [budget] is the one for the whole month, and [regular] what comes back in all of the ledger, for who has them
     * already. Null until MoMo or I&M states a balance or there is a budget.
     */
    fun of(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        budget: BudgetStatus?,
        plan: PlanSettings,
        today: LocalDate,
        binance: BinanceState?,
        regular: List<RecurringPayment> = regular(ledger.inRwf, today),
    ): LeftToday? {
        val safe = safe(summaries, ledger, plan, today, binance, ledger.inRwf, ledger.planned, regular(ledger.categorized, today), gone = 0)
        return LeftToday.of(ledger.inRwf, ledger.planned, regular, safe, budget, today, CURRENCY)
    }

    /** What it becomes once [draft] is paid. A payment that was set aside already, or a bill, isn't taken off twice. */
    fun after(
        draft: Categorized,
        summaries: List<WalletSummary>,
        ledger: Ledger,
        budgets: List<Budget>,
        plan: PlanSettings,
        today: LocalDate,
        binance: BinanceState?,
    ): LeftToday? {
        val all = ledger.inRwf + draft
        val planned = PlannedPayments.match(ledger.planned.payments, all)
        val safe = safe(
            summaries, ledger, plan, today, binance, all, planned, regular(ledger.categorized + draft, today),
            gone = draft.txn.amountMinor + draft.txn.feeMinor,
        )
        val budget = monthly(budgets) { Analytics.month(all.filter { it.txn.id !in planned.links }, YearMonth.from(today), CURRENCY, today) }
        return LeftToday.of(all, planned, regular(all, today), safe, budget, today, CURRENCY)
    }

    /** The one of [budgets] that is for the whole month, and how it stands. */
    fun monthly(budgets: List<Budget>, ledger: Ledger, today: LocalDate): BudgetStatus? =
        monthly(budgets) { ledger.budgetMonth(YearMonth.from(today), CURRENCY, today) }

    private fun monthly(budgets: List<Budget>, month: () -> MonthSummary): BudgetStatus? =
        budgets.firstOrNull { it.categoryKey == null && it.currency == CURRENCY }?.let { BudgetMath.status(it, month()) }

    private fun regular(all: List<Categorized>, today: LocalDate) = RecurringDetector.detect(all, today, CURRENCY)

    /**
     * Null until MoMo or I&M states a balance. The money to spend is on MoMo and I&M, so only the regular payments of
     * those two are set aside; what you pay from Binance still counts for your payments to make and what you saved.
     */
    private fun safe(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        plan: PlanSettings,
        today: LocalDate,
        binance: BinanceState?,
        all: List<Categorized>,
        planned: PlannedBook,
        recurring: List<RecurringPayment>,
        gone: Long,
    ): SafeToSpend? {
        // Spendable money is MoMo and I&M less what the overdraft owes; Binance and MoKash are savings.
        val accounts = MoneyTotal.stated(summaries, MoneyTotal.SPENDABLE).ifEmpty { return null }
        val total = MoneyTotal.of(summaries, ledger.overdraft, binance)
        val salary = SalaryPlanner.findSalary(ledger.categorized, today, CURRENCY)
        return SafeToSpendCalculator.compute(
            availableMinor = accounts.sumOf { it.balanceMinor!! } - total.owedMinor - gone,
            all = all,
            planned = planned,
            recurring = recurring,
            salary = salary,
            monthlySaveMinor = plan.salaryMinor?.let { SalaryPlanner.saving(it, plan.savePercent) } ?: 0L,
            today = today,
            currency = CURRENCY,
            nextPayday = plan.payday(salary, today),
            onBinanceMinor = total.shares.firstOrNull { it.type == Wallet.BINANCE }?.rwfMinor ?: 0,
        )
    }
}

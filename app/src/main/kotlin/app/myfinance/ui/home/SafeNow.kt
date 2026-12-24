package app.myfinance.ui.home

import app.myfinance.data.Ledger
import app.myfinance.data.MoneyTotal
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Categorized
import app.myfinance.insights.PlannedBook
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SafeToSpendCalculator
import app.myfinance.insights.SalaryPlanner
import java.time.LocalDate

/** Safe to spend, as every screen shows it: worked out from what MoMo and I&M last stated. */
object SafeNow {
    private const val CURRENCY = "RWF"

    /** Null until MoMo or I&M states a balance. */
    fun of(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        plan: PlanSettings,
        today: LocalDate,
        recurring: List<RecurringPayment> = RecurringDetector.detect(ledger.categorized, today, CURRENCY),
    ): SafeToSpend? = compute(summaries, ledger, plan, today, ledger.categorized, ledger.planned, recurring, gone = 0)

    /** What it becomes once [draft] is paid. A payment that was set aside already, or a bill, isn't taken off twice. */
    fun after(draft: Categorized, summaries: List<WalletSummary>, ledger: Ledger, plan: PlanSettings, today: LocalDate): SafeToSpend? {
        val all = ledger.categorized + draft
        val planned = PlannedPayments.match(ledger.planned.payments, all)
        return compute(
            summaries, ledger, plan, today, all, planned, RecurringDetector.detect(all, today, CURRENCY),
            gone = draft.txn.amountMinor + draft.txn.feeMinor,
        )
    }

    private fun compute(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        plan: PlanSettings,
        today: LocalDate,
        all: List<Categorized>,
        planned: PlannedBook,
        recurring: List<RecurringPayment>,
        gone: Long,
    ): SafeToSpend? {
        // Spendable money is MoMo and I&M less what the overdraft owes; Binance and MoKash are savings.
        val accounts = MoneyTotal.stated(summaries, MoneyTotal.SPENDABLE).ifEmpty { return null }
        val salary = SalaryPlanner.findSalary(all, today, CURRENCY)
        return SafeToSpendCalculator.compute(
            availableMinor = accounts.sumOf { it.balanceMinor!! } - MoneyTotal.of(summaries, ledger.overdraft, binance = null).owedMinor - gone,
            all = all,
            planned = planned,
            recurring = recurring,
            salary = salary,
            monthlySaveMinor = plan.salaryMinor?.let { SalaryPlanner.saving(it, plan.savePercent) } ?: 0L,
            today = today,
            currency = CURRENCY,
            nextPayday = plan.payday(salary, today),
        )
    }
}

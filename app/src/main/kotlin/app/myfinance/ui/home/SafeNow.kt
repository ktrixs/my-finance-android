package app.myfinance.ui.home

import app.myfinance.data.BinanceState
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
import app.myfinance.parser.Wallet
import java.time.LocalDate

/** Safe to spend, as every screen shows it: worked out from what MoMo and I&M last stated. */
object SafeNow {
    private const val CURRENCY = "RWF"

    /**
     * Null until MoMo or I&M states a balance. The money to spend is on MoMo and I&M, so only the regular payments of
     * those two are set aside; what you pay from Binance still counts for your payments to make and what you saved.
     */
    fun of(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        plan: PlanSettings,
        today: LocalDate,
        binance: BinanceState?,
    ): SafeToSpend? = compute(summaries, ledger, plan, today, binance, ledger.inRwf, ledger.planned, regular(ledger.categorized, today), gone = 0)

    /** What it becomes once [draft] is paid. A payment that was set aside already, or a bill, isn't taken off twice. */
    fun after(
        draft: Categorized,
        summaries: List<WalletSummary>,
        ledger: Ledger,
        plan: PlanSettings,
        today: LocalDate,
        binance: BinanceState?,
    ): SafeToSpend? {
        val all = ledger.inRwf + draft
        val planned = PlannedPayments.match(ledger.planned.payments, all)
        return compute(
            summaries, ledger, plan, today, binance, all, planned, regular(ledger.categorized + draft, today),
            gone = draft.txn.amountMinor + draft.txn.feeMinor,
        )
    }

    private fun regular(all: List<Categorized>, today: LocalDate) = RecurringDetector.detect(all, today, CURRENCY)

    private fun compute(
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

package app.myfinance.ui

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceState
import app.myfinance.data.BinanceStateBuilder
import app.myfinance.data.Ledger
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.home.PlanSettings
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every figure on every page can be added up from what is on that page, and is the same as on every other page. */
class PagesAddUpTest {
    private val data = SampleData
    private val plan = PlanSettings(salaryMinor = 865_000, savePercent = 20)

    private fun check(
        ledger: Ledger,
        summaries: List<WalletSummary> = data.summaries,
        budgets: List<Budget> = data.budgets,
        plan: PlanSettings = PlanSettings(),
        today: LocalDate = data.today,
        binance: BinanceState = BinanceStateBuilder.build(ledger, data.binanceChecks, null, null, today, shown = true),
    ) = assertEquals("", PagesAddUp(ledger, summaries, budgets, today, plan, binance).disagreements().joinToString("\n"))

    @Test
    fun `the half year of the pictures`() = check(data.ledger)

    @Test
    fun `with payments to make and a plan`() = check(data.plannedLedger, plan = plan)

    @Test
    fun `with school fees paid by card, before and after each answer`() {
        val education = Categories.EDUCATION.key
        for (ledger in listOf(data.feesByCardLedger(), data.feesByCardLedger(cardWas = education), data.feesByCardLedger(education, education))) check(ledger, plan = plan)
    }

    @Test
    fun `with betting, which runs both ways`() = check(data.bettingLedger)

    @Test
    fun `with money that came back`() = check(data.backLedger)

    @Test
    fun `with money that moved on I&M without an alert, before and after it is counted`() {
        for (ledger in listOf(data.untoldLedger(), data.untoldLedger(data.countedByYou))) {
            assertTrue("something no alert told of", ledger.untold(data.today).isNotEmpty())
            check(ledger, data.summariesOf(ledger.rows.map { it.entity }))
        }
    }

    @Test
    fun `with Binance typed in, and connected with its card`() {
        check(data.binanceLedger, plan = plan, binance = data.binanceState)
        check(data.cardLedger(), plan = plan, binance = data.cardState())
    }

    @Test
    fun `with all of it, whatever budgets there are`() {
        val everything = data.everythingLedger
        // The data has to hold what this is about: without it nothing is checked.
        val rwf = everything.inRwf
        assertTrue("money that came back", rwf.count { it.back.isNotEmpty() && it.countsMinor > 0 } >= 2 && rwf.count { it.back.isNotEmpty() && it.countsMinor == 0L } >= 6)
        assertTrue("a payment to make", everything.rows.any { it.planned != null })
        assertTrue("a month ahead at betting", Analytics.month(rwf, YearMonth.of(2026, 11), "RWF", data.today).incomeCategories.any { it.category == Categories.BETTING })
        assertTrue("a loan", everything.loans.accounts.isNotEmpty())
        val since = YearMonth.of(2026, 11)
        for (budgets in listOf(data.budgets, emptyList(), data.budgets.map { it.copy(since = since) }, listOf(Budget(Categories.CARD_PAYMENTS.key, 40_000, since = since), Budget(Categories.BETTING.key, 20_000)))) {
            check(everything, budgets = budgets, plan = plan, binance = data.cardState(everything))
        }
    }

    @Test
    fun `before anything has come in, and in the example until then`() {
        check(SampleData.Newcomer.ledger, SampleData.Newcomer.summaries, emptyList())
        val example = SampleData.FirstDay.ledger
        check(example, example.example!!.accounts(SampleData.Newcomer.summaries), example.example!!.budgets)
    }

    @Test
    fun `on the first and on the last day of a month`() {
        for (day in listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 30))) {
            val until = day.plusDays(1).atStartOfDay().toInstant(data.offset).toEpochMilli()
            val known = data.everythingLedger.rows.map { it.entity }.filter { it.occurredAt < until }
            check(AnalyticsRepository.build(known, data.wallets, data.rules, settings = data.settings, planned = data.plannedPayments), data.summariesOf(known), today = day)
        }
    }
}

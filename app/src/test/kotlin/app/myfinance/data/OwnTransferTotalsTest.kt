package app.myfinance.data

import app.myfinance.data.backup.CsvExport
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.parser.TxKind
import app.myfinance.reminders.ReminderText
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.TxText
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.sort.SortStateBuilder
import app.myfinance.widget.WidgetContent
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Moving 50,000 from I&M to your own MoMo changes no figure on any screen, whether the app knew it was yours
 * when it saved the alert or only tells now, from the name or from the money reaching MoMo. Made-up data.
 */
class OwnTransferTotalsTest {
    private val data = SampleData
    private val today: LocalDate = data.today
    private val december = YearMonth.from(today)

    /** As the app saved it when it knew the name, and the three ways it can have saved one it didn't know. */
    private val known = data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("SAMPLE OWNER", TxKind.INTERNAL_TRANSFER))
    private val savedAsSpending = mapOf(
        "the name with a reason after it" to data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("SAMPLE OWNER MOMO TOP UP")),
        "another name" to data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("MY PHONE")),
        "no details at all" to data.ledgerWithToday(data.arrivedOnMomo, data.leftBank(null)),
    )

    private fun home(ledger: Ledger) = HomeStateBuilder.build(
        data.summaries, ledger, data.budgets, 0, today, zone = data.offset, bank = BankLink.NONE, binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    private fun activity(ledger: Ledger, flow: FlowFilter = FlowFilter.ALL) =
        ActivityStateBuilder.build(ledger, data.wallets, "", WalletFilter.ALL, flow, today)

    /** Every figure the app shows, by the screen that shows it. */
    private fun figures(ledger: Ledger): Map<String, Any?> = mapOf(
        "Home" to home(ledger),
        "widget" to WidgetContent.from(home(ledger), hideAmounts = false, now = today.atTime(22, 0)),
        "Activity" to activity(ledger),
        "Activity, money out" to activity(ledger, FlowFilter.OUT),
        "Activity, between accounts" to activity(ledger, FlowFilter.MOVES),
        "Insights" to InsightsStateBuilder.build(ledger, data.budgets, december, "RWF", today),
        "Sent to people" to CategoryStateBuilder.build(ledger, data.budgets, Categories.SENT_PEOPLE.key, december, "RWF", today),
        "Budgets" to BudgetsStateBuilder.build(ledger, data.budgets, true, today, PlanSettings(salaryMinor = 865_000), data.summaries, data.binanceState),
        "plan" to PlanStateBuilder.build(PlanBasis.from(ledger, today), "865000", 20, true),
        "live off your savings" to IndependenceInputs.from(ledger, data.summaries, data.binanceState, IndependenceSettings(salaryMinor = 865_000, planPercent = 20), today),
        "Sort your spending" to SortStateBuilder.build(ledger, today),
        "loans" to ledger.loans.accounts,
        "month in review" to ReminderText.monthReview(ledger.categorized, today.plusMonths(1).withDayOfMonth(1)),
    )

    @Test
    fun `the day costs what was spent, without what moved to your own MoMo`() {
        for ((how, ledger) in savedAsSpending + ("known when saved" to known)) {
            val state = activity(ledger)
            assertEquals(how, 43_000L, state.days.first().spentMinor)
            assertEquals(how, today, state.days.first().date)
            assertEquals(how, listOf("From your I&M", "To your MoMo"), state.days.first().items.filter { !it.counts }.map { it.title }.sorted())
        }
        val without = data.ledgerWithToday()
        val spent = Analytics.month(without.categorized, december, "RWF", today).spentMinor
        savedAsSpending.forEach { (how, ledger) -> assertEquals(how, spent, Analytics.month(ledger.categorized, december, "RWF", today).spentMinor) }
    }

    @Test
    fun `every screen shows the same as if the app had known from the start`() {
        val expected = figures(known)
        for ((how, ledger) in savedAsSpending) {
            figures(ledger).forEach { (screen, state) -> assertEquals("$screen, saved with $how", expected[screen], state) }
        }
    }

    @Test
    fun `the payment's page and the export say it moved between your accounts`() {
        for ((how, ledger) in savedAsSpending) {
            val row = ledger.rows.single { it.id == data.leftBank(null).id }
            assertEquals(how, CategorySource.AUTO, row.categorized.source)
            assertEquals(how, "Between your accounts", TxText.kind(row))
            val cells = CsvExport.cells(row)
            assertTrue(how, "To your MoMo" in cells && "Between my accounts" in cells && "Between your accounts" in cells)
        }
    }

    @Test
    fun `a payment you file under an income category comes off what came in, as it does in Insights`() {
        fun income(ledger: Ledger) = Analytics.month(ledger.categorized, december, "RWF", today).incomeMinor
        val back = data.leftBank("DIANE UMUTONI").copy(id = 200_009, dedupKey = "sample:200009", categoryKey = Categories.OTHER_INCOME.key)
        val ledger = data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("SAMPLE OWNER MOMO TOP UP"), back)
        assertEquals(income(known) - 50_000, income(ledger))
        assertEquals(activity(known).inMinor - 50_000, activity(ledger).inMinor)
    }

    @Test
    fun `a friend's 50,000 the same day is still spending`() {
        val friend = data.leftBank("DIANE UMUTONI").copy(id = 200_008, dedupKey = "sample:200008")
        val state = activity(data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("SAMPLE OWNER MOMO TOP UP"), friend))
        assertEquals(93_000L, state.days.first().spentMinor)
    }
}

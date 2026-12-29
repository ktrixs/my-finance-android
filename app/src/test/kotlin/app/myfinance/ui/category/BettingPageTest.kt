package app.myfinance.ui.category

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.insights.Analytics
import app.myfinance.insights.BettingTotal
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.parser.Direction
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.TxText
import app.myfinance.ui.components.pickerSections
import app.myfinance.ui.insights.InsightsActions
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Betting runs both ways: its page, the month's figures around it and the words on a payment, on the made-up half year. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2400dp-mdpi", application = Application::class)
class BettingPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val november = YearMonth.of(2026, 11)
    private val december = YearMonth.of(2026, 12)

    private fun state(month: YearMonth, ledger: Ledger = data.bettingLedger) =
        CategoryStateBuilder.build(ledger, emptyList(), Categories.BETTING.key, month, "RWF", data.today)

    private fun row(month: Int, day: Int, hour: Int): LedgerRow = data.bettingLedger.rows.single {
        it.categorized.category == Categories.BETTING && it.categorized.txn.at.run { monthValue == month && dayOfMonth == day && this.hour == hour }
    }

    private fun show(month: YearMonth) = compose.setContent { MyFinanceTheme { CategoryContent(state(month)) } }

    private fun shown(text: String) = compose.onNodeWithText(text, substring = true).assertIsDisplayed()

    @Test
    fun `the page has what went in and what came back, for the month, the months before it and all of them`() {
        val betting = state(december).betting!!
        assertEquals(BettingTotal(putInMinor = 30_000, cameBackMinor = 9_500, payments = 3, payouts = 2), betting.month)
        assertEquals(-43_000L, betting.monthBefore.costMinor)
        assertEquals(
            listOf(0L to 12_000L, 5_000L to 20_000L, 0L to 15_000L, 18_000L to 30_000L, 68_000L to 25_000L, 9_500L to 30_000L),
            betting.flows.map { it.incomeMinor to it.spentMinor },
        )
        assertEquals(BettingTotal(putInMinor = 132_000, cameBackMinor = 100_500, payments = 12, payouts = 6), betting.ever)
        assertEquals(LocalDate.of(2026, 7, 4), betting.since)
    }

    @Test
    fun `a month that cost something says what, and how the one before it ended`() {
        show(december)
        shown("Cost you this month")
        shown("3 payments, 2 payouts. November ended 43,000\u00A0RWF ahead.")
        shown("Since 4 Jul 2026")
        shown("Put in, 12 payments")
        shown("Came back, 6 payouts")
        compose.onNodeWithText("Cost you").assertIsDisplayed()
        // The one of the two companies that paid back more than it got is ahead by itself.
        shown("Company by company")
        shown("2 payments · 2,000\u00A0RWF back")
        shown("+1,500")
        // A limit is yours to set, without a word on how much would be right.
        shown("Get a warning before you spend too much here.")
    }

    @Test
    fun `a month you came out ahead says so, and so does the next month's page`() {
        show(november)
        shown("Ahead in November 2026")
        shown("2 payments, 2 payouts. October cost you 12,000\u00A0RWF.")
    }

    @Test
    fun `without any betting the page is that of any other category`() {
        assertNull(state(december, data.ledger).betting)
        assertNull(CategoryStateBuilder.build(data.bettingLedger, emptyList(), "groceries", december, "RWF", data.today).betting)
        compose.setContent { MyFinanceTheme { CategoryContent(state(december, data.ledger)) } }
        shown("Nothing went to Betting this month.")
    }

    @Test
    fun `a month ahead is income, and leaves the rest of the month's spending as it was`() {
        fun month(ledger: Ledger, month: YearMonth) = Analytics.month(ledger.inRwf, month, "RWF", data.today)
        val with = month(data.bettingLedger, november)
        val without = month(data.ledger, november)
        assertEquals(without.spentMinor, with.spentMinor)
        assertEquals(without.incomeMinor + 43_000, with.incomeMinor)
        assertEquals(month(data.ledger, december).spentMinor + 20_500, month(data.bettingLedger, december).spentMinor)
        assertEquals(month(data.ledger, december).incomeMinor, month(data.bettingLedger, december).incomeMinor)
    }

    @Test
    fun `winnings on Insights open the page`() {
        val opened = mutableListOf<Pair<String, YearMonth>>()
        val insights = InsightsStateBuilder.build(data.bettingLedger, emptyList(), november, "RWF", data.today)
        compose.setContent { MyFinanceTheme { InsightsContent(insights, InsightsActions(onOpenCategory = { key, month, _ -> opened += key to month })) } }
        for (line in listOf("Where money came from", "Betting")) {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(line))
            compose.onNodeWithText(line).performClick()
        }
        assertEquals(listOf(Categories.BETTING.key to november), opened)
    }

    @Test
    fun `every payment says how it counts`() {
        assertNull("a bet is spending like any other", TxText.betting(row(12, 5, 15)))
        assertEquals("Spending", TxText.kind(row(12, 5, 15)))
        assertEquals("It comes off what you had put into betting that month, so it isn't income.", TxText.betting(row(12, 13, 9)))
        assertEquals("Back from betting", TxText.kind(row(12, 13, 9)))
        assertEquals(
            "15,000 RWF of it comes off what you had put into betting that month. The other 45,000 RWF is on top, so it counts as income.",
            TxText.betting(row(11, 8, 11)),
        )
        assertEquals("You were ahead in betting this month, so it came out of your winnings and isn't spending.", TxText.betting(row(11, 21, 12)))
        assertEquals("You had already got back all you put into betting that month, so it counts as income.", TxText.betting(row(11, 22, 8)))
        assertNull(TxText.betting(data.ledger.rows.first { it.categorized.category == Categories.GROCERIES }))
    }

    @Test
    fun `money that came in can be picked as betting`() {
        assertEquals(listOf(Categories.BETTING), pickerSections(Direction.CREDIT).single { it.first == "Back from betting" }.second)
        assertEquals(listOf("Spending"), pickerSections(Direction.DEBIT).filter { Categories.BETTING in it.second }.map { it.first })
        assertEquals(CategorySource.AUTO, row(12, 13, 9).categorized.source)
    }
}

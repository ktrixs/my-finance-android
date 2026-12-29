package app.myfinance.ui.category

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.myfinance.data.Ledger
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shops and people on a category's page, on the made-up half year. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h3200dp-mdpi", application = Application::class)
class CategoryPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val transport = CategoryStateBuilder.build(data.ledger, emptyList(), Categories.TRANSPORT.key, YearMonth.of(2026, 12), "RWF", data.today)

    @Test
    fun `the five that cost the most are there, the others one tap away, and each opens its own page`() {
        val opened = mutableListOf<String>()
        compose.setContent { MyFinanceTheme { CategoryContent(transport, onOpenPayee = { opened += it }) } }
        val names = transport.places.map { it.name }
        assertTrue("made for more than five, not ${names.size}", names.size > 5)
        // A payment further down can have the name as well: what is counted is how often each one stands on the page.
        fun onPage(name: String) = compose.onAllNodesWithText(name).fetchSemanticsNodes().size
        val before = names.map(::onPage)
        compose.onNodeWithText("All ${names.size}").assertIsDisplayed().performClick()
        assertEquals("only those that weren't there come", before.mapIndexed { i, n -> if (i < 5) n else n + 1 }, names.map(::onPage))
        compose.onNodeWithText("All ${names.size}").assertDoesNotExist()
        compose.onAllNodesWithText(names[5])[0].performClick()
        assertEquals(listOf(transport.places[5].matchKey), opened)
    }

    private fun show(ledger: Ledger, category: Category, month: YearMonth) {
        compose.setContent { MyFinanceTheme { CategoryContent(CategoryStateBuilder.build(ledger, emptyList(), category.key, month, "RWF", data.today)) } }
    }

    @Test
    fun `a month that is over says how far it is from the one before, with what that one came to`() {
        show(data.backLedger, Categories.CARD_PAYMENTS, YearMonth.of(2026, 11))
        // With the figure over it, this difference and the month before, each can be worked out from the other two.
        compose.onNodeWithText("2 payments\u00A0· 164,000\u00A0RWF less than October's 200,000\u00A0RWF").assertIsDisplayed()
    }

    @Test
    fun `it has the two amounts of its line in Insights, whichever month`() {
        for (month in listOf(11, 10, 8).map { YearMonth.of(2026, it) }) {
            val reason = InsightsStateBuilder.build(data.backLedger, emptyList(), month, "RWF", data.today).difference!!
                .let { it.shown + it.rest }.first { it.category == Categories.CARD_PAYMENTS }
            val page = CategoryStateBuilder.build(data.backLedger, emptyList(), Categories.CARD_PAYMENTS.key, month, "RWF", data.today)
            assertEquals("$month", reason.nowMinor to reason.beforeMinor, page.totalMinor to page.previousMinor)
            assertEquals("$month", reason.beforeMinor, page.previousByThenMinor)
        }
    }

    @Test
    fun `a month that isn't over is told what the one before had come to by the same day, and in the end`() {
        // Insights holds December by the 21st against November by the 21st: its amount for November is on this page too.
        val reason = InsightsStateBuilder.build(data.ledger, emptyList(), YearMonth.of(2026, 12), "RWF", data.today).difference!!
            .let { it.shown + it.rest }.first { it.category == Categories.GROCERIES }
        assertEquals(120_100L to 81_600L, reason.nowMinor to reason.beforeMinor)
        show(data.ledger, Categories.GROCERIES, YearMonth.of(2026, 12))
        compose.onNodeWithText("6 payments\u00A0· November: 81,600\u00A0RWF by the 21st, 116,800\u00A0RWF in all").assertIsDisplayed()
    }

    @Test
    fun `where the month before had all of it by the same day, it is said once`() {
        show(data.ledger, Categories.OTHER, YearMonth.of(2026, 12))
        compose.onNodeWithText("4 payments\u00A0· 22,000\u00A0RWF in all of November").assertIsDisplayed()
    }
}

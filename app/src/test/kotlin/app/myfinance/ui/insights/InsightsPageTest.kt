package app.myfinance.ui.insights

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.myfinance.data.Ledger
import app.myfinance.insights.Categories
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the lines of the Insights page lead, and what unfolds under them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-420dpi", application = Application::class)
class InsightsPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val december = YearMonth.of(2026, 12)
    private val heard = mutableListOf<Any>()

    private fun state(ledger: Ledger = data.ledger, currency: String = "RWF", month: YearMonth = december) =
        InsightsStateBuilder.build(ledger, data.budgets, month, currency, data.today)

    private fun show(state: InsightsUiState) = state.also {
        compose.setContent {
            MyFinanceTheme {
                InsightsContent(
                    state,
                    InsightsActions(
                        onMonth = { heard += it },
                        onCurrency = { heard += it },
                        onOpenCategory = { key, month, _ -> heard += key to month },
                        onOpenPayee = { key, _, _ -> heard += key },
                        onOpenLoans = { heard += "loans" },
                    ),
                )
            }
        }
    }

    /** The first line that says [text], brought on screen. */
    private fun line(text: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        return compose.onAllNodes(hasText(text) and hasClickAction()).onFirst()
    }

    private fun missing(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    @Test
    fun `a reason opens its category in that month`() {
        val reason = show(state()).difference!!.shown.first().category
        line(reason.name).performClick()
        assertEquals(listOf(reason.key to december), heard)
    }

    @Test
    fun `everything else unfolds under its line, and folds again`() {
        val difference = show(state()).difference!!
        val (shown, rest) = listOf(difference.shown, difference.rest).map { changes -> changes.map { it.category.name } }
        assertTrue("$rest", rest.size > 1)
        assertEquals(shown + "Everything else", reasons())
        line("Everything else").performClick()
        assertEquals(shown + "Everything else" + rest, reasons())
        line("Everything else").performClick()
        assertEquals(shown + "Everything else", reasons())
    }

    /** What the lines are called that say how much more or less something cost. */
    private fun reasons(): List<String> = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        .map { node -> node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }
        .filter { said -> said.any { it.first() in "+−" } }
        .map { it.first() }

    @Test
    fun `what is looked at once a month opens under its line, and closes again`() {
        show(state())
        val said = "What MoMo, the bank and Binance kept."
        val fees = hasText("Fees & charges") and hasStateDescription("Closed")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(fees)
        missing(said)
        compose.onNode(fees).performClick()
        compose.onNode(fees).assertDoesNotExist()
        compose.onNodeWithText(said).assertIsDisplayed()
        compose.onNodeWithText("See each of them").performClick()
        assertEquals(listOf(Categories.FEES.key to december), heard)
        compose.onNode(hasText("Fees & charges") and hasStateDescription("Open")).performClick()
        compose.onNode(fees).assertExists()
        missing(said)
    }

    @Test
    fun `the page moves along with what opens, so that all of it is seen`() {
        val last = show(state(data.bettingLedger, month = YearMonth.of(2026, 11))).summary!!.incomeCategories.last().category.name
        // At the bottom of the screen, so that there is no room under it.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Where money came from"))
        line("Where money came from").performClick()
        compose.onNodeWithText(last).assertIsDisplayed()
    }

    @Test
    fun `every category can be listed under the map`() {
        val categories = show(state()).summary!!.categories
        line("All ${categories.size}").performClick()
        val smallest = categories.last().category
        line(smallest.name).performClick()
        assertEquals(listOf(smallest.key to december), heard)
    }

    @Test
    fun `the name of the month lists the others, to go to one`() {
        show(state())
        compose.onNodeWithText("December").performClick()
        compose.onNodeWithText("Go to a month").assertIsDisplayed()
        compose.onNode(hasText("December") and isSelected()).assertExists()
        compose.onNodeWithText("October").performClick()
        assertEquals(listOf(YearMonth.of(2026, 10)), heard)
        missing("Go to a month")
    }

    @Test
    fun `what was paid from Binance leads to the month in USDT, and that one back`() {
        show(state(data.cardLedger(feesWere = 1)))
        missing("USDT")
        line("Paid from Binance").performClick()
        compose.onNodeWithText("See the month in USDT").performClick()
        assertEquals(listOf("USDT"), heard)
    }

    @Test
    fun `the month in USDT leads back to all of it`() {
        show(state(data.cardLedger(feesWere = 1), currency = "USDT"))
        compose.onNodeWithText("RWF").performClick()
        assertEquals(listOf("RWF"), heard)
    }

    @Test
    fun `a month with nothing before it has no difference to explain`() {
        show(state(month = YearMonth.of(2026, 7)))
        missing("What made the difference")
        compose.onNodeWithText("Where it went").assertExists()
    }
}

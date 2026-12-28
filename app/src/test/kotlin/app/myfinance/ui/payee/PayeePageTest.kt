package app.myfinance.ui.payee

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a tap does on the page of a shop or a person, on the made-up half year. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2400dp-mdpi", application = Application::class)
class PayeePageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val done = mutableListOf<String>()
    private var picked by mutableStateOf<YearMonth?>(null)

    private val actions = PayeeActions(
        onOpenTransaction = { done += "opens $it" },
        onPayAgain = { done += "pays again like $it" },
        onPayBack = { done += "pays back $it" },
        onMonth = { picked = it },
        onFile = { done += "files under ${it.name}" },
        onUndoSettlement = { done += "takes back $it" },
    )

    private fun state(payee: String, ledger: Ledger = data.ledger) = PayeeStateBuilder.build(ledger, payee, data.today, picked = picked)

    private fun show(payee: String, ledger: Ledger = data.ledger) =
        compose.setContent { MyFinanceTheme { PayeeContent(state(payee, ledger), actions) } }

    private fun shown(text: String) = compose.onNodeWithText(text, substring = true).assertIsDisplayed()

    private fun inDialog(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    private val bars get() = compose.onNode(hasContentDescription("Jul: ", substring = true))

    @Test
    fun `a tap on a month's bar shows what that month came to`() {
        show("n:HILLVIEW MARKET")
        shown("In December so far")
        shown("every Saturday. Usually about")
        val october = state("n:HILLVIEW MARKET").months[3]
        assertEquals(YearMonth.of(2026, 10), october.first)
        bars.performTouchInput { click(Offset(width * 3.5f / 6, centerY)) }
        shown("In October")
        compose.onNodeWithText("In December so far").assertDoesNotExist()
        compose.onNodeWithContentDescription(Money.format(october.second, "RWF")).assertIsDisplayed()
        assertEquals("how it is now is not said of a month from before", 0, compose.onAllNodesWithText("every Saturday", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `a screen reader can choose a month too`() {
        show("n:HILLVIEW MARKET")
        val choices = bars.fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)!!
        assertEquals(listOf("Jul", "Aug", "Sep", "Oct", "Nov", "Dec").map { "Show $it" }, choices.map { it.label })
        compose.runOnIdle { choices[1].action() }
        shown("In August")
    }

    @Test
    fun `the strong button pays there again, and a payment opens its own page`() {
        show("n:HILLVIEW MARKET")
        val newest = state("n:HILLVIEW MARKET").entries.first().txnId
        compose.onNodeWithText("Pay again").performClick()
        compose.onNodeWithText("Saturday 19 December").performClick()
        assertEquals(listOf("pays again like $newest", "opens $newest"), done)
    }

    @Test
    fun `everything there is filed in one go`() {
        show("n:HILLVIEW MARKET")
        compose.onNodeWithText("Groceries").performClick()
        shown("Everything paid to Hillview Market goes there, past and future.")
        inDialog("Shopping").performClick()
        assertEquals(listOf("files under Shopping"), done)
    }

    @Test
    fun `someone who owes you can have paid back in cash, in part too`() {
        show("n:SANDRINE UWERA")
        shown("Owes you")
        shown("Since Monday 30 November. 5,000\u00A0RWF of 25,000\u00A0RWF is back.")
        compose.onNodeWithText("Pay back").assertDoesNotExist()
        // The field itself can't be tried here: one in a window over the page never comes to rest without a phone.
        compose.onNodeWithText("Paid back in cash").assertIsDisplayed().assertHasClickAction()
        val loan = state("n:SANDRINE UWERA").loan!!
        assertEquals(20_000L, loan.balanceMinor)
        assertEquals(listOf(8_000L, 20_000L, null, null, null), listOf("8000", "20,000", "20001", "0", "").map { settles(it, loan) })
    }

    @Test
    fun `whom you owe is paid back over MoMo`() {
        show("n:GRACE INGABIRE")
        shown("You owe")
        compose.onNodeWithText("Pay back").performClick()
        assertEquals(1, done.size)
        assertEquals("pays back ${state("n:GRACE INGABIRE").loan!!.key}", done.single())
    }
}

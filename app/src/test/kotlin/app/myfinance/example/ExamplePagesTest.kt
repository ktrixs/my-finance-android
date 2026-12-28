package app.myfinance.example

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.activity.ActivityContent
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.budgets.BudgetsContent
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryContent
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.components.AboutTheExample
import app.myfinance.ui.components.LocalExplainExample
import app.myfinance.ui.home.AccountContent
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.home.TodayContent
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.payee.PayeeContent
import app.myfinance.ui.payee.PayeeStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The pages while they show an example: each says so, says more when asked, and changes nothing of yours by it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class ExamplePagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val first = SampleData.FirstDay
    private val december = YearMonth.of(2026, 12)
    private var explained = 0

    private fun show(page: @Composable () -> Unit) = compose.setContent {
        MyFinanceTheme { CompositionLocalProvider(LocalExplainExample provides { explained++ }, content = page) }
    }

    /** That [page] is marked as an example, and that a tap on the mark says what that is. */
    private fun marked(page: @Composable () -> Unit) {
        show(page)
        // Only the mark says nothing else: MoMo's card is one as well, with the word on it.
        compose.onNode(hasTextExactly("Example") and hasClickAction()).assertIsDisplayed().performClick()
        assertEquals(1, explained)
    }

    private fun scrollTo(text: String) = compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))

    private fun home(state: HomeUiState = first.home(), alertsOff: Boolean = false, actions: HomeActions = HomeActions()) =
        show { HomeContent(state, momoAlertsOff = alertsOff, actions) }

    private fun budgets() = BudgetsStateBuilder.build(first.ledger, emptyList(), true, data.today, summaries = SampleData.Newcomer.summaries)

    @Test
    fun `Home is marked`() = marked { HomeContent(first.home(), momoAlertsOff = false, HomeActions()) }

    @Test
    fun `Activity is marked`() = marked {
        ActivityContent(ActivityStateBuilder.build(first.ledger, SampleData.Newcomer.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today), query = "")
    }

    @Test
    fun `Insights is marked`() = marked { InsightsContent(InsightsStateBuilder.build(first.ledger, emptyList(), december, "RWF", data.today)) }

    @Test
    fun `Budgets is marked`() = marked { BudgetsContent(budgets()) }

    @Test
    fun `today's figure is marked`() = marked { TodayContent(first.home()) }

    @Test
    fun `MoMo's page is marked`() = marked { AccountContent(first.home(), Wallet.MOMO) }

    @Test
    fun `a category is marked`() = marked {
        CategoryContent(CategoryStateBuilder.build(first.ledger, emptyList(), Categories.GROCERIES.key, december, "RWF", data.today))
    }

    @Test
    fun `a shop is marked`() = marked { PayeeContent(PayeeStateBuilder.build(first.ledger, "n:SATURDAY MARKET", data.today)) }

    @Test
    fun `what is yours isn't marked`() {
        var state by mutableStateOf(first.home())
        show { HomeContent(state, momoAlertsOff = false, HomeActions()) }
        compose.onNodeWithText("Make it yours").assertIsDisplayed()
        state = SampleData.Newcomer.home
        compose.onNodeWithText("Example").assertDoesNotExist()
        compose.onNodeWithText("Make it yours").assertDoesNotExist()
    }

    @Test
    fun `Home stays marked once the total is out of sight`() {
        home()
        compose.onAllNodesWithText("Example").assertCountEquals(2)
        scrollTo("Coming up")
        compose.onAllNodesWithText("Example").onFirst().assertIsDisplayed()
    }

    @Test
    fun `the first steps are asked for where they are`() {
        home()
        compose.onNodeWithText("MoMo is connected").assertIsDisplayed()
        compose.onNodeWithText("When is your payday?").assertIsDisplayed()
        compose.onNodeWithText("Your budget for a month").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Done").assertCountEquals(1)
        compose.onAllNodesWithText("Set").assertCountEquals(2).onFirst().performClick()
        compose.onNodeWithText("When does your next salary come?").assertIsDisplayed()
        // Nothing is picked for you, and there is nothing to forget.
        compose.onNodeWithText("Forget it").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("When does your next salary come?").assertDoesNotExist()
    }

    @Test
    fun `what is said already is there, and can be changed`() {
        val paydays = mutableListOf<LocalDate?>()
        home(
            first.home(PlanSettings(nextPayday = LocalDate.of(2027, 1, 5)), listOf(Budget(null, 350_000))),
            actions = HomeActions(onSetPayday = { paydays += it }),
        )
        compose.onAllNodesWithContentDescription("Done").assertCountEquals(3)
        compose.onNodeWithText("Payday is 5 Jan").assertIsDisplayed()
        compose.onNodeWithText("350,000\u00A0RWF for a month").assertIsDisplayed()
        compose.onAllNodesWithText("Change").onFirst().performClick()
        compose.onNodeWithText("Forget it").performClick()
        assertEquals(listOf<LocalDate?>(null), paydays)
    }

    @Test
    fun `with MoMo's alerts off turning them on is the first step, and not said twice`() {
        var turnedOn = 0
        home(alertsOff = true, actions = HomeActions(onTurnOnMomo = { turnedOn++ }))
        compose.onNodeWithText("MoMo is connected").assertDoesNotExist()
        compose.onAllNodesWithText("MoMo alerts are off").assertCountEquals(1)
        compose.onNodeWithText("Turn on").performClick()
        assertEquals(1, turnedOn)
    }

    @Test
    fun `your own budget begins with nothing of the example in it`() {
        show { BudgetsContent(budgets()) }
        compose.onNodeWithText("Add").assertDoesNotExist()
        compose.onNodeWithText("Groceries").performClick()
        assertEquals("a budget of the example is explained, not changed", 1, explained)
        // The field on the sheet never comes to rest here, so the clock goes by hand.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Set yours").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("A limit for all your spending each month").assertExists()
        compose.onNodeWithText("Remove this budget").assertDoesNotExist()
        compose.onAllNodesWithText("Suggested", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Your average", substring = true).assertCountEquals(0)
    }

    @Test
    fun `nothing is filed, set or paid from it`() {
        var page by mutableStateOf(0)
        show {
            when (page) {
                0 -> CategoryContent(CategoryStateBuilder.build(first.ledger, emptyList(), Categories.GROCERIES.key, december, "RWF", data.today))
                1 -> CategoryContent(CategoryStateBuilder.build(first.ledger, emptyList(), Categories.HEALTH.key, december, "RWF", data.today))
                2 -> PayeeContent(PayeeStateBuilder.build(first.ledger, "n:SATURDAY MARKET", data.today))
                else -> TodayContent(first.home())
            }
        }
        compose.onNodeWithText("Monthly budget").assertIsDisplayed()
        compose.onNodeWithText("Change").assertDoesNotExist()
        page = 1
        compose.onNodeWithText("Set a budget").assertDoesNotExist()
        page = 2
        compose.onNodeWithText("Every payment").assertIsDisplayed()
        compose.onNodeWithText("Groceries").assertDoesNotExist()
        page = 3
        scrollTo("Your money")
        compose.onNodeWithText("Paid on another day?").assertDoesNotExist()
    }

    @Test
    fun `it can be done without`() {
        val answers = mutableListOf<String>()
        compose.setContent { MyFinanceTheme { AboutTheExample(onWithout = { answers += "without" }, onGotIt = { answers += "got it" }) } }
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithText("Start without the example").performClick()
        assertEquals(listOf("got it", "without"), answers)
    }
}

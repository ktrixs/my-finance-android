package app.myfinance.ui.untold

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import app.myfinance.data.Ledger
import app.myfinance.insights.Untold
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.home.AccountActions
import app.myfinance.ui.home.AccountContent
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.insights.InsightsActions
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** From I&M's page and from Insights to what moved without an alert, and counting it there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class UntoldPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val ledger = data.untoldLedger()

    private fun home(ledger: Ledger): HomeUiState =
        HomeStateBuilder.build(data.summariesOf(ledger.rows.map { it.entity }), ledger, emptyList(), 0, data.today, zone = data.offset, bank = BankLink.NONE)

    @Test
    fun `I&M's page leads there`() {
        var opened = 0
        compose.setContent { MyFinanceTheme { AccountContent(home(ledger), Wallet.IM_BANK, AccountActions(onOpenUntold = { opened++ })) } }
        compose.onNodeWithText("Money moved without an alert").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `no other account has it, nor I&M where its balances lead on`() {
        compose.setContent { MyFinanceTheme { AccountContent(home(ledger), Wallet.MOMO) } }
        compose.onAllNodesWithText("Money moved without an alert").assertCountEquals(0)
        assertEquals(emptyList<Untold>(), home(data.ledger).accounts.flatMap { it.untold })
    }

    @Test
    fun `every month lists its own, and the one that is tapped is counted`() {
        val counted = ArrayList<Untold>()
        compose.setContent { MyFinanceTheme { UntoldContent(home(ledger), onCount = { counted += it }) } }
        compose.onNodeWithText("December 2026").assertIsDisplayed()
        compose.onNodeWithText("86,040\u00A0RWF left").assertIsDisplayed()
        compose.onNodeWithText("Left on 9\u00A0Dec").assertIsDisplayed()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Came between 1 and 15\u00A0Oct"))
        compose.onAllNodesWithText("Count it").let { buttons -> buttons[buttons.fetchSemanticsNodes().lastIndex].performScrollTo().performClick() }
        assertEquals(listOf(240_000L), counted.map { it.minor })
    }

    @Test
    fun `nothing is missing where every balance leads to the next`() {
        compose.setContent { MyFinanceTheme { UntoldContent(home(data.ledger)) } }
        compose.onNodeWithText("Nothing is missing").assertIsDisplayed()
    }

    @Test
    fun `Insights leads there from the month it is in`() {
        var opened = 0
        val state = InsightsStateBuilder.build(ledger, emptyList(), YearMonth.of(2026, 12), "RWF", data.today)
        compose.setContent { MyFinanceTheme { InsightsContent(state, InsightsActions(onOpenUntold = { opened++ })) } }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("86,040\u00A0RWF left I&M without an alert"))
        compose.onNodeWithText("86,040\u00A0RWF left I&M without an alert").performClick()
        assertEquals(1, opened)
    }
}

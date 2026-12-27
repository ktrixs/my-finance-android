package app.myfinance.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import app.myfinance.insights.Categories
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The accounts' notes on Home, and the page each of them opens. Money and people are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class HomeNotesTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private fun read(bank: BankLink = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null)) = HomeStateBuilder.build(
        data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset, bank = bank, binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    /** Both pages open before anything has been read. */
    private var state by mutableStateOf(HomeUiState(today = data.today))
    private var toTop by mutableStateOf(false)
    private val opened = mutableListOf<String>()

    private fun home(then: HomeUiState = read()) {
        compose.setContent {
            MyFinanceTheme {
                HomeContent(
                    state, momoAlertsOff = false,
                    HomeActions(
                        onOpenAccount = { opened += it.name },
                        onOpenBinance = { opened += "Binance's own page" },
                        onConnectBank = { opened += "connecting Gmail" },
                    ),
                    toTop = toTop, onTop = { toTop = false },
                )
            }
        }
        state = then
        compose.waitForIdle()
    }

    private fun note(name: String) = compose.onNode(hasText(name) and hasClickAction())

    @Test
    fun `every note shows its account's figure and opens its page`() {
        home()
        compose.onNodeWithContentDescription("602,300 RWF").assertIsDisplayed()
        listOf("MoMo", "I&M Bank", "Binance").forEach { note(it).performClick() }
        assertEquals(listOf("MOMO", "IM_BANK", "Binance's own page"), opened)
    }

    @Test
    fun `a bank that isn't connected yet leads to where it is`() {
        val summaries = data.summaries.map { if (it.wallet.type == Wallet.IM_BANK) it.copy(balanceMinor = null, balanceAt = null) else it }
        home(HomeStateBuilder.build(summaries, data.ledger, data.budgets, 0, data.today, zone = data.offset, bank = BankLink.NONE))
        note("I&M Bank").performClick()
        assertEquals(listOf("connecting Gmail"), opened)
    }

    @Test
    fun `a finger on the line reads what there was on that day`() {
        home()
        val now = compose.onNodeWithText("Total balance").assertIsDisplayed()
        val line = compose.onNodeWithContentDescription("Your total on each of the last 30 days", substring = true)
        line.performTouchInput {
            down(Offset(width * 0.5f, height * 0.5f))
            moveBy(Offset(-width * 0.2f, 0f))
        }
        compose.onNodeWithText("Tuesday 1 December").assertExists()
        line.performTouchInput { up() }
        now.assertIsDisplayed()
    }

    /** What you come back to after paying. */
    @Test
    fun `Home goes back to its top once something was paid`() {
        home()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        compose.onNodeWithText("Total balance").assertDoesNotExist()
        toTop = true
        compose.onNodeWithText("Total balance").assertIsDisplayed()
        assertTrue("only once", !toTop)
    }

    @Test
    fun `a payment lands on top of its account's list, and the balance goes down`() {
        compose.setContent { MyFinanceTheme { AccountContent(state, Wallet.MOMO) } }
        state = read()
        compose.onNodeWithText("Latest on MoMo").assertIsDisplayed()
        compose.onNodeWithContentDescription("602,300 RWF").assertIsDisplayed()

        val momo = state.accounts.first { it.card.type == Wallet.MOMO }
        val payment = momo.recent.first().copy(id = 990_001, title = "Aline Uwase", signedMinor = -12_500, category = Categories.SENT_PEOPLE)
        val paid = momo.copy(card = momo.card.copy(amountMinor = 589_700), recent = listOf(payment) + momo.recent.dropLast(1))
        state = state.copy(accounts = state.accounts.map { if (it === momo) paid else it })
        compose.onNodeWithContentDescription("589,700 RWF").assertIsDisplayed()
        val landed = compose.onNodeWithText("Aline Uwase").assertIsDisplayed().getBoundsInRoot()
        val before = compose.onNodeWithText(momo.recent.first().title).getBoundsInRoot()
        assertTrue("${landed.bottom} over ${before.top}", landed.bottom <= before.top)
    }

    @Test
    fun `only MoMo's page has the ways to pay`() {
        state = read()
        var type by mutableStateOf(Wallet.MOMO)
        compose.setContent { MyFinanceTheme { AccountContent(state, type) } }
        compose.onNodeWithText("To MTN").assertIsDisplayed()
        type = Wallet.IM_BANK
        compose.onNodeWithText("Latest on I&M Bank").assertIsDisplayed()
        compose.onNodeWithText("To MTN").assertDoesNotExist()
    }
}

package app.myfinance.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.myfinance.insights.Categories
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The deck of cards on Home, and what is under it: that of the card in front. Money and people are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class HomeDeckTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val read = HomeStateBuilder.build(
        data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    /** Home opens before anything has been read. */
    private var state by mutableStateOf(HomeUiState(today = data.today))
    private var bring by mutableStateOf<Wallet?>(null)
    private val listed = mutableListOf<Wallet?>()

    @Before
    fun open() {
        show()
        compose.onNodeWithText("Total balance").assertIsDisplayed()
        state = read
        compose.waitForIdle()
    }

    private fun show() = compose.setContent {
        MyFinanceTheme {
            HomeContent(
                state, momoAlertsOff = false, HomeActions(onOpenActivity = { listed += it }), now = LocalTime.of(18, 30),
                bring = bring, onBrought = { bring = null },
            )
        }
    }

    /** Across the deck, by most of its width: to the [left] for the next card. */
    private fun swipe(left: Boolean) = compose.onRoot().performTouchInput {
        val (from, to) = (width * 0.85f to width * 0.15f).let { if (left) it else it.second to it.first }
        swipe(Offset(from, height * 0.2f), Offset(to, height * 0.2f), durationMillis = 180)
    }

    @Test
    fun `a swipe turns to the next account, and what is under the deck with it`() {
        compose.onNodeWithText("Your money").assertIsDisplayed()
        swipe(left = true)
        compose.onNodeWithText("Recent on MoMo").assertIsDisplayed()
        compose.onNodeWithText("Your money").assertDoesNotExist()
        compose.onNodeWithText("To MTN").assertIsDisplayed()
        swipe(left = true)
        compose.onNodeWithText("Recent on I&M Bank").assertIsDisplayed()
        compose.onNodeWithText("To MTN").assertDoesNotExist()
        repeat(2) { swipe(left = false) }
        compose.onNodeWithText("Your money").assertIsDisplayed()
    }

    @Test
    fun `an account tapped among your money comes to the front, with all of its own one tap away`() {
        compose.onNode(hasText("I&M Bank") and hasClickAction()).performClick()
        compose.onNodeWithText("Recent on I&M Bank").assertIsDisplayed()
        compose.onNodeWithText("See all").performClick()
        assertEquals(listOf<Wallet?>(Wallet.IM_BANK), listed)
    }

    @Test
    fun `an account further along comes to the front without showing those on the way`() {
        compose.mainClock.autoAdvance = false
        compose.onNode(hasText("Binance") and hasClickAction()).performClick()
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText("Recent on MoMo").assertDoesNotExist()
            compose.onNodeWithText("Recent on I&M Bank").assertDoesNotExist()
        }
        compose.onNodeWithText("Recent on Binance").assertIsDisplayed()
    }

    @Test
    fun `what is under a card is gone before that of the next one comes in`() {
        val ofMomo = { page: Int -> page == 1 }
        assertEquals("in front", 0f, awayFrom(1f, ofMomo), 0f)
        assertEquals("gone, half way to the next", 0.5f, awayFrom(1.5f, ofMomo), 0f)
        assertEquals("not here yet, half way from the first", -0.5f, awayFrom(0.5f, ofMomo), 0f)
        assertEquals("coming in", -0.25f, awayFrom(0.75f, ofMomo), 0f)

        val payButtons = { page: Int -> page <= 1 }
        assertEquals("both have them, so they stay", 0f, awayFrom(0.5f, payButtons), 0f)
        assertEquals("the bank has none", 0.25f, awayFrom(1.25f, payButtons), 0f)
        assertEquals(1f, awayFrom(3f, payButtons), 0f)
    }

    /** What you come back to after paying. */
    @Test
    fun `a payment lands on top of its account's list, and the balance goes down`() {
        val momo = state.accounts.first { it.card.type == Wallet.MOMO }
        bring = Wallet.MOMO
        compose.onNodeWithText("Recent on MoMo").assertIsDisplayed()
        assertNull("only once", bring)
        compose.onNodeWithContentDescription("602,300 RWF").assertIsDisplayed()

        val payment = momo.recent.first().copy(id = 990_001, title = "Aline Uwase", signedMinor = -12_500, category = Categories.SENT_PEOPLE)
        val paid = momo.copy(card = momo.card.copy(amountMinor = 589_700), recent = listOf(payment) + momo.recent.dropLast(1))
        state = state.copy(accounts = state.accounts.map { if (it === momo) paid else it })
        compose.onNodeWithContentDescription("589,700 RWF").assertIsDisplayed()
        val landed = compose.onNodeWithText("Aline Uwase").assertIsDisplayed().getBoundsInRoot()
        val before = compose.onNodeWithText(momo.recent.first().title).getBoundsInRoot()
        assertTrue("${landed.bottom} over ${before.top}", landed.bottom <= before.top)
    }

    @Test
    fun `an account the app no longer shows doesn't stay in front`() {
        bring = Wallet.BINANCE
        compose.onNodeWithText("Recent on Binance").assertIsDisplayed()
        state = state.copy(accounts = state.accounts.dropLast(1))
        compose.onNodeWithText("Recent on I&M Bank").assertIsDisplayed()
    }
}

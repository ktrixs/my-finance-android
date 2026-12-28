package app.myfinance.ui.activity

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.Format
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Activity's row of filters, and its last two weeks as peaks that lead into the list. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-mdpi", application = Application::class)
class ActivityPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private var wallet by mutableStateOf(WalletFilter.ALL)
    private var flow by mutableStateOf(FlowFilter.ALL)
    private val state get() = ActivityStateBuilder.build(data.ledger, data.wallets, "", wallet, flow, data.today)

    @Before
    fun show() = compose.setContent {
        MyFinanceTheme(false) { ActivityContent(state, query = "", onWallet = { wallet = it }, onFlow = { flow = it }) }
    }

    private fun pill(text: String) = compose.onNodeWithText(text)

    @Test
    fun `a pill that is chosen lets go with another tap`() {
        pill("Money out").assertIsNotSelected().performClick()
        assertEquals(FlowFilter.OUT, flow)
        pill("Money out").assertIsSelected()
        pill("Money in").performClick()
        assertEquals("one way at a time", FlowFilter.IN, flow)
        pill("Money out").assertIsNotSelected()
        pill("Money in").performClick()
        assertEquals(FlowFilter.ALL, flow)
    }

    @Test
    fun `the way and the account are chosen in one row, side by side`() {
        pill("Money out").performClick()
        compose.onNode(hasText("MoMo") and androidx.compose.ui.test.isSelectable()).performClick()
        assertEquals(FlowFilter.OUT to WalletFilter.MOMO, flow to wallet)
        compose.onNode(hasText("MoMo") and androidx.compose.ui.test.isSelectable()).performClick()
        assertEquals(FlowFilter.OUT to WalletFilter.ALL, flow to wallet)
    }

    @Test
    fun `a tap on a day's peak goes to that day in the list`() {
        val hills = compose.onNodeWithContentDescription("Out in the last 14 days", substring = true)
        // The oldest of them with something in it, which is far down the list.
        val at = state.lastDays.indexOfFirst { day -> state.days.any { it.date == day.date } }
        val header = Format.dayHeader(state.lastDays[at].date, data.today)
        compose.onNodeWithText(header).assertDoesNotExist()
        hills.performTouchInput {
            val each = (width - 30f) / 14
            down(Offset((at + 0.5f) * each, centerY))
            up()
        }
        compose.waitForIdle()
        compose.onNodeWithText(header).assertIsDisplayed()
        assertTrue(at < 5)
    }
}

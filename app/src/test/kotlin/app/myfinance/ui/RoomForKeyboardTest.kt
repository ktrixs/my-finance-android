package app.myfinance.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.binance.AddBinanceContent
import app.myfinance.ui.binance.AddBinanceUiState
import app.myfinance.ui.binance.BinanceConnectContent
import app.myfinance.ui.binance.BuyForm
import app.myfinance.ui.binance.BuyUi
import app.myfinance.ui.binance.BuyUiState
import app.myfinance.ui.binance.BuyUsdtContent
import app.myfinance.ui.binance.ConnectUiState
import app.myfinance.ui.binance.EntryType
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanContent
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A page with something to type in ends where the keyboard begins, and what is written in is scrolled up to where all of it shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-mdpi", application = Application::class)
class RoomForKeyboardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val data = SampleData

    /** Brings the keyboard up over the lower part of the page, and gives back the part that scrolls. */
    private fun keyboardOver(): SemanticsNodeInteraction {
        val keyboard = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
        compose.runOnIdle { compose.activity.window.decorView.dispatchApplyWindowInsets(keyboard.toWindowInsets()) }
        compose.waitForIdle()
        return scrolls().also { assertEquals(ABOVE, it.getUnclippedBoundsInRoot().bottom) }
    }

    private fun scrolls() = compose.onAllNodes(hasScrollAction()).onFirst()

    /** Taps a field that stands so low that the keyboard comes over it. */
    private fun type(label: String, page: @Composable () -> Unit) {
        compose.setContent { MyFinanceTheme { page() } }
        val named = hasSetTextAction() and hasText(label)
        scrolls().performScrollToNode(named)
        val field = compose.onNode(named)
        val below = HEIGHT - field.getUnclippedBoundsInRoot().bottom
        scrolls().performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, -below.value) }
        compose.waitForIdle()
        assertEquals(HEIGHT, field.getUnclippedBoundsInRoot().bottom)
        field.performClick()
        keyboardOver()
        field.assertIsFocused()
        assertEquals(ABOVE, field.getUnclippedBoundsInRoot().bottom)
    }

    @Test fun `the plan`() {
        compose.setContent { MyFinanceTheme { PlanContent(PlanStateBuilder.build(PlanBasis.from(data.ledger, data.today), "865000", 20, true)) } }
        keyboardOver()
    }

    @Test fun `the USDT a payment bought`() {
        val state = data.binanceState
        val saved = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:savings" }
        val ui = BuyUiState(BuyUi.choices(state, saved, data.today), BuyForm(selected = saved.id, usdt = "41.10"), state.rate?.rwfPerUsdt)
        compose.setContent { MyFinanceTheme { BuyUsdtContent(ui, onBack = {}, onSelect = {}, onUsdt = {}, onAlways = {}, onSave = {}) } }
        keyboardOver()
    }

    @Test fun `a payment from Binance`() = type("Where or what for (optional)") {
        AddBinanceContent(AddBinanceUiState(type = EntryType.SPENT, amount = "12.50", date = data.today))
    }

    @Test fun `Binance's keys`() = type("Secret key") {
        BinanceConnectContent(ConnectUiState(), rememberTextFieldState(), rememberTextFieldState(), onBack = {}, onConnect = {})
    }

    private companion object {
        val HEIGHT = 640.dp

        /** How much of the page it takes, in dots, which are dp here. */
        const val KEYBOARD = 290
        val ABOVE = HEIGHT - KEYBOARD.dp
    }
}

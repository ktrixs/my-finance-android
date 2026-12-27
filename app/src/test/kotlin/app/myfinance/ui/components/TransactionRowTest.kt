package app.myfinance.ui.components

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.myfinance.insights.Categories
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** On a phone 360 dp wide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class TransactionRowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `what a payment in USDT is worth in francs doesn't cut the name above it`() {
        val item = TxItem(
            id = 1, title = "Lakeside School", subtitle = "Education", category = Categories.EDUCATION, signedMinor = -1_390,
            currency = "USDT", transfer = false, time = "Yesterday", rwfMinor = 20_294,
        )
        compose.setContent { MyFinanceTheme { TransactionRow(item, onClick = {}) } }
        compose.onNodeWithText("20,294\u00A0RWF · Yesterday", useUnmergedTree = true).assertExists()
        assertFalse(cut("Lakeside School"))
    }

    @Test
    fun `with large text the amount goes under the name, and neither is cut`() {
        val name = "Lakeside Primary School"
        val amount = "−1,250,000"
        val item = TxItem(
            id = 1, title = name, subtitle = "Education", category = Categories.EDUCATION, signedMinor = -1_250_000,
            currency = "RWF", transfer = false, time = "Yesterday",
        )
        var text by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                MyFinanceTheme { TransactionRow(item, onClick = {}) }
            }
        }
        assertTrue(bounds(amount).left > bounds(name).right)
        text = 2f
        assertTrue(bounds(amount).top >= bounds(name).bottom)
        assertFalse(cut(name))
        assertFalse(cut(amount))
    }

    private fun node(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

    private fun bounds(text: String) = node(text).getBoundsInRoot()

    private fun cut(text: String): Boolean {
        val laidOut = mutableListOf<TextLayoutResult>()
        node(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(laidOut) }
        return laidOut.single().let { it.hasVisualOverflow || it.isLineEllipsized(it.lineCount - 1) }
    }
}

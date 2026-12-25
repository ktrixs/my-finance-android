package app.myfinance.ui.components

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import app.myfinance.insights.Categories
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertFalse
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
        compose.onNodeWithText("20,294 RWF · Yesterday", useUnmergedTree = true).assertExists()
        val name = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Lakeside School", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(name) }
        assertFalse(name.single().isLineEllipsized(0))
    }
}

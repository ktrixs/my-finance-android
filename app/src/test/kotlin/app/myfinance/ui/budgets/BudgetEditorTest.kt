package app.myfinance.ui.budgets

import android.app.Application
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class BudgetEditorTest {
    @get:Rule
    val compose = createComposeRule()

    private var saved: Long? = null

    private fun editor() = compose.setContent {
        MyFinanceTheme { BudgetEditorSheet(null, null, null, null, onSave = { saved = it }, onRemove = null, onDismiss = {}) }
    }

    @Test
    fun `the limit is shown the way amounts are written`() {
        editor()
        compose.onNode(hasSetTextAction()).performTextInput("200000")
        compose.onNode(hasSetTextAction()).assertTextContains("200,000")
        compose.onNodeWithText("Set budget").performClick()
        assertEquals(200_000L, saved)
    }

    @Test
    fun `a point between the thousands isn't taken for a decimal point`() {
        editor()
        compose.onNode(hasSetTextAction()).performTextInput("200.000")
        compose.onNodeWithText("Set budget").performClick()
        assertEquals(200_000L, saved)
    }
}

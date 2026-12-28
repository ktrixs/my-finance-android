package app.myfinance.ui.plan

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.myfinance.insights.FoundSalary
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A salary can come in on MoMo as well as at a bank, so the plan names neither. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class FirstPlanTest {
    @get:Rule
    val compose = createComposeRule()

    private fun plan(found: FoundSalary?) = compose.setContent {
        MyFinanceTheme { PlanContent(PlanStateBuilder.build(PlanBasis(emptyMap(), 0, found), "", 20, hasBudgets = false)) }
    }

    @Test
    fun `someone without a salary in their alerts types it in`() {
        plan(found = null)
        compose.onNodeWithText("No salary found in your alerts yet, so type it in.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("I&M", substring = true).assertDoesNotExist()
    }

    @Test
    fun `one that was found is offered`() {
        plan(FoundSalary(300_000, 300_000, LocalDate.of(2026, 11, 25), "SAMPLE EMPLOYER"))
        compose.onNodeWithText("Your alerts show about", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Use 300,000\u00a0RWF").assertIsDisplayed()
    }
}

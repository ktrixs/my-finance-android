package app.myfinance.ui.settings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.myfinance.data.settings.Appearance
import app.myfinance.ui.theme.MyFinanceTheme
import app.myfinance.ui.theme.isDark
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Choosing between light, dark and as the phone is, in Settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-night-mdpi", application = Application::class)
class AppearanceCardTest {
    @get:Rule
    val compose = createComposeRule()

    private var chosen by mutableStateOf(Appearance.PHONE)
    private var asked = 0

    private fun show() = compose.setContent {
        MyFinanceTheme(chosen.isDark()) {
            AppearanceCard(chosen) {
                chosen = it
                asked++
            }
        }
    }

    private fun choice(name: String) =
        compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

    @Test
    fun `it says which one is chosen, and what that means`() {
        show()
        choice("Same as phone").assertIsSelected()
        compose.onNodeWithText("Follows your phone, which is dark now.").assertIsDisplayed()

        choice("Light").performClick()
        assertEquals(Appearance.LIGHT, chosen)
        choice("Light").assertIsSelected()
        choice("Same as phone").assertIsNotSelected()
        compose.onNodeWithText("Stays light, also when your phone is dark.").assertIsDisplayed()

        choice("Dark").performClick()
        assertEquals(Appearance.DARK, chosen)
        compose.onNodeWithText("Stays dark, also when your phone is light.").assertIsDisplayed()
    }

    @Test
    fun `choosing the same one again asks for nothing`() {
        show()
        choice("Same as phone").performClick()
        assertEquals(0, asked)
    }
}

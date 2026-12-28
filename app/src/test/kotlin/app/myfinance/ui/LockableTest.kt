package app.myfinance.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What there is to see and to find of the app while something lies over it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LockableTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(RootState.LOCKED)
    private var asking by mutableStateOf(false)
    private var put = 0

    private fun show() = compose.setContent {
        MyFinanceTheme(false) {
            Lockable(state, over = { what, _ -> Text("over it: $what") }) {
                Column {
                    put++
                    Text("the balance")
                    if (asking) AppDialog(onDismissRequest = { asking = false }, confirmButton = {}, title = { Text("Delete the loan?") }, text = { Text("5,000 RWF") })
                }
            }
        }
    }

    private fun says(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    private fun doesNotSay(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    @Test
    fun `only the PIN page is there until the PIN is typed`() {
        show()
        says("over it: LOCKED")
        doesNotSay("the balance")
        state = RootState.UNLOCKED
        says("the balance")
        doesNotSay("over it: LOCKED")
    }

    @Test
    fun `a question that was left open doesn't lie over the PIN page`() {
        state = RootState.UNLOCKED
        asking = true
        show()
        says("Delete the loan?")
        state = RootState.LOCKED
        says("over it: LOCKED")
        doesNotSay("Delete the loan?")
        doesNotSay("5,000 RWF")
        state = RootState.UNLOCKED
        says("Delete the loan?")
    }

    @Test
    fun `during the setup there is no app yet, and with its end there is`() {
        state = RootState.ONBOARDING
        show()
        says("over it: ONBOARDING")
        assertEquals(0, put)
        state = RootState.UNLOCKED
        says("the balance")
        doesNotSay("over it: ONBOARDING")
    }

    @Test
    fun `it stays what it was on its way out`() {
        show()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        state = RootState.UNLOCKED
        compose.waitForIdle()
        repeat(12) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithText("over it: LOCKED").assertExists()
        repeat(80) { compose.mainClock.advanceTimeByFrame() }
        doesNotSay("over it: LOCKED")
    }
}

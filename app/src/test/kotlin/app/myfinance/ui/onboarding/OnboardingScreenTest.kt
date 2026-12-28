package app.myfinance.ui.onboarding

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.myfinance.sms.StandInSms
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The setup, as someone goes through it who has never seen the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h900dp-mdpi", application = Application::class)
class OnboardingScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(OnboardingUiState())

    private fun show(step: Step, from: OnboardingUiState = state) {
        state = from.copy(step = step)
        compose.setContent {
            MyFinanceTheme {
                OnboardingContent(
                    state,
                    StandInSms(available = false),
                    OnboardingActions(
                        onNext = { state = state.copy(step = state.steps[state.steps.indexOf(state.step) + 1]) },
                        onBack = { state = state.copy(step = state.steps[state.steps.indexOf(state.step) - 1]) },
                        onImBank = { state = state.copy(imBank = it) },
                        onMomo = { state = state.copy(momo = it) },
                    ),
                )
            }
        }
    }

    private fun says(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    private fun doesNotSay(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    private fun goBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun installedFrom(store: String?) = shadowOf(RuntimeEnvironment.getApplication().packageManager)
        .setInstallSourceInfo(RuntimeEnvironment.getApplication().packageName, store, store)

    @Test
    fun `only MoMo is on until you say otherwise`() {
        show(Step.WALLETS)
        compose.onNodeWithText("MTN MoMo").assertIsOn()
        compose.onNodeWithText("I&M Bank").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("Binance").assertIsOff()
        assertTrue(Step.GMAIL in state.steps)
        assertFalse(Step.GMAIL in OnboardingUiState().steps)
    }

    @Test
    fun `there is no app without an account in it`() {
        show(Step.WALLETS)
        compose.onNodeWithText("Next").assertIsEnabled()
        compose.onNodeWithText("MTN MoMo").performClick()
        compose.onNodeWithText("Next").assertIsNotEnabled()
    }

    @Test
    fun `back goes to the page before, and out of the app only from the first`() {
        show(Step.MOMO)
        goBack()
        says("Your accounts")
        assertEquals(Step.WALLETS, state.step)
        goBack()
        goBack()
        assertEquals(Step.WELCOME, state.step)
        assertFalse(compose.activity.isFinishing)
        goBack()
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun `what nobody has turned on yet is not shown as a fault`() {
        show(Step.MOMO)
        says("Turn on notification access")
        doesNotSay("Notification access is off")
    }

    @Test
    fun `how to get round Android's restriction is only told where Android has one`() {
        installedFrom("com.android.vending")
        show(Step.MOMO)
        doesNotSay("Open App info")
    }

    @Test
    fun `it is told when the app came from somewhere else`() {
        installedFrom(null)
        show(Step.MOMO)
        says("Open App info")
    }

    @Test
    @Config(sdk = [29])
    fun `and not before Android 13, which has none`() {
        show(Step.MOMO)
        doesNotSay("Open App info")
    }
}

package app.myfinance.ui.home

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.WalletSummary
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home as someone new meets it: the accounts are chosen, and no message has come in yet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class FirstHomeTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private var plans = 0

    private fun state(vararg accounts: Wallet, plan: PlanSettings = PlanSettings()): HomeUiState {
        val wallets = data.wallets.filter { it.type in accounts }
        return HomeStateBuilder.build(
            wallets.map { WalletSummary(it, balanceMinor = null, balanceAt = null, trackedMinor = null, overdraftAvailableMinor = null, overdraftAt = null) },
            AnalyticsRepository.build(emptyList(), wallets, emptyList(), today = data.today),
            emptyList(), 0, data.today, zone = data.offset, bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), plan = plan,
        )
    }

    private fun home(state: HomeUiState, alertsOff: Boolean = false) = compose.setContent {
        MyFinanceTheme { HomeContent(state, momoAlertsOff = alertsOff, HomeActions(onMakePlan = { plans++ })) }
    }

    @Test
    fun `it names what will fill it, for the accounts you have`() {
        assertEquals("MoMo SMS", state(Wallet.MOMO, Wallet.MOMO_ADVANCE).waitsFor)
        assertEquals("bank alert", state(Wallet.IM_BANK).waitsFor)
        assertEquals("MoMo SMS or bank alert", state(Wallet.MOMO, Wallet.IM_BANK).waitsFor)
        assertEquals("Shows once a bank alert states a balance", state(Wallet.IM_BANK).totalNote)
        assertEquals("Binance has no messages to wait for", null, state(Wallet.BINANCE).totalNote)
    }

    @Test
    fun `the plan can be made before the first message comes`() {
        home(state(Wallet.MOMO))
        compose.onNodeWithText("Your next MoMo SMS shows up here by itself. Until then, you can plan your month.").assertIsDisplayed()
        compose.onNodeWithText("Make a plan").performClick()
        assertEquals(1, plans)
    }

    @Test
    fun `it isn't offered to whoever has one`() {
        home(state(Wallet.MOMO, plan = PlanSettings(salaryMinor = 300_000, savePercent = 10)))
        compose.onNodeWithText("Your next MoMo SMS shows up here by itself.").assertIsDisplayed()
        compose.onNodeWithText("Make a plan").assertDoesNotExist()
    }

    @Test
    fun `with MoMo's alerts off nothing is promised`() {
        home(state(Wallet.MOMO), alertsOff = true)
        compose.onNodeWithText("Once MoMo alerts are on, your payments show up here. Until then, you can plan your month.").assertIsDisplayed()
    }

    @Test
    fun `there is no empty place where the line will be`() {
        home(state(Wallet.MOMO))
        compose.onNodeWithContentDescription("Your total on each of the last", substring = true).assertDoesNotExist()
    }
}

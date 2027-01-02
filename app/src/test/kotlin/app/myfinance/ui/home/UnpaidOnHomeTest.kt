package app.myfinance.ui.home

import android.app.Application
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.myfinance.data.Ledger
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.StillUnpaid
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home says which monthly payments are still to pay, on the made-up half year the screenshots use. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2000dp-420dpi", application = Application::class)
class UnpaidOnHomeTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val monthly = data.plannedPayments.map { it.copy(monthly = true) }

    private fun home(ledger: Ledger, payday: LocalDate, quiet: Set<String> = emptySet()) = HomeStateBuilder.build(
        data.summaries, ledger, data.budgets, 0, data.today, zone = data.offset, bank = BankLink.NONE, binance = data.cardState(ledger),
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20, nextPayday = payday, paydaySetOn = data.today, quiet = quiet),
    )

    private fun names(unpaid: StillUnpaid?) = unpaid?.payments?.map { it.payment.name }.orEmpty()

    @Test
    fun `payments are said when payday is close, but for the one the app asks about`() {
        val close = data.today.plusDays(4)
        val asking = home(data.cardLedger(planned = monthly), close)
        assertEquals("School fees", asking.maybePaid!!.payment)
        assertEquals(listOf("Loan"), names(asking.unpaid))

        // The card payment was something else, so the fees are unpaid too.
        val answered = home(data.cardLedger(feesWere = PlannedPayments.NONE, planned = monthly), close)
        assertEquals(listOf("School fees", "Loan"), names(answered.unpaid))
        assertEquals(close, answered.unpaid!!.payday)
    }

    @Test
    fun `not this time takes the card away and changes no figure`() {
        val ledger = data.cardLedger(feesWere = 1, planned = monthly)
        val close = data.today.plusDays(4)
        val before = home(ledger, close)
        val said = mutableListOf<StillUnpaid>()
        val opened = mutableListOf<String>()
        compose.setContent {
            MyFinanceTheme {
                HomeContent(before, momoAlertsOff = false, HomeActions(onMakePlan = { opened += "plan" }, onUnpaidQuiet = { said += it }))
            }
        }
        compose.onNode(hasText("Loan isn't paid yet")).performScrollTo()
        compose.onNode(hasText("See the plan")).performClick()
        assertEquals(listOf("plan"), opened)
        compose.onNode(hasText("Not this time")).performClick()
        assertEquals(listOf(before.unpaid), said)

        val after = home(ledger, close, quiet = said.single().let { unpaid -> unpaid.payments.map(unpaid::key) }.toSet())
        assertNull(after.unpaid)
        assertEquals(before.left, after.left)
        // Another payday, another month.
        assertNotNull(home(ledger, close.plusDays(1), quiet = said.single().let { unpaid -> unpaid.payments.map(unpaid::key) }.toSet()).unpaid)
    }
}

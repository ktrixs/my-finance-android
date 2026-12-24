package app.myfinance.ui.home

import app.myfinance.data.Ledger
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.SetAside
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.plan.MaybePaid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What paying from Binance does to Home, on the made-up half year the screenshots use. */
class BinanceOnHomeTest {
    private val data = SampleData

    private fun home(ledger: Ledger) = HomeStateBuilder.build(
        data.summaries, ledger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), binance = data.cardState(ledger),
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    private val asking = home(data.cardLedger())

    @Test
    fun `a card payment of about the amount asks whether it was that payment to make`() {
        // 310.315 USDT at 1,460, for 450,000 of school fees.
        assertEquals(MaybePaid(data.feesByCard.id, 1, "School fees", "portal.lakeside.edu", 453_060, LocalDate.of(2026, 12, 4)), asking.maybePaid)
        assertTrue(asking.safe!!.payments.any { it.name == "School fees" })
    }

    @Test
    fun `yes pays it, and that much more is safe to spend`() {
        val paid = home(data.cardLedger(feesWere = 1))
        assertNull(paid.maybePaid)
        assertEquals(listOf("Loan"), paid.safe!!.payments.map { it.name })
        assertEquals(asking.safe!!.setAsideMinor - 450_000, paid.safe.setAsideMinor)
    }

    @Test
    fun `no is taken for an answer`() {
        val other = home(data.cardLedger(feesWere = PlannedPayments.NONE))
        assertNull(other.maybePaid)
        assertEquals(asking.safe!!.setAsideMinor, other.safe!!.setAsideMinor)
    }

    @Test
    fun `fees that come every month are paid from Binance again, with what is there`() {
        val monthly = data.plannedPayments.map { it.copy(monthly = true) }
        val safe = home(data.cardLedger(feesWere = 1, planned = monthly)).safe!!
        assertEquals(listOf(SetAside("School fees", 450_000, about = LocalDate.of(2027, 1, 4))), safe.fromBinance)
        assertFalse(safe.payments.any { it.name == "School fees" })
    }

    @Test
    fun `the month counts what the card paid`() {
        assertEquals(533_023L, asking.summary!!.fromBinanceMinor)
    }
}

package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class AnalyticsTest {
    private val dec = YearMonth.of(2026, 12)
    private val today = LocalDate.of(2026, 12, 15)
    private fun d(day: Int) = LocalDate.of(2026, 12, day)
    private fun n(day: Int) = LocalDate.of(2026, 11, day)

    private val sample = categorize(
        // December
        txn(d(2), 12_000, counterparty = "KIGALI FRESH MARKET LTD"),
        txn(d(5), 8_000, counterparty = "KIGALI FRESH MARKET LTD"),
        txn(d(6), 30_000, Template.MOMO_CASH_OUT, "JOHN DOE", fee = 600),
        txn(d(7), 4_000, Template.MOMO_P2P_SENT, "Aline Uwase", fee = 100),
        txn(d(8), 80_000, Template.MOMO_BANK_TRANSFER, "JEAN MUGISHA", kind = TxKind.INTERNAL_TRANSFER, fee = 20),
        txn(d(9), 1_600, Template.MOMO_ADVANCE_USED, null, kind = TxKind.INTERNAL_TRANSFER, fee = 52, wallet = Wallet.MOMO_ADVANCE),
        txn(d(10), 20_000, Template.MOMO_REQUEST_TO_PAY, "MOBILE MONEY RWANDA Limited"),
        txn(
            d(11), 3_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "MTN", Direction.CREDIT, TxKind.REFUND,
            description = "Card offload",
        ),
        txn(d(12), 450_000, Template.IMBANK_EMAIL_ALERT, "ACME LTD", Direction.CREDIT, description = "Pay/ACME LTD", wallet = Wallet.IM_BANK),
        txn(d(13), 7_000, counterparty = "ZEBRA TRADING LTD"),
        txn(d(14), 15, currency = "USDT", counterparty = "Binance card shop", wallet = Wallet.BINANCE),
        // November
        txn(n(3), 10_000, counterparty = "KIGALI FRESH MARKET LTD"),
        txn(n(20), 40_000, counterparty = "CAFE NEZA"),
    )

    private val summary = Analytics.month(sample, dec, "RWF", today)

    @Test
    fun `spending counts fees, nets refunds and leaves own transfers out`() {
        // 12,000 + 8,000 + 30,000 + 4,000 + 20,000 - 3,000 + 7,000 = 78,000, plus fees 600 + 100 + 20 + 52.
        assertEquals(78_000L + 772L, summary.spentMinor)
        assertEquals(450_000L, summary.incomeMinor)
        assertEquals(772L, summary.feesMinor)
        assertEquals(Categories.CASH, summary.categories.first().category)
        assertEquals(17_000L, summary.categories.first { it.category == Categories.CARD_PAYMENTS }.amountMinor)
        assertEquals(1.0, summary.categories.sumOf { it.share }, 1e-9)
    }

    @Test
    fun `only the chosen currency is counted`() {
        assertFalse(summary.categories.any { it.amountMinor == 15L })
        assertEquals(listOf("RWF", "USDT"), Analytics.currencies(sample))
    }

    @Test
    fun `this month is compared with last month up to the same day`() {
        assertTrue(summary.isCurrent)
        assertEquals(15, summary.daysElapsed)
        // Only November 3rd falls before the 15th.
        assertEquals(10_000L, summary.previousSpentSameDayMinor)
        assertEquals(50_000L, summary.previousSpentMinor)
        assertEquals(20_000L, summary.dailySpent[1] + summary.dailySpent[4])
        assertEquals(31, summary.dailySpent.size)
        assertEquals(10_000L, summary.categories.first { it.category == Categories.GROCERIES }.previousMinor)
    }

    @Test
    fun `places group payments to the same payee and skip cash-outs`() {
        val top = summary.places.first()
        assertEquals(20_000L, top.amountMinor)
        assertEquals(2, top.count)
        assertEquals(Categories.GROCERIES, top.category)
        assertFalse(summary.places.any { it.name == "JOHN DOE" })
    }

    @Test
    fun `fees are told apart by what caused them`() {
        assertEquals(
            listOf(FeeLine("Cash-outs", 600), FeeLine("Sending money", 120), FeeLine("Overdraft access", 52)),
            summary.fees,
        )
        assertEquals(1, summary.overdraftUses)
        assertEquals(52L, summary.overdraftFeesMinor)
    }

    @Test
    fun `spending the app couldn't sort is reported`() {
        assertEquals(7_000L, summary.unsortedMinor)
        assertEquals(1, summary.unsortedPayees)
    }

    @Test
    fun `cash flow and averages span the months asked for`() {
        val flow = Analytics.cashFlow(sample, dec, 3, "RWF")
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 11), dec), flow.map { it.month })
        assertEquals(0L, flow[0].spentMinor)
        assertEquals(50_000L, flow[1].spentMinor)
        assertEquals(450_000L - 78_772L, flow[2].netMinor)
        // Only November counts: there is nothing before it.
        assertEquals(50_000L, Analytics.averageMonthly(sample, null, dec, 3, "RWF"))
        assertEquals(10_000L, Analytics.averageMonthly(sample, Categories.GROCERIES.key, dec, 3, "RWF"))
        val groceries = Analytics.categoryByMonth(sample, Categories.GROCERIES.key, dec, 2, "RWF")
        assertEquals(listOf(10_000L, 20_000L), groceries.map { it.second })
    }

    @Test
    fun `a past month is compared with all of the month before`() {
        val nov = Analytics.month(sample, YearMonth.of(2026, 11), "RWF", today)
        assertFalse(nov.isCurrent)
        assertEquals(30, nov.daysElapsed)
        assertEquals(50_000L, nov.spentMinor)
        assertEquals(0L, nov.previousSpentSameDayMinor)
    }
}

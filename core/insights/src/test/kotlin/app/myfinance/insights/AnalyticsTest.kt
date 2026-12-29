package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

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
        assertEquals(100, summary.categories.sumOf { it.percent })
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
    fun `what each category costs more or less adds up to the difference`() {
        val changes = summary.changes
        assertEquals(summary.spentMinor - summary.previousSpentSameDayMinor, changes.sumOf { it.minor })
        assertEquals(68_772L, changes.sumOf { it.minor })
        // The two amounts of every line add up to the two months, as far as they are held against each other.
        assertEquals(summary.spentMinor, changes.sumOf { it.nowMinor })
        assertEquals(summary.previousSpentSameDayMinor, changes.sumOf { it.beforeMinor })
        assertEquals(
            listOf(Categories.CASH to 30_000L, Categories.CARD_PAYMENTS to 17_000L, Categories.GROCERIES to 10_000L),
            changes.take(3).map { it.category to it.minor },
        )
        val groceries = changes.single { it.category == Categories.GROCERIES }
        assertEquals(20_000L to 10_000L, groceries.nowMinor to groceries.beforeMinor)
        // What went to the cafe on 20 November is after the day the months are compared by.
        assertFalse(changes.any { it.category == Categories.EATING_OUT })
    }

    @Test
    fun `a month that is over is held against all of the one before, and what cost the same comes last`() {
        val all = categorize(
            txn(LocalDate.of(2026, 10, 30), 9_000, counterparty = "KIGALI FRESH MARKET LTD"),
            txn(LocalDate.of(2026, 10, 31), 6_000, counterparty = "CAFE NEZA"),
            txn(n(4), 9_000, counterparty = "KIGALI FRESH MARKET LTD"),
            txn(n(5), 2_500, Template.MOMO_CASH_OUT, "JOHN DOE", fee = 250),
        )
        val month = Analytics.month(all, YearMonth.of(2026, 11), "RWF", today)
        val changes = month.changes
        assertEquals(
            listOf(Categories.EATING_OUT to -6_000L, Categories.CASH to 2_500L, Categories.FEES to 250L, Categories.GROCERIES to 0L),
            changes.map { it.category to it.minor },
        )
        // It is no reason, but without it the lines wouldn't come to what either month cost.
        assertEquals(month.spentMinor, changes.sumOf { it.nowMinor })
        assertEquals(month.previousSpentMinor, changes.sumOf { it.beforeMinor })
        assertEquals(11_750L to 15_000L, month.spentMinor to month.previousSpentMinor)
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
        // A shop the app doesn't know, and what stayed on the card: no message says what that bought.
        assertEquals(7_000L + 17_000L, summary.unsortedMinor)
        assertEquals(2, summary.unsortedPayees)
        assertEquals(0, summary.unsortedNameless)
    }

    @Test
    fun `cash flow and averages span the months asked for`() {
        val flow = Analytics.cashFlow(sample, dec, 3, "RWF")
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 11), dec), flow.map { it.month })
        assertEquals(0L, flow[0].spentMinor)
        assertEquals(50_000L, flow[1].spentMinor)
        assertEquals(450_000L - 78_772L, flow[2].netMinor)
        // Only November counts: there is nothing before it.
        assertEquals(50_000L, Analytics.average(Analytics.monthsBefore(sample, null, dec, 3, "RWF")))
        assertEquals(10_000L, Analytics.average(Analytics.monthsBefore(sample, Categories.GROCERIES.key, dec, 3, "RWF")))
        val groceries = Analytics.monthsBefore(sample, Categories.GROCERIES.key, dec.plusMonths(1), 6, "RWF")
        assertEquals(listOf(YearMonth.of(2026, 11) to 10_000L, dec to 20_000L), groceries, "no month from before the first transaction")
    }

    @Test
    fun `an average names the months it is of, and the middle one says what is usual`() {
        val all = categorize(
            txn(LocalDate.of(2026, 9, 8), 2_000, counterparty = "KIGALI FRESH MARKET LTD"),
            txn(LocalDate.of(2026, 10, 8), 700_000, counterparty = "CAFE NEZA"),
            txn(n(3), 40_000, counterparty = "CAFE NEZA"),
            txn(n(9), 4_000, counterparty = "CAFE NEZA"),
            txn(d(9), 50_000, counterparty = "CAFE NEZA"),
        )
        fun before(month: YearMonth) = Analytics.monthsBefore(all, Categories.EATING_OUT.key, month, 3, "RWF")
        val three = before(dec)
        assertEquals(listOf(9 to 0L, 10 to 700_000L, 11 to 44_000L), three.map { it.first.monthValue to it.second })
        assertEquals(248_000L, Analytics.average(three))
        // One very large payment says nothing about the next month.
        assertEquals(44_000L, Analytics.usual(three))
        // Of two the lower; nothing is known from before September.
        assertEquals(listOf(9, 10), before(YearMonth.of(2026, 11)).map { it.first.monthValue })
        assertEquals(0L, Analytics.usual(before(YearMonth.of(2026, 11))))
        assertNull(Analytics.average(before(YearMonth.of(2026, 9))))
        assertNull(Analytics.usual(before(YearMonth.of(2026, 9))))
        // Everything together.
        assertEquals(listOf(2_000L, 700_000L, 44_000L), Analytics.monthsBefore(all, null, dec, 3, "RWF").map { it.second })
    }

    @Test
    fun `a past month is compared with all of the month before`() {
        val nov = Analytics.month(sample, YearMonth.of(2026, 11), "RWF", today)
        assertFalse(nov.isCurrent)
        assertEquals(30, nov.daysElapsed)
        assertEquals(50_000L, nov.spentMinor)
        assertEquals(0L, nov.previousSpentSameDayMinor)
    }

    private fun onBinance(day: Int, rwf: Long, template: Template?, direction: Direction = Direction.DEBIT, kind: TxKind = TxKind.EXPENSE, fee: Long = 0, override: String? = null) =
        txn(d(day), rwf, template, "NOVA SHOP", direction, kind, fee = fee, wallet = Wallet.BINANCE, override = override)

    @Test
    fun `what was paid from Binance is spending, told apart, and its fees too`() {
        val month = Analytics.month(
            categorize(
                txn(d(2), 12_000, counterparty = "KIGALI FRESH MARKET LTD"),
                onBinance(4, 30_000, Template.BINANCE_CARD_PAYMENT),
                onBinance(6, 5_000, Template.BINANCE_PAY_PURCHASE, Direction.CREDIT, TxKind.REFUND).copy(counterparty = "KIVU BOOKS"),
                onBinance(9, 50_000, Template.BINANCE_WITHDRAWAL, kind = TxKind.INTERNAL_TRANSFER, fee = 1_500),
                onBinance(10, 80_000, Template.BINANCE_DEPOSIT, Direction.CREDIT, TxKind.INTERNAL_TRANSFER),
                onBinance(11, 7_000, Template.BINANCE_PAY_TRANSFER, Direction.CREDIT, TxKind.INCOME),
            ),
            dec, "RWF", today,
        )
        // 12,000 + 30,000 + the withdrawal's fee. Nothing was paid to the shop the refund is from, so it is money that came in.
        assertEquals(43_500L, month.spentMinor)
        assertEquals(31_500L, month.fromBinanceMinor)
        assertEquals(listOf(FeeLine("Fees on Binance", 1_500)), month.fees)
        assertEquals(12_000L, month.incomeMinor)
    }

    @Test
    fun `spending from Binance comes off what was saved, and income that lands there is saved`() {
        val bought = txn(d(3), 200_000, Template.MOMO_CASH_OUT, "CORNER AGENT 12", override = Categories.SAVINGS.key)
        val back = txn(d(5), 40_000, Template.MOMO_RECEIVED, "PAUL NDAYISABA", Direction.CREDIT, override = Categories.SAVINGS.key)
        val card = onBinance(6, 90_000, Template.BINANCE_CARD_PAYMENT)
        val moved = onBinance(7, 300_000, Template.BINANCE_WITHDRAWAL, kind = TxKind.INTERNAL_TRANSFER, fee = 1_000)
        val got = onBinance(8, 10_000, Template.BINANCE_PAY_TRANSFER, Direction.CREDIT, TxKind.INCOME)
        fun saved(vararg txns: Txn) = Analytics.savedIn(categorize(*txns), dec, "RWF")
        assertEquals(160_000L, saved(bought, back))
        assertEquals(70_000L, saved(bought, back, card))
        // Moving crypto to another wallet of yours costs its fee and nothing else.
        assertEquals(69_000L, saved(bought, back, card, moved))
        assertEquals(79_000L, saved(bought, back, card, moved, got))
        // More spent than put in is nothing saved.
        assertEquals(0L, saved(card))
        assertEquals(-90_000L, Analytics.netSaved(categorize(card), d(1), d(31), "RWF"))
    }
}

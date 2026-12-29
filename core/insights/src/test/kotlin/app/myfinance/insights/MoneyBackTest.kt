package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What came back is taken off the payment it came back from. Names and amounts are made up. */
class MoneyBackTest {
    private val july = YearMonth.of(2026, 7)
    private val august = YearMonth.of(2026, 8)
    private val today = LocalDate.of(2026, 9, 10)

    private fun july(day: Int) = july.atDay(day)
    private fun august(day: Int) = august.atDay(day)

    /** Money put on MTN's card, and taken off it again. */
    private fun onCard(date: LocalDate, amount: Long, time: LocalTime = LocalTime.NOON) =
        txn(date, amount, Template.MOMO_REQUEST_TO_PAY, "MOBILE MONEY RWANDA Limited", time = time)

    private fun offCard(date: LocalDate, amount: Long, time: LocalTime = LocalTime.NOON) = txn(
        date, amount, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "MOBILE MONEY RWANDA Limited", Direction.CREDIT, TxKind.REFUND,
        description = "Card offload", time = time,
    )

    private fun lunch(date: LocalDate, amount: Long) = txn(date, amount, counterparty = "BLUE LAKE CAFE", override = Categories.EATING_OUT.key)

    private fun month(all: List<Categorized>, month: YearMonth) = Analytics.month(all, month, "RWF", today)

    private fun spent(all: List<Categorized>, category: Category, month: YearMonth) =
        month(all, month).categories.firstOrNull { it.category == category }?.amountMinor ?: 0

    /** What each of them counts for, in the order they were given. */
    private fun counts(vararg txns: Txn) = categorize(*txns).map { it.countsMinor }

    @Test
    fun `what comes off a card is taken off what was put on it, in the month you did`() {
        val all = categorize(onCard(july(14), 400_000), offCard(august(3), 150_000), lunch(august(5), 9_000))
        assertEquals(250_000, spent(all, Categories.CARD_PAYMENTS, july))
        assertEquals(250_000, month(all, july).spentMinor)
        // August had no part in it: neither less than nothing, nor money that came in.
        assertEquals(0, spent(all, Categories.CARD_PAYMENTS, august))
        assertEquals(9_000, month(all, august).spentMinor)
        assertEquals(0, month(all, august).incomeMinor)
        assertTrue(month(all, august).dailySpent.all { it >= 0 })
        // Both know each other.
        val (put, taken) = all
        assertEquals(listOf(Back(taken.txn.id, taken.txn.at, 150_000)), put.back)
        assertEquals(listOf(Back(put.txn.id, put.txn.at, 150_000)), taken.back)
    }

    @Test
    fun `a payment of just that amount comes first, and after it the latest`() {
        assertEquals(listOf(0L, 50_000L, 30_000L, 0L), counts(onCard(july(1), 80_000), onCard(july(2), 50_000), onCard(july(3), 30_000), offCard(july(4), 80_000)))
        assertEquals(listOf(60_000L, 0L, 0L), counts(onCard(july(1), 80_000), onCard(july(3), 30_000), offCard(july(4), 50_000)))
        // What was paid afterwards can't have come back yet.
        assertEquals(listOf(50_000L, 80_000L, 0L), counts(onCard(july(1), 80_000), onCard(july(5), 80_000), offCard(july(4), 30_000)))
    }

    @Test
    fun `one of the same amount from long ago says nothing, nor does one from before what was just paid`() {
        assertEquals(listOf(15_000L, 45_000L, 0L), counts(onCard(july(1), 15_000), onCard(august(20), 60_000), offCard(august(25), 15_000)), "months apart")
        val nine = LocalTime.of(9, 0)
        val fivePast = LocalTime.of(9, 5)
        assertEquals(listOf(15_000L, 685_000L, 0L), counts(onCard(july(12), 15_000), onCard(july(20), 700_000, nine), offCard(july(20), 15_000, fivePast)))
        // Both paid that morning: the one of just that amount.
        assertEquals(listOf(0L, 40_000L, 0L), counts(onCard(july(20), 15_000, LocalTime.of(8, 0)), onCard(july(20), 40_000, nine), offCard(july(20), 15_000, fivePast)))
    }

    @Test
    fun `no more comes off a payment than it was, and the rest came in`() {
        val all = categorize(lunch(july(6), 10_000), back(july(7), 6_000), back(july(8), 7_000))
        assertEquals(listOf(0L, 0L, 3_000L), all.map { it.countsMinor })
        assertEquals(listOf(6_000L, 4_000L), all.first().back.map { it.minor })
        val month = month(all, july)
        assertEquals(0, month.spentMinor)
        assertEquals(3_000, month.incomeMinor)
        assertEquals(listOf(Categories.EATING_OUT to 1), month.incomeCategories.map { it.category to it.count })
        // Came back whole, so it is no place money went to, and no payment.
        assertTrue(month.places.isEmpty())
        assertTrue(month.categories.isEmpty())
    }

    private fun back(date: LocalDate, amount: Long, from: String = "BLUE LAKE CAFE", category: Category = Categories.EATING_OUT) =
        txn(date, amount, Template.MOMO_RECEIVED, from, Direction.CREDIT, override = category.key)

    @Test
    fun `a friend's share of a meal comes off the meal, when it was not long ago`() {
        val share = categorize(lunch(july(2), 40_000), lunch(july(20), 24_000), back(july(21), 12_000, from = "Aline Uwase"))
        assertEquals(listOf(40_000L, 12_000L, 0L), share.map { it.countsMinor })
        // Two months later no one can tell which meal that was.
        val late = categorize(lunch(july(2), 40_000), back(LocalDate.of(2026, 9, 4), 12_000, from = "Aline Uwase"))
        assertEquals(listOf(40_000L, 12_000L), late.map { it.countsMinor })
        assertEquals(12_000, month(late, YearMonth.of(2026, 9)).incomeMinor)
        // Someone you paid in that category as well only gives back what they got.
        val both = categorize(
            lunch(july(2), 40_000), back(july(4), 9_000, from = "Aline Uwase"),
            txn(july(3), 5_000, Template.MOMO_P2P_SENT, "Aline Uwase", override = Categories.EATING_OUT.key),
        )
        assertEquals(listOf(40_000L, 4_000L, 0L), both.map { it.countsMinor })
    }

    @Test
    fun `a transfer the bank gave back takes off that one, and no other`() {
        fun alert(date: LocalDate, line: String, direction: Direction = Direction.DEBIT, name: String = "RIVER LODGE AND TOURS") = txn(
            date, 60_000, Template.IMBANK_EMAIL_ALERT, name, direction, if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.REFUND,
            description = line, wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL,
        )
        val line = "MB EKASH TO RIVER LODGE AND TOURS PAYEE"
        val other = alert(july(3), "MB EKASH TO RIVER LODGE AND TOURS DEPOSIT")
        val failed = alert(july(2), line)
        val all = categorize(failed, other, alert(july(4), "REVERSED : $line", Direction.CREDIT))
        assertEquals(listOf(0L, 60_000L, 0L), all.map { it.countsMinor })
    }

    @Test
    fun `one person is one person, however the name is spelled`() {
        val lent = txn(july(3), 20_000, Template.MOMO_P2P_SENT, "Aline Uwase Umutoni", override = Categories.GIFTS.key)
        val back = txn(july(9), 5_000, Template.MOMO_RECEIVED, "ALINE UWASE", Direction.CREDIT, override = Categories.GIFTS.key)
        val meal = txn(july(8), 9_000, counterparty = "KIVU GIFT SHOP LTD", override = Categories.GIFTS.key)
        val sorted = Categorizer(emptyMap(), CategorizerSettings(), listOf(lent, meal, back)).categorizeAll(listOf(lent, meal, back))
        assertEquals(listOf(15_000L, 9_000L, 0L), MoneyBack.settle(sorted, SamePeople.among(listOf(lent, meal, back))).map { it.countsMinor })
    }

    @Test
    fun `betting, loans and your own money keep to their own rules`() {
        val all = listOf(
            txn(july(1), 20_000, Template.MOMO_REQUEST_TO_PAY, "KIVU BET Ltd"),
            txn(july(2), 8_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "KIVU BET Ltd", Direction.CREDIT, description = "Withdrawal"),
            txn(july(3), 30_000, Template.MOMO_P2P_SENT, "ERIC NSHUTI", override = Categories.LOANS.key),
            txn(july(5), 30_000, Template.MOMO_RECEIVED, "ERIC NSHUTI", Direction.CREDIT, override = Categories.LOANS.key),
            txn(july(6), 50_000, Template.MOMO_BANK_TRANSFER, "JEAN MUGISHA", kind = TxKind.INTERNAL_TRANSFER),
            txn(july(7), 450_000, Template.IMBANK_EMAIL_ALERT, "ACME LTD", Direction.CREDIT, wallet = Wallet.IM_BANK),
        )
        assertTrue(categorize(*all.toTypedArray()).all { it.back.isEmpty() })
        val sorted = Categorizer(emptyMap(), CategorizerSettings(), all).categorizeAll(all)
        assertSame(sorted, MoneyBack.settle(sorted))
    }

    @Test
    fun `what came back whole in USDT is whole in RWF too, whatever the rate did`() {
        fun usdt(amount: String) = BigDecimal(amount).movePointRight(6).toLong()
        fun onBinance(date: LocalDate, amount: String, direction: Direction = Direction.DEBIT) = txn(
            date, usdt(amount), Template.BINANCE_CARD_PAYMENT, "NOVA SHOP", direction, if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.REFUND,
            wallet = Wallet.BINANCE, currency = "USDT", override = Categories.SHOPPING.key,
        )
        val rates = UsdtRates(
            listOf(
                UsdtRate(BigDecimal("1450.33"), RateSource.YOUR_BUY, july(1).atStartOfDay()),
                UsdtRate(BigDecimal("1461.07"), RateSource.YOUR_BUY, july(5).atStartOfDay()),
            ),
        )
        val all = categorize(
            onBinance(july(2), "10.37"), onBinance(july(3), "20"),
            onBinance(july(6), "3.11", Direction.CREDIT), onBinance(july(7), "7.26", Direction.CREDIT), onBinance(july(8), "5", Direction.CREDIT),
        )
        assertEquals(listOf("10.37", "4.63", "0", "0", "0").map(::usdt), all.map { it.countsMinor })
        val inRwf = all.map(rates::inRwf)
        all.zip(inRwf).forEach { (own, rwf) ->
            assertEquals(own.countsMinor == 0L, rwf.countsMinor == 0L)
            assertTrue(rwf.countsMinor in 0..rwf.txn.amountMinor)
        }
        assertEquals("RWF", inRwf.first().txn.currency)
        assertEquals(0, Analytics.month(inRwf, july, "RWF", today).incomeMinor)
    }
}

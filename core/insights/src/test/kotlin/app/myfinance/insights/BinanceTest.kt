package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class BinanceTest {
    private val day = LocalDate.of(2026, 12, 19)

    private fun usdt(amount: String) = BigDecimal(amount).movePointRight(6).toLong()

    private fun binance(
        amount: String,
        direction: Direction,
        kind: TxKind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
        time: LocalTime = LocalTime.NOON,
        date: LocalDate = day,
        fee: String = "0",
    ) = txn(
        date, usdt(amount), template = null, direction = direction, kind = kind, wallet = Wallet.BINANCE,
        source = SourceChannel.MANUAL, currency = "USDT", time = time, fee = usdt(fee),
    )

    @Test
    fun `without a check the balance adds up every entry, fees included`() {
        val txns = listOf(
            binance("400", Direction.CREDIT, TxKind.INTERNAL_TRANSFER),
            binance("30", Direction.DEBIT, fee = "0.5"),
            binance("20", Direction.DEBIT),
        )
        val balance = BinanceBook.balance(txns, emptyList())
        assertEquals(usdt("349.5"), balance.usdtMinor)
        assertNull(balance.check)
        assertEquals(3, balance.entriesSince)
    }

    @Test
    fun `a check sets the balance, and only entries after it move it`() {
        val before = binance("100", Direction.DEBIT, time = LocalTime.of(9, 0))
        val after = binance("12.5", Direction.DEBIT, time = LocalTime.of(18, 0))
        val check = BalanceCheck(1, LocalDateTime.of(day, LocalTime.of(10, 0)), usdt("350"))
        val balance = BinanceBook.balance(listOf(before, after), listOf(check))
        assertEquals(usdt("337.5"), balance.usdtMinor)
        assertEquals(check, balance.check)
        assertEquals(1, balance.entriesSince)
        assertEquals(LocalDateTime.of(day, LocalTime.of(18, 0)), balance.asOf)
    }

    @Test
    fun `the newest check wins`() {
        val old = BalanceCheck(1, LocalDateTime.of(day, LocalTime.of(8, 0)), usdt("500"))
        val new = BalanceCheck(2, LocalDateTime.of(day, LocalTime.of(20, 0)), usdt("340"))
        assertEquals(usdt("340"), BinanceBook.balance(emptyList(), listOf(new, old)).usdtMinor)
    }

    @Test
    fun `a buy pairs a MoMo payment with the USDT it brought, and sets the rate`() {
        val payment = txn(day, 50_000, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12")
        val got = binance("34.25", Direction.CREDIT, TxKind.INTERNAL_TRANSFER, time = LocalTime.of(12, 5))
        val linkedPayment = payment.copy(conversionId = got.id)
        val linkedUsdt = got.copy(conversionId = payment.id)

        val buys = BinanceBook.buys(listOf(linkedPayment, linkedUsdt))
        assertEquals(1, buys.size)
        assertEquals(50_000L, buys[0].rwfMinor)
        assertEquals(Wallet.MOMO, buys[0].paidFrom)
        assertEquals(BigDecimal("1459.85"), buys[0].rate)

        val rate = BinanceBook.rate(buys, typed = null)!!
        assertEquals(RateSource.YOUR_BUY, rate.source)
        assertEquals(510_948L, BinanceBook.toRwf(usdt("350"), rate))
        assertEquals(34_250_094L, BinanceBook.toUsdtMinor(50_000, rate))
    }

    @Test
    fun `a typed rate newer than the last buy wins, an older one doesn't`() {
        val payment = txn(day, 14_500, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12")
        val got = binance("10", Direction.CREDIT, TxKind.INTERNAL_TRANSFER)
        val buys = BinanceBook.buys(listOf(payment.copy(conversionId = got.id), got.copy(conversionId = payment.id)))
        val newer = UsdtRate(BigDecimal("1500"), RateSource.TYPED, LocalDateTime.of(day.plusDays(1), LocalTime.NOON))
        val older = UsdtRate(BigDecimal("1400"), RateSource.TYPED, LocalDateTime.of(day.minusDays(1), LocalTime.NOON))
        assertEquals(BigDecimal("1500"), BinanceBook.rate(buys, newer)!!.rwfPerUsdt)
        assertEquals(BigDecimal("1450.00"), BinanceBook.rate(buys, older)!!.rwfPerUsdt)
        assertNull(BinanceBook.rate(emptyList(), null))
    }

    @Test
    fun `a payment that bought USDT is saved, not spent, unless you picked another category`() {
        val payment = txn(day, 50_000, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12")
        val got = binance("34.25", Direction.CREDIT, TxKind.INTERNAL_TRANSFER)
        val rules = mapOf(MatchKeys.of(payment)!! to Categories.CASH.key)
        val (paid, usdtIn) = TestTxns.categorize(payment.copy(conversionId = got.id), got.copy(conversionId = payment.id), rules = rules)
        assertEquals(Categories.SAVINGS, paid.category)
        assertEquals(Categories.TRANSFERS, usdtIn.category)

        val picked = TestTxns.categorize(payment.copy(conversionId = got.id, categoryOverride = Categories.SHOPPING.key)).single()
        assertEquals(Categories.SHOPPING, picked.category)
    }
}

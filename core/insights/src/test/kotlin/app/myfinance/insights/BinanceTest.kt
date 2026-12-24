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

    @Test
    fun `a sale pairs the USDT that left Binance with the money that came in for it`() {
        val sold = binance("20", Direction.DEBIT, TxKind.INTERNAL_TRANSFER, fee = "0.05")
        val received = txn(day, 29_400, template = Template.MOMO_RECEIVED, direction = Direction.CREDIT, kind = TxKind.INCOME, counterparty = "PAUL NDAYISABA")
        val sales = BinanceBook.sales(listOf(sold.copy(conversionId = received.id), received.copy(conversionId = sold.id)))
        assertEquals(1, sales.size)
        assertEquals(29_400L, sales[0].rwfMinor)
        assertEquals(usdt("20"), sales[0].usdtMinor)
        assertEquals(Wallet.MOMO, sales[0].paidTo)
        // Unlinked, there is no sale; and the sale is not a buy.
        assertEquals(0, BinanceBook.sales(listOf(sold, received)).size)
        assertEquals(0, BinanceBook.buys(listOf(sold.copy(conversionId = received.id), received.copy(conversionId = sold.id))).size)
    }

    @Test
    fun `a sale paid in parts is worth all of them`() {
        val sold = binance("200", Direction.DEBIT, TxKind.INTERNAL_TRANSFER)
        val parts = listOf(120_000L, 176_000L).mapIndexed { i, amount ->
            txn(day, amount, template = Template.MOMO_RECEIVED, direction = Direction.CREDIT, counterparty = "PAUL NDAYISABA", time = LocalTime.of(13, 2 + i))
                .copy(conversionId = sold.id)
        }
        val all = parts + sold.copy(conversionId = parts[0].id)
        val sale = BinanceBook.sales(all).single()
        assertEquals(296_000L, sale.rwfMinor)
        assertEquals(parts.map { it.id }, sale.paymentIds)
        assertEquals(listOf(Categories.SAVINGS, Categories.SAVINGS), TestTxns.categorize(*parts.toTypedArray()).map { it.category })
    }

    @Test
    fun `before the first check the balance follows back from it`() {
        val check = BalanceCheck(-1, LocalDateTime.of(day, LocalTime.of(18, 0)), usdt("300"), synced = true)
        val entries = listOf(
            binance("120", Direction.CREDIT, TxKind.INTERNAL_TRANSFER, time = LocalTime.of(9, 0)).copy(at = LocalDateTime.of(day.minusDays(1), LocalTime.NOON)),
            binance("20", Direction.DEBIT, TxKind.INTERNAL_TRANSFER, fee = "0.5", time = LocalTime.of(9, 0)),
        )
        val days = BinanceBook.daily(entries, listOf(check), day.minusDays(3), day.plusDays(1))
        assertEquals(listOf(usdt("200.5"), usdt("200.5"), usdt("320.5"), usdt("300"), usdt("300")), days)
        // More went in than is there now: some left unseen, and there was never less than nothing.
        assertEquals(0L, BinanceBook.daily(entries, listOf(check.copy(balanceMinor = usdt("50"))), day.minusDays(3), day.minusDays(3)).single())
    }

    @Test
    fun `money from selling USDT is your savings coming back, not income`() {
        val sold = binance("20", Direction.DEBIT, TxKind.INTERNAL_TRANSFER)
        val received = txn(day, 29_400, template = Template.MOMO_RECEIVED, direction = Direction.CREDIT, kind = TxKind.INCOME, counterparty = "PAUL NDAYISABA")
        val (back) = TestTxns.categorize(received.copy(conversionId = sold.id))
        assertEquals(Categories.SAVINGS, back.category)
        assertEquals(CategoryType.TRANSFER, back.category.type)
        val (plain) = TestTxns.categorize(received)
        assertEquals(CategoryType.INCOME, plain.category.type)
    }

    @Test
    fun `the rate from your latest P2P order wins over an older buy and over a buy at the same moment`() {
        val at = LocalDateTime.of(day, LocalTime.NOON)
        val payment = txn(day, 14_610, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12")
        val got = binance("10", Direction.CREDIT, TxKind.INTERNAL_TRANSFER)
        val buys = BinanceBook.buys(listOf(payment.copy(conversionId = got.id), got.copy(conversionId = payment.id)))
        val sameTime = UsdtRate(BigDecimal("1460"), RateSource.P2P, at)
        assertEquals(RateSource.P2P, BinanceBook.rate(buys, sameTime)!!.source)
        val later = UsdtRate(BigDecimal("1470"), RateSource.P2P, at.plusDays(1))
        assertEquals(BigDecimal("1470"), BinanceBook.rate(buys, later)!!.rwfPerUsdt)
        val earlier = UsdtRate(BigDecimal("1440"), RateSource.P2P, at.minusDays(1))
        assertEquals(RateSource.YOUR_BUY, BinanceBook.rate(buys, earlier)!!.source)
    }

    @Test
    fun `a synced balance is a check like any other and entries after it move it`() {
        val synced = BalanceCheck(-1, LocalDateTime.of(day, LocalTime.of(10, 30)), usdt("300"), synced = true)
        val typedBefore = BalanceCheck(1, LocalDateTime.of(day, LocalTime.of(8, 0)), usdt("250"))
        val spentAfter = binance("12.5", Direction.DEBIT, time = LocalTime.of(14, 0))
        val spentBefore = binance("5", Direction.DEBIT, time = LocalTime.of(9, 0))
        val balance = BinanceBook.balance(listOf(spentAfter, spentBefore), listOf(typedBefore, synced))
        assertEquals(usdt("287.5"), balance.usdtMinor)
        assertEquals(true, balance.check?.synced)
        assertEquals(1, balance.entriesSince)
    }

    private fun rate(rwf: String, on: LocalDate) = UsdtRate(BigDecimal(rwf), RateSource.P2P, on.atStartOfDay())

    @Test
    fun `what you pay counts in RWF at the rate of its time`() {
        val rates = UsdtRates(listOf(rate("1500", day.plusDays(5)), rate("1400", day.minusDays(10)), rate("1450", day.minusDays(1))))
        assertEquals(BigDecimal("1450"), rates.at(day.atStartOfDay())!!.rwfPerUsdt)
        assertEquals(BigDecimal("1400"), rates.at(day.minusDays(2).atStartOfDay())!!.rwfPerUsdt)
        assertEquals(BigDecimal("1500"), rates.at(day.plusDays(9).atStartOfDay())!!.rwfPerUsdt)
        // Before the first one known, that one is the closest.
        assertEquals(BigDecimal("1400"), rates.at(day.minusDays(60).atStartOfDay())!!.rwfPerUsdt)

        val (paid) = TestTxns.categorize(binance("20", Direction.DEBIT, fee = "0.2"))
        val inRwf = rates.inRwf(paid)
        assertEquals(29_000L, inRwf.txn.amountMinor)
        assertEquals(290L, inRwf.txn.feeMinor)
        assertEquals("RWF", inRwf.txn.currency)
        assertEquals(paid.category, inRwf.category)
    }

    @Test
    fun `without a rate, or on another account, nothing is turned into RWF`() {
        val (paid) = TestTxns.categorize(binance("20", Direction.DEBIT))
        assertEquals(paid, UsdtRates.NONE.inRwf(paid))
        assertNull(UsdtRates(listOf(rate("0", day))).at(day.atStartOfDay()))
        val (momo) = TestTxns.categorize(txn(day, 5_000, counterparty = "NOVA SHOP"))
        assertEquals(momo, UsdtRates(listOf(rate("1450", day))).inRwf(momo))
    }

    @Test
    fun `your buys and sales give the rates, with the latest one typed in or read`() {
        val payment = txn(day.minusDays(20), 28_000, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12")
        val got = binance("20", Direction.CREDIT, TxKind.INTERNAL_TRANSFER, date = day.minusDays(20))
        val sold = binance("10", Direction.DEBIT, TxKind.INTERNAL_TRANSFER, date = day.minusDays(4))
        val received = txn(day.minusDays(4), 14_700, template = Template.MOMO_RECEIVED, direction = Direction.CREDIT, counterparty = "PAUL NDAYISABA")
        val rates = UsdtRates.of(
            listOf(payment.copy(conversionId = got.id), got.copy(conversionId = payment.id), sold.copy(conversionId = received.id), received.copy(conversionId = sold.id)),
            rate("1490", day),
        )
        assertEquals(BigDecimal("1400.00"), rates.at(day.minusDays(10).atStartOfDay())!!.rwfPerUsdt)
        assertEquals(BigDecimal("1470.00"), rates.at(day.minusDays(2).atStartOfDay())!!.rwfPerUsdt)
        assertEquals(BigDecimal("1490"), rates.at(day.plusDays(1).atStartOfDay())!!.rwfPerUsdt)
    }
}

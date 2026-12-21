package app.myfinance.data

import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.insights.RateSource
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.binance.BinanceUi
import app.myfinance.ui.binance.BuyUi
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import kotlin.math.roundToInt

/** The Binance wallet and the one total, on the made-up half year the screenshots use. */
class BinanceStateTest {
    private val data = SampleData
    private val state = data.binanceState

    @Test
    fun `the balance starts from what you read in the Binance app and takes off what came after`() {
        // Read on 18 December: 301.42 USDT. A 12.50 card payment on the 20th; earlier entries are already in it.
        assertEquals(288_920_000L, state.balance.usdtMinor)
        assertEquals(1, state.balance.entriesSince)
        assertEquals(301_420_000L, state.balance.check?.balanceMinor)
    }

    @Test
    fun `the rate comes from the buy, and the balance is worth that in RWF`() {
        val buy = state.buys.single()
        assertEquals(data.usdtPayment.id, buy.paymentId)
        assertEquals(Wallet.MOMO, buy.paidFrom)
        assertEquals(0, BigDecimal("1460").compareTo(buy.rate))
        assertEquals(RateSource.YOUR_BUY, state.rate?.source)
        // 288.92 × 1,460 = 421,823.2
        assertEquals(421_823L, state.rwfMinor)
        assertEquals("1,460", BinanceUi.rateNumber(state.rate!!.rwfPerUsdt))
    }

    @Test
    fun `money that bought USDT counts as saved, not spent`() {
        val row = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:usdt-buy" }
        assertEquals(Categories.SAVINGS, row.categorized.category)
        assertEquals(CategorySource.AUTO, row.categorized.source)
        // Without the link the same payment to a person is ordinary spending.
        val unlinked = AnalyticsRepository.build(
            data.transactions + data.usdtPayment.copy(conversionId = null), data.wallets, data.rules, settings = data.settings,
        ).rows.first { it.entity.dedupKey == "sample:usdt-buy" }
        assertEquals(app.myfinance.insights.CategoryType.SPENDING, unlinked.categorized.category.type)
    }

    @Test
    fun `a savings cash-out waits for its USDT and the linked payment does not`() {
        assertEquals(listOf("sample:savings"), state.waiting.map { it.entity.dedupKey })
        val offered = state.payments.map { it.entity }
        assertFalse(offered.any { it.dedupKey == "sample:usdt-buy" })
        // Savings first, then cash-outs; never own transfers, loans, the overdraft or Binance itself.
        assertEquals("sample:savings", offered.first().dedupKey)
        assertEquals(Template.MOMO_CASH_OUT, offered[1].template)
        val rows = state.payments
        assertTrue(rows.none { it.categorized.category.key == Categories.TRANSFERS.key || it.categorized.category.key == Categories.LOANS.key })
        assertTrue(rows.all { it.wallet.type == Wallet.MOMO || it.wallet.type == Wallet.IM_BANK })
    }

    @Test
    fun `a buy suggests the USDT a payment gets at the rate`() {
        assertEquals("41.1", BuyUi.suggestion(60_000, BigDecimal("1460")))
        assertEquals("", BuyUi.suggestion(60_000, null))
    }

    @Test
    fun `the total adds MoMo, I&M and Binance, and each account shows its share`() {
        val bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null)
        val home = HomeStateBuilder.build(
            data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset, bank = bank, binance = state,
        )
        val momo = data.summaries.first { it.wallet.type == Wallet.MOMO }.balanceMinor!!
        val im = data.summaries.first { it.wallet.type == Wallet.IM_BANK }.balanceMinor!!
        assertEquals(momo + im + 421_823L, home.totalMinor)
        assertEquals(listOf(Wallet.MOMO, Wallet.IM_BANK, Wallet.BINANCE), home.shares.map { it.type })
        val binanceCard = home.wallets.first { it.type == Wallet.BINANCE }
        assertEquals((421_823 * 100.0 / (momo + im + 421_823)).roundToInt(), binanceCard.sharePercent)
        val shares = home.wallets.mapNotNull { it.sharePercent }.sum()
        assertTrue("shares add up to $shares%", shares in 99..101)
        assertTrue(home.totalNote, home.totalNote.startsWith("MoMo + I&M + Binance"))
    }

    @Test
    fun `without a rate Binance stays out of the total and says why`() {
        val noRate = state.copy(rate = null, rwfMinor = null)
        val home = HomeStateBuilder.build(
            data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
            bank = BankLink("sample.owner@example.com", 0, null), binance = noRate,
        )
        val momo = data.summaries.first { it.wallet.type == Wallet.MOMO }.balanceMinor!!
        val im = data.summaries.first { it.wallet.type == Wallet.IM_BANK }.balanceMinor!!
        assertEquals(momo + im, home.totalMinor)
        assertTrue(home.totalNote, home.totalNote.contains("Binance needs a rate"))
        assertNull(home.wallets.first { it.type == Wallet.BINANCE }.sharePercent)
        assertEquals("Tap to set the USDT rate", home.wallets.first { it.type == Wallet.BINANCE }.note)
    }

    @Test
    fun `the I&M card says it is reading again only until that has happened`() {
        val summaries = data.summaries.map { if (it.wallet.type == Wallet.IM_BANK) it.copy(balanceMinor = null, balanceAt = null) else it }
        fun note(bank: BankLink) = HomeStateBuilder.build(summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset, bank = bank, binance = state)
            .wallets.first { it.type == Wallet.IM_BANK }.note
        val bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null, missingDetails = 197)
        assertEquals("Reading your alerts again for the balance…", note(bank))
        assertEquals("Your alerts don't state a balance yet", note(bank.copy(detailsReread = true)))
        assertTrue(HomeStateBuilder.build(summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset, bank = bank, binance = state).totalNote.contains("I&M not in yet"))
    }
}

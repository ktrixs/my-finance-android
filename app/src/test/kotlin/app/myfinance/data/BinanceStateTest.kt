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

    @Test
    fun `with Binance connected the balance starts from the last sync, and the rate from the last P2P order`() {
        val synced = data.binanceSyncedState
        assertEquals(296_400_000L, synced.balance.usdtMinor)
        assertTrue(synced.balance.check!!.synced)
        assertEquals(0, synced.balance.entriesSince)
        assertEquals(RateSource.P2P, synced.rate?.source)
        // 296.40 × 1,465 = 434,226
        assertEquals(434_226L, synced.rwfMinor)
        assertEquals(listOf("BINANCE:p2p:22874120055501"), synced.unmatched.map { it.entity.dedupKey })
        // What the syncs read never shows (or can be removed) as a check you typed.
        assertEquals(listOf(1L), synced.checks.map { it.id })
        assertEquals(3, synced.allChecks.size)

        val ui = BinanceUi.build(synced, data.today)
        assertTrue(ui.connected)
        assertEquals("Synced with Binance today 10:32", ui.freshness)
        assertEquals("Funding 280.12 · Spot 8.80 · Earn 7.48", ui.walletsLine)
        assertEquals("From your P2P order on 19 Dec", ui.rateSource)
        assertEquals("The last sync read 3 P2P orders: 2 went with a MoMo or I&M payment.", ui.syncInfo)
        assertEquals(listOf(data.syncedBuy.id), ui.unmatched.map { it.id })
    }

    @Test
    fun `a synced P2P buy is titled by what it did and says where it came from`() {
        val row = data.syncedLedger.rows.first { it.id == data.syncedBuy.id }
        assertEquals("Bought on P2P", app.myfinance.ui.TxText.title(row.entity))
        assertEquals("Binance P2P, synced", app.myfinance.ui.TxText.source(row.entity.source))
        assertEquals(Categories.TRANSFERS, row.categorized.category)
    }

    @Test
    fun `once disconnected, what the syncs read no longer stands for the balance`() {
        val balances = listOf(app.myfinance.data.settings.SyncedBalance(1_766_300_000_000, 296_400_000))
        val connected = BinanceSettings.of(app.myfinance.data.settings.AppSettings(binanceKeyHint = "\u2026Q7x2", binanceBalances = balances))
        assertEquals(balances, connected.synced)
        val gone = BinanceSettings.of(app.myfinance.data.settings.AppSettings(binanceKeyHint = null, binanceBalances = balances))
        assertNull(gone.link)
        assertEquals(emptyList<app.myfinance.data.settings.SyncedBalance>(), gone.synced)
    }
}

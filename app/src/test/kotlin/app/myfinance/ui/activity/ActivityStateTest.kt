package app.myfinance.ui.activity

import app.myfinance.insights.UsdtRates
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.components.TxItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What Activity lists and adds up when some of it was paid from Binance, on the made-up half year the screenshots use. */
class ActivityStateTest {
    private val data = SampleData
    private val ledger = data.cardLedger()

    private fun state(wallet: WalletFilter = WalletFilter.BINANCE, flow: FlowFilter = FlowFilter.ALL, query: String = "") =
        ActivityStateBuilder.build(ledger, data.wallets, query, wallet, flow, data.today)

    private fun ActivityUiState.item(title: String): TxItem = days.flatMap { it.items }.first { it.title == title }

    @Test
    fun `a payment from Binance shows USDT, and what it counts for in RWF`() {
        val shop = state().item("Kamaliza Trading")
        assertEquals("USDT", shop.currency)
        assertEquals(-24_500_000L, shop.signedMinor)
        assertEquals(35_770L, shop.rwfMinor)
        assertNull("moving crypto is neither", state().item("To another wallet").rwfMinor)
        assertNull("RWF needs no second figure", state(WalletFilter.MOMO).days.first().items.first().rwfMinor)
    }

    @Test
    fun `the day's spending has what Binance paid`() {
        fun spentOn18(wallet: WalletFilter) = state(wallet).days.first { it.date.dayOfMonth == 18 && it.date.monthValue == 12 }.spentMinor
        assertEquals(35_770L, spentOn18(WalletFilter.BINANCE))
        assertEquals(spentOn18(WalletFilter.MOMO) + 35_770, spentOn18(WalletFilter.ALL))
    }

    @Test
    fun `what a search finds adds up over MoMo and Binance`() {
        val found = state(WalletFilter.ALL, query = "kamaliza")
        val onMomo = state(WalletFilter.MOMO, query = "kamaliza")
        assertEquals(onMomo.count + 1, found.count)
        assertEquals(onMomo.outMinor + 35_770, found.outMinor)
    }

    @Test
    fun `betting adds up as the rows say it, what went in under out and what came back under in`() {
        fun betting(query: String, flow: FlowFilter = FlowFilter.ALL) =
            ActivityStateBuilder.build(data.bettingLedger, data.wallets, query, WalletFilter.MOMO, flow, data.today)
        val all = betting("betting")
        assertEquals(18, all.count)
        assertEquals(132_000L, all.outMinor)
        assertEquals(100_500L, all.inMinor)
        assertEquals(132_000L to 0L, betting("betting", FlowFilter.OUT).let { it.outMinor to it.inMinor })
        assertEquals(0L to 100_500L, betting("betting", FlowFilter.IN).let { it.outMinor to it.inMinor })
        // A day with a bet of 10,000 and 2,000 back says 10,000 went out, over the rows that say so.
        assertEquals(10_000L, all.days.first().spentMinor)
        val withRest = ActivityStateBuilder.build(data.bettingLedger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today)
        val without = ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today)
        fun ActivityUiState.spentOn19() = days.first { it.date.dayOfMonth == 19 && it.date.monthValue == 12 }.spentMinor
        assertEquals(without.spentOn19() + 10_000, withRest.spentOn19())
    }

    @Test
    fun `an account asked for from Home is the one the list opens on`() {
        assertEquals(WalletFilter.ALL, WalletFilter.of(null))
        assertEquals(WalletFilter.MOMO, WalletFilter.of(Wallet.MOMO))
        assertEquals("the overdraft is MoMo's", WalletFilter.MOMO, WalletFilter.of(Wallet.MOMO_ADVANCE))
        assertEquals(WalletFilter.IM_BANK, WalletFilter.of(Wallet.IM_BANK))
        assertEquals(WalletFilter.MOKASH, WalletFilter.of(Wallet.MOKASH))
        assertEquals(WalletFilter.BINANCE, WalletFilter.of(Wallet.BINANCE))
    }

    @Test
    fun `without a rate, USDT is in no RWF total`() {
        val rows = ledger.rows.map { it.copy(inRwf = UsdtRates.NONE.inRwf(it.categorized)) }
        val state = ActivityStateBuilder.build(ledger.copy(rows = rows), data.wallets, "", WalletFilter.BINANCE, FlowFilter.OUT, data.today)
        assertEquals(0L, state.outMinor)
        assertNull(state.item("Kamaliza Trading").rwfMinor)
    }
}

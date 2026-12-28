package app.myfinance.ui.activity

import app.myfinance.insights.UsdtRates
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.incomeMinor
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `the last two weeks say for each day what the list does`() {
        for (wallet in listOf(WalletFilter.ALL, WalletFilter.MOMO, WalletFilter.BINANCE)) {
            val state = state(wallet)
            assertEquals((13L downTo 0).map(data.today::minusDays), state.lastDays.map { it.date })
            for (day in state.lastDays) assertEquals("$wallet on ${day.date}", state.days.firstOrNull { it.date == day.date }?.spentMinor ?: 0, day.minor)
        }
        assertTrue(state(WalletFilter.ALL).lastDays.any { it.minor > 0 })
    }

    @Test
    fun `where only money in is listed, the last two weeks are of that`() {
        val first = data.today.minusDays(13)
        val came = ledger.rows.filter { it.categorized.txn.date in first..data.today }.sumOf { it.incomeMinor() }
        assertTrue(came > 0)
        assertEquals(came, state(WalletFilter.ALL, FlowFilter.IN).lastDays.sumOf { it.minor })
    }

    @Test
    fun `money moved between two accounts that both list it counts once`() {
        fun moves(today: LocalDate) = ActivityStateBuilder.build(ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.MOVES, today)
        val both = moves(data.today).days.firstOrNull { day ->
            val rwf = day.items.filter { it.currency == "RWF" }
            rwf.size == 2 && rwf.sumOf { it.signedMinor } == 0L
        }
        assertNotNull("a day with nothing but one of them", both)
        assertEquals(both!!.items.maxOf { it.signedMinor }, moves(today = both.date).lastDays.last().minor)
    }
}

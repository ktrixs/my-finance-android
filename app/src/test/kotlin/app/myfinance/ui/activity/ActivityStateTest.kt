package app.myfinance.ui.activity

import app.myfinance.data.AnalyticsRepository
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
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
    fun `what has no category yet is a filter of its own, counted in the account and the search`() {
        assertEquals(6, state(WalletFilter.MOMO).toSort)
        assertEquals(8, state(WalletFilter.ALL).toSort)
        val toSort = state(WalletFilter.ALL, FlowFilter.TO_SORT)
        assertEquals(8 to 8, toSort.count to toSort.toSort)
        assertEquals(ledger.rows.filter { it.unsorted }.map { it.id }, toSort.days.flatMap { it.items }.map { it.id })
        assertEquals(4, state(WalletFilter.MOMO, FlowFilter.TO_SORT, "kamaliza").count)
        assertEquals("the pill says how many there are, whatever is listed", 8, state(WalletFilter.ALL, FlowFilter.IN).toSort)
    }

    @Test
    fun `each payee is asked about once, at the newest payment that is listed`() {
        fun asked(flow: FlowFilter, query: String = "") = state(WalletFilter.MOMO, flow, query).days.flatMap { it.items }.filter { it.ask != null }.map { it.title }
        assertEquals(listOf("Kamaliza Trading", "Inzozi Ltd"), asked(FlowFilter.TO_SORT))
        assertEquals(listOf("Kamaliza Trading", "Inzozi Ltd"), asked(FlowFilter.ALL))
        assertEquals(listOf("Inzozi Ltd"), asked(FlowFilter.ALL, "inzozi"))
    }

    @Test
    fun `a payment that was just filed stays among those to sort, with its way back`() {
        val row = data.ledger.rows.first { it.unsorted }
        val sorted = data.ledger.copy(rows = data.ledger.rows.filter { !it.unsorted } + row.copy(categorized = row.categorized.copy(category = Categories.GROCERIES, source = CategorySource.RULE)))
        fun toSort(vararg justFiled: Long) = ActivityStateBuilder.build(sorted, data.wallets, "", WalletFilter.ALL, FlowFilter.TO_SORT, data.today, justFiled.toSet())
        assertEquals(0 to 0, toSort().run { count to toSort })
        assertEquals("listed, but no longer to be sorted", 1 to 0, toSort(row.id).run { count to toSort })
        assertNull(toSort(row.id).days.single().items.single().ask)
    }

    @Test
    fun `a search says whose name it finds, for the page of everything there`() {
        fun names(query: String, flow: FlowFilter = FlowFilter.ALL) = state(WalletFilter.ALL, flow, query).names.map { it.name }
        assertEquals(listOf("Hillview Market"), names("hillv"))
        assertEquals("in any order", listOf("Sandrine Uwera"), names("uwera san"))
        assertEquals("one letter is in too many", emptyList<String>(), names("h"))
        assertEquals("what a payment is filed under is no name", emptyList<String>(), names("groceries"))
        assertEquals("whatever kind of payment is listed", listOf("Hillview Market"), names("hillv", FlowFilter.IN))
        val co = names("co")
        assertEquals("whose word begins like that goes first", setOf("Fresh Corner", "City Cab Co") to "Jean Bosco Niyonzima", co.take(2).toSet() to co.last())
        assertEquals("the best three", 3, names("an").size)
    }

    @Test
    fun `a shop is found by its code too`() {
        val coded = data.transactions.map { if (it.counterparty == "Hillview Market") it.copy(counterparty = "HILLVIEW MARKET 052341") else it }
        val withCodes = AnalyticsRepository.build(coded, data.wallets, data.rules, settings = data.settings)
        val found = ActivityStateBuilder.build(withCodes, data.wallets, "0523", WalletFilter.ALL, FlowFilter.ALL, data.today).names.single()
        assertEquals("All payments to Hillview Market", found.title)
        assertEquals(coded.count { it.counterparty == "HILLVIEW MARKET 052341" }, withCodes.byPayee.getValue(found.payee).size)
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

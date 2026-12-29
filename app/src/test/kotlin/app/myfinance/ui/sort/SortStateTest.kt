package app.myfinance.ui.sort

import app.myfinance.insights.Categories
import app.myfinance.insights.UsdtRates
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.components.TxItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** Payees the app can't place, on the made-up half year the screenshots use. */
class SortStateTest {
    private val data = SampleData

    @Test
    fun `a payee paid from both MoMo and Binance is one, added up in RWF`() {
        val payee = SortStateBuilder.build(data.cardLedger(), data.today).payees.single { it.matchKey == "n:KAMALIZA TRADING" }
        val onMomo = SortStateBuilder.build(data.ledger, data.today).payees.single { it.matchKey == "n:KAMALIZA TRADING" }
        assertEquals("RWF", payee.currency)
        assertEquals(onMomo.count + 1, payee.count)
        // 24.50 USDT at 1,460.
        assertEquals(onMomo.totalMinor + 35_770, payee.totalMinor)
    }

    @Test
    fun `without a rate payees on Binance come last, in USDT`() {
        val rows = data.cardLedger().rows.filter { it.entity.currency == "USDT" || it.entity.counterparty == "Inzozi Ltd" }
            .map { it.copy(inRwf = UsdtRates.NONE.inRwf(it.categorized)) }
        val payees = SortStateBuilder.build(data.cardLedger().copy(rows = rows), data.today).payees
        assertEquals(listOf("RWF", "USDT", "USDT"), payees.map { it.currency })
        assertEquals(listOf(24_500_000L, 11_990_000L), payees.drop(1).map { it.totalMinor })
    }

    @Test
    fun `a payment that names nobody is listed too, and sorted by itself`() {
        val counted = data.countedByYou
        val page = SortStateBuilder.build(data.untoldLedger(counted), data.today)
        val item = page.nameless.single()
        assertEquals(counted.id, item.id)
        assertEquals("Left without an alert", item.title)
        assertEquals("Its answer goes for it alone", null, item.ask!!.payee)
        assertEquals(SortStateBuilder.build(data.untoldLedger(), data.today).payees, page.payees)
        // Once it is filed it stays for as long as that can be taken back.
        val filed = data.untoldLedger(counted.copy(categoryKey = Categories.HOME_RENT.key))
        assertEquals(emptyList<TxItem>(), SortStateBuilder.build(filed, data.today).nameless)
        assertEquals(listOf(counted.id), SortStateBuilder.build(filed, data.today, justFiled = setOf(counted.id)).nameless.map { it.id })
    }
}

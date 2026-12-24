package app.myfinance.ui.sort

import app.myfinance.insights.UsdtRates
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Test

/** Payees the app can't place, on the made-up half year the screenshots use. */
class SortStateTest {
    private val data = SampleData

    @Test
    fun `a payee paid from both MoMo and Binance is one, added up in RWF`() {
        val payee = SortStateBuilder.build(data.cardLedger()).payees.single { it.matchKey == "n:KAMALIZA TRADING" }
        val onMomo = SortStateBuilder.build(data.ledger).payees.single { it.matchKey == "n:KAMALIZA TRADING" }
        assertEquals("RWF", payee.currency)
        assertEquals(onMomo.count + 1, payee.count)
        // 24.50 USDT at 1,460.
        assertEquals(onMomo.totalMinor + 35_770, payee.totalMinor)
    }

    @Test
    fun `without a rate payees on Binance come last, in USDT`() {
        val rows = data.cardLedger().rows.filter { it.entity.currency == "USDT" || it.entity.counterparty == "Inzozi Ltd" }
            .map { it.copy(inRwf = UsdtRates.NONE.inRwf(it.categorized)) }
        val payees = SortStateBuilder.build(data.cardLedger().copy(rows = rows)).payees
        assertEquals(listOf("RWF", "USDT", "USDT"), payees.map { it.currency })
        assertEquals(listOf(24_500_000L, 11_990_000L), payees.drop(1).map { it.totalMinor })
    }
}

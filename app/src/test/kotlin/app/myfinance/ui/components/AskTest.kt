package app.myfinance.ui.components

import app.myfinance.data.LedgerRow
import app.myfinance.insights.Categories
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a list asks what a payment was for, and what filing it does to the others, on the made-up half year. */
class AskTest {
    private val data = SampleData
    private val ledger = data.ledger

    /** Newest first. */
    private val toKamaliza = ledger.rows.filter { it.entity.counterparty == "Kamaliza Trading" }

    /** Its message says only what was paid. */
    private fun LedgerRow.namesNoOne() = copy(categorized = categorized.copy(matchKey = null))

    @Test
    fun `a list asks once about each payee, at the newest payment to them`() {
        val asks = ledger.asks(ledger.rows, data.today)
        assertEquals(setOf("Kamaliza Trading", "Inzozi Ltd"), asks.values.map { it.payee }.toSet())
        assertEquals(2, asks.size)
        val ask = asks.getValue(toKamaliza.first().id)
        assertEquals("Kamaliza Trading", ask.payee)
        assertEquals("Sat 19 Dec, 17:11", ask.paidAt)
        assertEquals(3, ask.likely.size)
    }

    @Test
    fun `a list without the newest payment asks at the newest it has`() {
        val listed = ledger.rows.filter { it.id != toKamaliza.first().id }
        val asks = ledger.asks(listed, data.today)
        assertFalse(toKamaliza.first().id in asks)
        assertTrue(toKamaliza[1].id in asks)
    }

    @Test
    fun `payments that name no one are asked about one by one`() {
        val rows = toKamaliza.map { it.namesNoOne() }
        val asks = ledger.copy(rows = rows).asks(rows, data.today)
        assertEquals(rows.map { it.id }.toSet(), asks.keys)
        assertTrue(asks.values.all { it.payee == null })
    }

    @Test
    fun `what has a category isn't asked about`() {
        assertTrue(ledger.rows.filter { !it.unsorted }.all { ledger.ask(it, data.today) == null })
        assertNull(ledger.ask(ledger.rows.first { it.categorized.category == Categories.SALARY }, data.today))
    }

    @Test
    fun `filing one says how many went along`() {
        fun says(row: LedgerRow, everyTime: Boolean = true) = JustFiled.of(ledger, row, Categories.GROCERIES, everyTime).says
        assertEquals(4, toKamaliza.size)
        assertEquals("Filed, and the 3 before too", says(toKamaliza.first()))
        assertEquals("some of them came after it", "Filed, and the 3 others too", says(toKamaliza[1]))
        assertEquals("Filed, and the one before too", says(ledger.rows.first { it.entity.counterparty == "Inzozi Ltd" }))
        assertEquals("Filed, and the other one too", says(ledger.rows.last { it.entity.counterparty == "Inzozi Ltd" }))
        assertEquals("Filed, only this one", says(toKamaliza.first(), everyTime = false))
        assertEquals("there is no one to go along with", "Filed, only this one", says(toKamaliza.first().namesNoOne()))
        val alone = ledger.copy(rows = ledger.rows - toKamaliza.drop(1).toSet())
        assertEquals("Filed, and the next ones too", JustFiled.of(alone, toKamaliza.first(), Categories.GROCERIES, everyTime = true).says)
    }

    @Test
    fun `those you picked a category for keep it, and aren't counted`() {
        val picked = toKamaliza[2].let { it.copy(entity = it.entity.copy(categoryKey = Categories.GIFTS.key)) }
        val rows = ledger.rows.map { if (it.id == picked.id) picked else it }
        assertEquals("Filed, and the 2 before too", JustFiled.of(ledger.copy(rows = rows), toKamaliza.first(), Categories.GROCERIES, everyTime = true).says)
    }
}

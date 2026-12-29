package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** MoMo writes a shop's code behind its name, and a supermarket has one at every till. */
class ShopNamesTest {
    private val day = LocalDate.of(2026, 12, 10)

    @Test
    fun `the code behind a name is not part of it`() {
        assertEquals("KAMALIZA TRADING", ShopNames.withoutCode("KAMALIZA TRADING 05234"))
        assertEquals("05234", ShopNames.codeIn("KAMALIZA TRADING 05234"))
        assertEquals("Kamaliza Trading", Names.payee(txn(day, 2_000, counterparty = "KAMALIZA TRADING 05234")))
        // Too short for a code, or no name at all.
        assertNull(ShopNames.codeIn("STUDIO 54"))
        assertNull(ShopNames.codeIn("05234"))
        assertEquals("STUDIO 54", ShopNames.withoutCode("STUDIO 54"))
    }

    @Test
    fun `every till of a shop is the same shop, but two people with the same first name are two`() {
        assertEquals("n:HILLVIEW MARKET", MatchKeys.of(txn(day, 2_000, counterparty = "HILLVIEW MARKET 052341")))
        assertEquals("n:HILLVIEW MARKET", MatchKeys.of(txn(day, 2_000, counterparty = "HILLVIEW MARKET 052342")))
        assertEquals("n:EMMANUEL 02111", MatchKeys.of(txn(day, 2_000, counterparty = "EMMANUEL 02111")))
        assertEquals("n:EMMANUEL 02112", MatchKeys.of(txn(day, 2_000, counterparty = "EMMANUEL 02112")))
        assertEquals("n:HILLVIEW MARKET", MatchKeys.withoutCode("n:HILLVIEW MARKET 052341"))
        assertEquals("n:EMMANUEL 02111", MatchKeys.withoutCode("n:EMMANUEL 02111"))
        assertEquals("d:RENT", MatchKeys.withoutCode("d:RENT"))
    }

    @Test
    fun `a rule from when every till was a payee of its own goes on for the whole shop`() {
        val tills = arrayOf(txn(day, 2_000, counterparty = "HILLVIEW CORNER 052341"), txn(day, 3_000, counterparty = "HILLVIEW CORNER 052342"))
        assertEquals(listOf(Categories.OTHER, Categories.OTHER), categorize(*tills).map { it.category })
        val old = linkedMapOf("n:HILLVIEW CORNER 052341" to Categories.SHOPPING.key, "n:HILLVIEW CORNER 052349" to Categories.GROCERIES.key)
        assertEquals(listOf(Categories.GROCERIES, Categories.GROCERIES), categorize(*tills, rules = old).map { it.category })
        // One made since is for the shop itself, and counts.
        val since = linkedMapOf("n:HILLVIEW CORNER" to Categories.EATING_OUT.key) + old
        assertEquals(listOf(Categories.EATING_OUT, Categories.EATING_OUT), categorize(*tills, rules = since).map { it.category })
    }

    @Test
    fun `a list names the code only where two are called alike`() {
        val places = Analytics.places(
            categorize(
                txn(day, 9_000, counterparty = "HILLVIEW MARKET 052341"),
                txn(day, 4_000, counterparty = "EMMANUEL 02111"),
                txn(day, 2_000, counterparty = "EMMANUEL 02112"),
            ),
        )
        assertEquals(listOf("Hillview Market" to null, "Emmanuel" to "02111", "Emmanuel" to "02112"), places.map { it.name to it.code })
    }
}

package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SamePeopleTest {
    private val day = LocalDate.of(2026, 12, 10)

    @Test
    fun `every spelling of a name leads to the fullest one`() {
        val people = SamePeople(listOf("n:UWERA S", "n:SANDRINE UWERA", "n:UWERA SANDRINE", "n:SANDRINE UWERA MARIE", "n:PATRICK NSHUTI"))
        assertEquals("n:SANDRINE UWERA MARIE", people.of("n:SANDRINE UWERA"))
        assertEquals("n:SANDRINE UWERA MARIE", people.of("n:UWERA SANDRINE"))
        assertEquals("n:PATRICK NSHUTI", people.of("n:PATRICK NSHUTI"))
        assertEquals("n:HILLVIEW MARKET", people.of("n:HILLVIEW MARKET"))
    }

    @Test
    fun `of the same words in another order, the usual one`() {
        val sent = listOf("MUGISHA JEAN", "JEAN MUGISHA", "JEAN MUGISHA", "MUGISHA J").map { txn(day, 2_000, Template.MOMO_P2P_SENT, it) }
        assertEquals(setOf("n:JEAN MUGISHA"), sent.map { SamePeople.among(sent).of(MatchKeys.of(it)!!) }.toSet())
    }

    @Test
    fun `a short name that could be two people is neither of them`() {
        val people = SamePeople(listOf("n:UWERA S", "n:SANDRINE UWERA", "n:SOLANGE UWERA"))
        assertEquals("n:UWERA S", people.of("n:UWERA S"))
        assertEquals("n:SANDRINE UWERA", people.of("n:SANDRINE UWERA"))
        assertEquals("n:SOLANGE UWERA", people.of("n:SOLANGE UWERA"))
    }

    @Test
    fun `only people are put together, never shops`() {
        val shops = listOf("UWERA SHOP", "SHOP UWERA").map { txn(day, 2_000, counterparty = it) }
        assertEquals("n:UWERA SHOP", SamePeople.among(shops).of("n:UWERA SHOP"))
        assertEquals("n:SHOP UWERA", SamePeople.among(shops).of("n:SHOP UWERA"))
        val sent = listOf("JEAN MUGISHA", "MUGISHA JEAN").map { txn(day, 2_000, Template.MOMO_P2P_SENT, it) }
        assertEquals(1, sent.map { SamePeople.among(sent).of(MatchKeys.of(it)!!) }.distinct().size)
    }

    @Test
    fun `a person is told from a shop, a company and a bill by the message`() {
        fun isPerson(name: String?, template: Template, description: String? = null) = PersonNames.isPerson(txn(day, 5_000, template, name, description = description))
        assertTrue(isPerson("JEAN MUGISHA", Template.MOMO_P2P_SENT))
        assertTrue(isPerson("JEAN MUGISHA", Template.MOMO_RECEIVED))
        assertTrue(isPerson("JEAN MUGISHA", Template.IMBANK_EMAIL_ALERT, "MB EKASH TO JEAN MUGISHA PAY"))
        assertFalse(isPerson("JEAN MUGISHA", Template.IMBANK_EMAIL_ALERT, "POS PURCHASE JEAN MUGISHA"))
        assertFalse(isPerson("KAMALIZA TRADING LTD", Template.MOMO_P2P_SENT))
        assertFalse(isPerson("HILLVIEW MARKET", Template.MOMO_MERCHANT_PAYMENT))
        assertFalse(isPerson("KIVU BET", Template.MOMO_RECEIVED))
        // One word could be anyone.
        assertFalse(isPerson("JEAN", Template.MOMO_P2P_SENT))
        assertFalse(isPerson(null, Template.MOMO_P2P_SENT))
    }

    @Test
    fun `what you file someone under goes for every spelling of their name, and the last word counts`() {
        val sent = listOf("JEAN MUGISHA", "MUGISHA JEAN", "Mugisha J.").map { txn(day, 30_000, Template.MOMO_P2P_SENT, it) }.toTypedArray()
        val rent = categorize(*sent, rules = mapOf("n:MUGISHA JEAN" to Categories.HOME_RENT.key))
        assertEquals(listOf(Categories.HOME_RENT, Categories.HOME_RENT, Categories.HOME_RENT), rent.map { it.category })
        assertTrue(rent.all { it.source == CategorySource.RULE })
        // Rules of old, made for one spelling each, keep to theirs. Any other spelling goes by the latest.
        val each = categorize(*sent, rules = linkedMapOf("n:JEAN MUGISHA" to Categories.HOME_RENT.key, "n:MUGISHA JEAN" to Categories.EDUCATION.key))
        assertEquals(listOf(Categories.HOME_RENT, Categories.EDUCATION, Categories.EDUCATION), each.map { it.category })
        // A shop called alike is not that person.
        val shop = categorize(*sent, txn(day, 30_000, counterparty = "MUGISHA JEAN"), rules = mapOf("n:JEAN MUGISHA" to Categories.HOME_RENT.key))
        assertEquals(Categories.OTHER, shop.last().category)
    }

    @Test
    fun `someone's payments are one place, however they are spelled`() {
        val all = categorize(
            txn(day, 30_000, Template.MOMO_P2P_SENT, "JEAN MUGISHA"),
            txn(day.plusDays(1), 20_000, Template.MOMO_P2P_SENT, "Mugisha J."),
            txn(day.plusDays(2), 5_000, Template.MOMO_RECEIVED, "MUGISHA JEAN", Direction.CREDIT),
        )
        assertEquals(2, Analytics.places(all).size)
        val one = Analytics.places(all, SamePeople.among(all.map { it.txn })).single()
        assertEquals(50_000, one.amountMinor)
        assertEquals(2, one.count)
        assertEquals("Jean Mugisha", one.name)
    }
}

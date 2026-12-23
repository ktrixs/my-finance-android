package app.myfinance.pay

import app.myfinance.parser.TxKind
import app.myfinance.pay.Payments.NOW
import app.myfinance.pay.Payments.byEkash
import app.myfinance.pay.Payments.categorized
import app.myfinance.pay.Payments.toPerson
import app.myfinance.pay.Payments.toShop
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class KnownPayeesTest {
    private fun person(id: Long, digits: String, name: String? = null, momoName: String? = null, network: Network? = null) =
        SavedPayee(id, PayeeKind.NUMBER, digits, name, momoName, network)

    @Test
    fun `offers the people you pay again and again before anyone you paid once`() {
        val people = KnownPayees.people(
            categorized(
                toPerson("ALINE UWASE", 10_000, NOW.minusDays(9)),
                toPerson("ALINE UWASE", 10_000, NOW.minusDays(5)),
                toPerson("ALINE UWASE", 4_000, NOW.minusDays(4)),
                toPerson("SILAS SIBOMANA", 1_500, NOW.minusHours(2)),
                toPerson("GRACE INGABIRE", 7_000, NOW.minusDays(2)),
                toPerson("GRACE INGABIRE", 6_000, NOW.minusDays(3)),
            ),
            emptyList(),
        )
        assertEquals(listOf("Grace Ingabire", "Aline Uwase", "Silas Sibomana"), people.map { it.name })
        assertEquals(listOf(4_000L, 10_000L), people[1].lastAmounts)
        assertEquals(3, people[1].times)
        assertNull(people[1].digits, "the messages never showed it")
    }

    @Test
    fun `learns a number from the messages that show it, and puts the masked ones with it`() {
        val people = KnownPayees.people(
            categorized(
                toPerson("ALINE UWASE", 10_000, NOW.minusDays(300), phone = "250780000001"),
                toPerson("ALINE UWASE", 4_000, NOW.minusDays(4), phone = "2507XXXXXXXX"),
                toPerson("ALINE UWASE", 3_000, NOW.minusDays(3), phone = "*********777"),
            ),
            emptyList(),
        )
        assertEquals(listOf("0780000001", null), people.map { it.digits })
        assertEquals(2, people[0].times)
        assertEquals(1, people[1].times, "a masked number that ends differently is another Aline")
    }

    @Test
    fun `never guesses between two people with the same name`() {
        val people = KnownPayees.people(
            categorized(
                toPerson("Silas S.", 2_000, NOW.minusDays(3)),
            ),
            listOf(person(1, "0780000001", "Silas at work", "Silas S."), person(2, "0780000002", "Silas the plumber", "Silas S.")),
        )
        assertEquals(setOf("0780000001", "0780000002", null), people.map { it.digits }.toSet())
        assertEquals(1, people.single { it.digits == null }.times)
    }

    @Test
    fun `calls people what you call them, and keeps MoMo's name for them`() {
        val aline = KnownPayees.people(
            categorized(toPerson("ALINE UWASE", 4_000, NOW.minusDays(4))),
            listOf(person(7, "0780000001", "My sister", "ALINE UWASE")),
        ).single()
        assertEquals("My sister", aline.name)
        assertEquals("ALINE UWASE", aline.momoName)
        assertEquals("0780000001", aline.digits)
        assertEquals(7, aline.savedId)
        assertEquals(Network.MTN, aline.network)
    }

    @Test
    fun `knows who is on Airtel from how they were paid`() {
        val sandrine = KnownPayees.people(categorized(byEkash("SANDRINE UWERA", "AIRTEL", 9_000)), emptyList()).single()
        assertEquals(Network.AIRTEL, sandrine.network)
        val moved = KnownPayees.people(emptyList(), listOf(person(1, "0780000001", network = Network.AIRTEL))).single()
        assertEquals(Network.AIRTEL, moved.network)
        assertEquals("0780 000 001", moved.name, "nobody named it yet")
    }

    @Test
    fun `leaves out your own accounts and everything that isn't a person`() {
        val people = KnownPayees.people(
            categorized(
                byEkash("JEAN MUGISHA", "IMBANK", 50_000),
                toPerson("JEAN MUGISHA", 50_000).copy(kind = TxKind.INTERNAL_TRANSFER),
                toShop("KAMALIZA TRADING 05234", 3_000),
            ),
            listOf(SavedPayee(1, PayeeKind.SHOP, "05234"), SavedPayee(2, PayeeKind.BANK, "12345678002")),
        )
        assertEquals(emptyList<KnownPayee>(), people)
    }

    @Test
    fun `reads a shop's code from its name`() {
        val shops = KnownPayees.shops(
            categorized(
                toShop("KAMALIZA TRADING 05234", 3_000, NOW.minusDays(1)),
                toShop("KAMALIZA TRADING 05234", 2_000, NOW.minusDays(2)),
                toShop("STUDIO 54", 9_000, NOW.minusDays(3)),
                toPerson("ALINE UWASE", 4_000),
            ),
            emptyList(),
        )
        assertEquals(listOf("Kamaliza Trading", "Studio 54"), shops.map { it.name })
        assertEquals(listOf("05234", null), shops.map { it.digits })
    }

    @Test
    fun `stops trusting the digits after a name once a shop's real code was another`() {
        val history = categorized(
            toShop("KAMALIZA TRADING 05234", 3_000, NOW.minusDays(1)),
            toShop("HILLVIEW MARKET 07777", 2_000, NOW.minusDays(2)),
        )
        val shops = KnownPayees.shops(history, listOf(SavedPayee(1, PayeeKind.SHOP, "998877", momoName = "KAMALIZA TRADING 05234")))
        assertEquals(listOf("Kamaliza Trading" to "998877", "Hillview Market" to null), shops.map { it.name to it.digits })
        assertEquals(1, shops[0].times, "its payments are with the code that worked")
    }

    @Test
    fun `lists your own accounts by what you call them`() {
        val accounts = KnownPayees.accounts(
            listOf(
                SavedPayee(1, PayeeKind.BANK, "12345678002", "I&M Bank", lastUsedAt = NOW.minusDays(3)),
                SavedPayee(2, PayeeKind.BANK, "99990000111122", lastUsedAt = NOW),
                person(3, "0780000001"),
            ),
        )
        assertEquals(listOf("Account •••• 122", "I&M Bank"), accounts.map { it.name })
    }

    @Test
    fun `says which name MTN will show only when it isn't yours for them`() {
        assertEquals("Aline Uwase", KnownPayee(PayeeKind.NUMBER, "0780000001", "My sister", "ALINE UWASE").nameAtMtn)
        assertNull(KnownPayee(PayeeKind.NUMBER, "0780000001", "Aline Uwase", "ALINE UWASE").nameAtMtn)
        assertNull(KnownPayee(PayeeKind.NUMBER, "0780000001", momoName = "ALINE UWASE").nameAtMtn)
        assertNull(KnownPayee(PayeeKind.NUMBER, "0780000001", "My sister").nameAtMtn)
    }

    @Test
    fun `parts a shop's code from its name`() {
        assertEquals("02111", ShopNames.codeIn("Emmanuel 02111"))
        assertEquals("Emmanuel", ShopNames.withoutCode("Emmanuel 02111"))
        assertEquals("12345", ShopNames.codeIn("SHOP 2000 12345"))
        assertEquals("SHOP 2000", ShopNames.withoutCode("SHOP 2000 12345"))
        assertNull(ShopNames.codeIn("STUDIO 54"))
        assertNull(ShopNames.codeIn("02111"))
        assertEquals("HILLVIEW MARKET", ShopNames.withoutCode(" HILLVIEW MARKET "))
    }
}

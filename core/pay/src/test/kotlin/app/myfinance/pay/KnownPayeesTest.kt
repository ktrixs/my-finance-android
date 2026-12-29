package app.myfinance.pay

import app.myfinance.insights.ShopNames
import app.myfinance.insights.Txn
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.pay.Payments.NOW
import app.myfinance.pay.Payments.byEkash
import app.myfinance.pay.Payments.categorized
import app.myfinance.pay.Payments.payment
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
    fun `offers the regular ones you can pay at once before those whose number is missing`() {
        val people = KnownPayees.people(
            categorized(
                toPerson("GRACE INGABIRE", 7_000, NOW.minusDays(1), phone = "2507XXXXXXXX"),
                toPerson("GRACE INGABIRE", 6_000, NOW.minusDays(2), phone = "2507XXXXXXXX"),
                toPerson("ALINE UWASE", 10_000, NOW.minusDays(40), phone = "250780000001"),
                toPerson("ALINE UWASE", 10_000, NOW.minusDays(41), phone = "250780000001"),
                toPerson("SILAS SIBOMANA", 1_500, NOW.minusHours(2), phone = "250780000002"),
            ),
            listOf(person(1, "0720000003", "Sandrine")),
        )
        assertEquals(listOf("Aline Uwase", "Sandrine", "Grace Ingabire", "Silas Sibomana"), people.map { it.name })
    }

    @Test
    fun `keeps how a missing number ends, where the messages show it`() {
        val people = KnownPayees.people(
            categorized(
                toPerson("ALINE UWASE", 10_000, NOW.minusDays(5), phone = "2507XXXXXXXX"),
                toPerson("ALINE UWASE", 4_000, NOW.minusDays(6), phone = "*********996"),
                toPerson("GRACE INGABIRE", 4_000, NOW.minusDays(7), phone = "250780000001"),
                toPerson("SILAS SIBOMANA", 4_000, NOW.minusDays(8)),
            ),
            emptyList(),
        ).associate { it.momoName to it.numberEnd }
        assertEquals(mapOf("ALINE UWASE" to "996", "GRACE INGABIRE" to null, "SILAS SIBOMANA" to null), people)
    }

    @Test
    fun `finds who got a payment, to pay them again`() {
        val aline = KnownPayee(PayeeKind.NUMBER, "0780000001", "My sister", "ALINE UWASE")
        val grace = KnownPayee(PayeeKind.NUMBER, null, momoName = "GRACE INGABIRE", numberEnd = "996")
        val market = KnownPayee(PayeeKind.SHOP, "05234", momoName = "HILLVIEW MARKET 05234")
        val known = listOf(aline, grace, market)
        assertEquals(aline, KnownPayees.whoGot(toPerson("Aline U.", 5_000, phone = "250780000001"), known), "by the number, whatever the name")
        assertEquals(aline, KnownPayees.whoGot(toPerson("ALINE UWASE", 5_000, phone = "2507XXXXXXXX"), known), "by the name when the number is masked")
        assertEquals(grace, KnownPayees.whoGot(toPerson("GRACE INGABIRE", 5_000, phone = "*********996"), known))
        assertEquals(market, KnownPayees.whoGot(toShop("HILLVIEW MARKET 05234", 5_000), known))
        assertNull(KnownPayees.whoGot(toPerson("SILAS SIBOMANA", 5_000), known))
        assertNull(KnownPayees.whoGot(toPerson("HILLVIEW MARKET 05234", 5_000), known), "a shop isn't a person")
        assertNull(
            KnownPayees.whoGot(toPerson("ALINE UWASE", 5_000), known + aline.copy(digits = "0780000002")),
            "two people have that name",
        )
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
    fun `a payment that hides the number says nothing about the network of the one it joins`() {
        val saved = listOf(person(1, "0720000002", momoName = "PATRICK NSHUTI"))
        fun patrick(vararg paid: Txn) = KnownPayees.people(categorized(*paid), saved).single()
        val byName = patrick(toPerson("PATRICK NSHUTI", 5_000))
        assertEquals(listOf("0720000002", 1, null), listOf(byName.digits, byName.times, byName.network), "he may have an MTN number too")
        assertEquals(Network.MTN, patrick(toPerson("PATRICK NSHUTI", 5_000, phone = "250720000002")).network, "to this very number")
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
        val accounts = KnownPayees.yours(
            PayeeKind.BANK,
            listOf(
                SavedPayee(1, PayeeKind.BANK, "12345678002", "I&M Bank", lastUsedAt = NOW.minusDays(3)),
                SavedPayee(2, PayeeKind.BANK, "99990000111122", lastUsedAt = NOW),
                person(3, "0780000001"),
            ),
        )
        assertEquals(listOf("Account •••• 122", "I&M Bank"), accounts.map { it.name })
    }

    @Test
    fun `keeps your meters apart from everyone else, and names them by what you call them`() {
        val saved = listOf(
            SavedPayee(1, PayeeKind.METER, "12345678901", "Home", lastUsedAt = NOW.minusDays(9)),
            SavedPayee(2, PayeeKind.METER, "12345678902", lastUsedAt = NOW.minusDays(1)),
            SavedPayee(3, PayeeKind.WATER, "30001234"),
            SavedPayee(4, PayeeKind.BANK, "12345678002", "I&M Bank"),
        )
        assertEquals(listOf("12345678902", "Home"), KnownPayees.yours(PayeeKind.METER, saved).map { it.name })
        assertEquals(listOf("30001234"), KnownPayees.yours(PayeeKind.WATER, saved).map { it.name })
        assertEquals(emptyList<KnownPayee>(), KnownPayees.people(emptyList(), saved))
    }

    @Test
    fun `offers airtime for lines that had some before, then for people on MTN`() {
        val history = categorized(
            toPerson("ALINE UWASE", 5_000, NOW.minusDays(1), phone = "250780000001"),
            toPerson("PATRICK NSHUTI", 3_000, NOW.minusDays(2), phone = "*********002"),
            byEkash("SANDRINE UWERA", "AIRTEL", 2_000, NOW.minusDays(3)),
        )
        val saved = listOf(
            SavedPayee(1, PayeeKind.LINE, "0790000009", "My other line", lastUsedAt = NOW.minusDays(8)),
            SavedPayee(2, PayeeKind.LINE, "0780000001", lastUsedAt = NOW.minusDays(9)),
            SavedPayee(3, PayeeKind.NUMBER, "0730000001", "Sandrine", momoName = "SANDRINE UWERA"),
            SavedPayee(4, PayeeKind.NUMBER, "0780000005", "Eric"),
            SavedPayee(5, PayeeKind.NUMBER, "0780000006"),
        )
        val lines = KnownPayees.lines(KnownPayees.people(history, saved), saved)
        assertEquals(
            listOf("My other line" to "0790000009", "Aline Uwase" to "0780000001", "Eric" to "0780000005", "0780 000 006" to "0780000006"),
            lines.map { it.name to it.digits },
            "an Airtel number and one MoMo hides can't get any",
        )
        assertEquals(setOf(PayeeKind.LINE), lines.map { it.kind }.toSet())
    }

    @Test
    fun `calls a line and a meter by your name for them, or by the number`() {
        fun name(kind: PayeeKind, digits: String, given: String? = null) = KnownPayee(kind, digits, given).name
        assertEquals("My own line", name(PayeeKind.LINE, OWN_LINE))
        assertEquals("0790 000 009", name(PayeeKind.LINE, "0790000009"))
        assertEquals("880000000001", name(PayeeKind.IREMBO, "880000000001"))
        assertEquals("Home", name(PayeeKind.METER, "12345678901", given = "Home"))
    }

    @Test
    fun `never says who got a bill, which only names the company`() {
        val meter = KnownPayee(PayeeKind.METER, "12345678901")
        assertNull(KnownPayees.whoGot(payment(Template.MOMO_BILL_PAYMENT, "MTN Cash Power", 5_000), listOf(meter)))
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

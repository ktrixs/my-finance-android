package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.TransactionEntity
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SavedPayee
import app.myfinance.screenshots.SampleData
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the one field that takes anyone makes of what is typed in it. People, numbers, codes and meters are made up. */
class AnyoneTest {
    private val now: LocalDateTime = SampleData.today.atTime(18, 30)
    private var nextId = 1L

    private fun LocalDateTime.ms() = toInstant(SampleData.offset).toEpochMilli()

    private fun paid(
        name: String,
        amount: Long,
        at: LocalDateTime,
        template: Template = Template.MOMO_P2P_SENT,
        phone: String? = null,
        token: String? = null,
        description: String? = null,
    ): TransactionEntity {
        val id = nextId++
        return SampleData.schoolFees.copy(
            id = id, walletId = 1, direction = Direction.DEBIT, kind = TxKind.EXPENSE, amountMinor = amount, feeMinor = 0, balanceAfterMinor = null,
            occurredAt = at.ms(), counterparty = name, counterpartyPhone = phone, counterpartyBank = null, description = description, token = token,
            source = SourceChannel.SMS, template = template, externalId = "T$id", dedupKey = "test:$id", categoryKey = null, loanWith = null,
        )
    }

    private fun shop(name: String, amount: Long, at: LocalDateTime) = paid(name, amount, at, Template.MOMO_MERCHANT_PAYMENT)

    private fun power(amount: Long, at: LocalDateTime, meter: String?) = paid(
        "MTN Cash Power", amount, at, Template.MOMO_BILL_PAYMENT,
        token = "12345-67890-11111-22222", description = "Electricity units: 27.9kwH" + meter?.let { ", meter $it" }.orEmpty(),
    )

    private fun data(vararg txs: TransactionEntity, saved: List<SavedPayee> = SAVED): PayData {
        val ledger = AnalyticsRepository.build(txs.sortedByDescending { it.occurredAt }, SampleData.wallets, emptyList())
        val summaries = SampleData.wallets.filter { it.type == Wallet.MOMO }.map { WalletSummary(it, 60_000, now.minusHours(1).ms(), null, null, null) }
        return PayData(summaries, ledger, saved = saved)
    }

    /** Aline and the market often, Eric once, and the meter that the messages name. */
    private val known = data(
        paid("ALINE UWASE", 12_000, now.minusDays(1), phone = "250780000001"),
        paid("ALINE UWASE", 7_500, now.minusDays(9), phone = "250780000001"),
        paid("ERIC NDOLI", 2_300, now.minusDays(2), phone = "250790000003"),
        shop("HILLVIEW MARKET 052341", 22_300, now.minusDays(3)),
        shop("HILLVIEW MARKET 052341", 9_400, now.minusDays(12)),
        power(10_500, now.minusDays(4), METER),
        power(6_000, now.minusDays(20), METER),
        power(3_000, now.minusDays(1), "99999999999"),
    )

    private val empty = PayForm(anyone = true)

    private fun typed(text: String, data: PayData = known) = build(empty.looking(text), data)

    private fun build(form: PayForm, data: PayData = known) = PayUi.build(form, data, now)

    @Test
    fun `offers people, shops and what is yours together, those you pay again and again first`() {
        val state = build(empty)
        assertEquals(PayStep.WHO, state.step)
        assertEquals(listOf("Aline Uwase", "Hillview Market", "Home", "I&M Bank", "Parents", "Eric Ndoli"), state.choices.map { it.name })
        assertEquals("nothing is chosen for you", null to Missing.PAYEE, state.payee to state.missing)
        assertNull("nor is a network", state.network)
    }

    @Test
    fun `finds anyone and anything by its name`() {
        assertEquals(listOf("Aline Uwase"), typed("ali").choices.map { it.name })
        assertEquals(listOf("Hillview Market"), typed("hill").choices.map { it.name })
        assertEquals(listOf("I&M Bank"), typed("bank").choices.map { it.name })
        assertEquals("a meter by its name, and by what it is", listOf("Home") to listOf("Home"), typed("hom").choices.map { it.name } to typed("cash power").choices.map { it.name })
        assertEquals("and by its number", listOf("Home"), typed("345678").choices.map { it.name })
    }

    @Test
    fun `finds a bill by any of its names`() {
        fun bills(text: String) = typed(text).bills.map { it.title }
        assertEquals(listOf("Electricity"), bills("cash po"))
        assertEquals(listOf("Water"), bills("wasac"))
        assertEquals(listOf("TV"), bills("star times") + bills("startimes"))
        assertEquals("both of one company", listOf("TV", "CanalBox"), bills("canal+"))
        assertEquals(listOf("Taxes"), bills("rra"))
        assertEquals(listOf("Airtime"), bills("top-up"))
        assertEquals("not before something is typed, nor for digits", emptyList<String>() to emptyList<String>(), bills("") to bills("0780"))
        assertEquals("a page for one way to pay has none", emptyList<Bill>(), build(PayForm(query = "cash power")).bills)
    }

    @Test
    fun `a new number goes to the network it starts like, and only you know better`() {
        val airtel = empty.looking("0730 000 214")
        val state = build(airtel)
        assertEquals(listOf(PayeeKind.NUMBER, "0730000214", Network.AIRTEL, Missing.AMOUNT), listOf(state.kind, state.payee?.digits, state.network, state.missing))
        assertEquals("A new number, on Airtel", state.payee?.let(PayText::found))
        assertFalse("that is clear", state.asksNetwork)
        assertEquals("It's on MTN MoMo", PayText.otherNetwork(state)?.first)

        val moved = build(airtel.to(PayText.otherNetwork(state)!!.second).withAmount("5000"))
        assertEquals(PayRoute.MOMO_NUMBER to "0730000214", moved.payment?.let { it.route to it.payee.digits })
        assertEquals("This number starts like an Airtel number. Is it really on MTN MoMo?", PayText.network(moved))

        assertEquals(Network.MTN, typed("+250 780 000 214").network)
    }

    @Test
    fun `someone you paid keeps the network that payment showed`() {
        val byEkash = data(saved = listOf(SavedPayee(1, PayeeKind.NUMBER, "0780000001", name = "Aline", network = Network.AIRTEL, lastUsedAt = now)))
        val state = typed("0780000001", byEkash)
        assertEquals("Aline" to Network.AIRTEL, state.payee?.name to state.network)
        assertEquals("Airtel, 0780 000 001", state.payee?.let(PayText::found))
        assertNull("no question about it", PayText.otherNetwork(state))
    }

    @Test
    fun `asks for the network only when neither the number nor a payment tells`() {
        val form = empty.looking("0750000001")
        val asks = build(form)
        assertTrue(asks.asksNetwork)
        assertEquals(listOf(null, Missing.NETWORK, PayStep.WHO), listOf(asks.network, asks.missing, asks.step))
        assertEquals("Choose MTN or Airtel", PayText.missing(asks))
        assertEquals("not before it is a whole number", false, typed("075000").asksNetwork)

        val said = build(form.to(PayRoute.EKASH_NUMBER))
        assertEquals(Network.AIRTEL to Missing.AMOUNT, said.network to said.missing)
        assertTrue("and what you said can still be changed", said.asksNetwork)
        assertEquals("but not for the next number", null, build(form.to(PayRoute.EKASH_NUMBER).looking("0760000002")).network)
    }

    @Test
    fun `other digits are a shop's code`() {
        val new = typed("052 346")
        assertEquals(listOf(PayeeKind.SHOP, "Shop 052346", Missing.AMOUNT), listOf(new.kind, new.payee?.name, new.missing))
        assertEquals("A MoMoPay code", new.payee?.let(PayText::found))
        assertEquals("Hillview Market", typed("052341").payee?.name)
        assertEquals("the beginning of one, too", listOf("Hillview Market"), typed("0523").choices.map { it.name })
    }

    @Test
    fun `digits that begin like a number can be a code for as long as they are as many as a code has`() {
        assertEquals(listOf(null, null, "07812", "078123", "0781234", null), listOf("078", "0781", "07812", "078123", "0781234", "07812345").map { typed(it).orShop?.digits })
        val state = typed("07812")
        assertEquals("a number until you say otherwise", PayeeKind.NUMBER to null, state.kind to state.payee)
        val picked = build(empty.looking("07812").withPayee(state.orShop!!).withAmount("2000"))
        assertEquals(PayRoute.MOMO_PAY to "07812", picked.payment?.let { it.route to it.payee.digits })

        val shop = data(shop("KAMALIZA TRADING 07812", 2_000, now.minusDays(1)))
        assertEquals("one you paid is in the list already", listOf("Kamaliza Trading") to null, typed("07812", shop).let { it.choices.map { shop -> shop.name } to it.orShop })
    }

    @Test
    fun `whoever is picked says how they are paid`() {
        fun picked(name: String) = build(empty.withPayee(build(empty).choices.first { it.name == name }).withAmount("5000")).payment?.route
        assertEquals(PayRoute.MOMO_NUMBER, picked("Aline Uwase"))
        assertEquals(PayRoute.MOMO_PAY, picked("Hillview Market"))
        assertEquals(PayRoute.EKASH_ACCOUNT, picked("I&M Bank"))
        assertEquals(PayRoute.ELECTRICITY, picked("Home"))
    }

    @Test
    fun `a bill has its own page, and back from it is where you found it`() {
        val typed = empty.withAmount("3000").looking("wat")
        val water = typed.to(PayRoute.WATER)
        assertEquals(listOf(PayeeKind.WATER, false, typed), listOf(water.kind, water.anyone, water.cameFrom))

        val parents = build(empty).choices.first { it.name == "Parents" }
        val picked = empty.withPayee(parents)
        assertEquals("MTN's window says how much it is", listOf(PayeeKind.WATER, parents, empty), listOf(picked.kind, picked.picked, picked.cameFrom))
        assertEquals(PayStep.WHO to null, build(picked).let { it.step to it.missing })

        val electricity = build(empty.looking("cash power").to(PayRoute.ELECTRICITY))
        assertEquals("the meter you used last is there at once", PayStep.HOW_MUCH to "Home", electricity.step to electricity.payee?.name)
    }

    @Test
    fun `choosing again starts over for anyone`() {
        val meter = empty.withPayee(build(empty).choices.first { it.name == "Home" }).withAmount("5000")
        val again = meter.withoutPayee()
        assertEquals(listOf(PayeeKind.NUMBER, true, null, "5000"), listOf(again.kind, again.anyone, again.picked, again.amountText))
        assertEquals("nor does the network of the one before stay", null, meter.withoutPayee(Network.AIRTEL).network)
        assertEquals("typing does the same", PayeeKind.SHOP, meter.looking("05234").kind)
    }

    @Test
    fun `a tap on someone fills in what they got the last time`() {
        val form = PayUi.to("0780000001", PayRoute.MOMO_NUMBER, known)!!
        val state = build(form)
        assertEquals(listOf(PayStep.HOW_MUCH, 12_000L, null), listOf(state.step, state.payment?.amountMinor, state.missing))
        assertNull("back from there is out of the page", form.step)
        assertEquals("someone else can be anyone", true, form.withoutPayee().anyone)
        assertEquals("a meter gets what that meter got", "10500", PayUi.to(METER, PayRoute.ELECTRICITY, known)?.amountText)
        assertEquals("how much water costs, MTN's window says", "", PayUi.to("30001234", PayRoute.WATER, known)?.amountText)
        assertNull("no one but you fills in a stranger's", PayUi.to("0780000999", PayRoute.MOMO_NUMBER, known))
    }

    @Test
    fun `the first digit typed puts another amount in the place of the one that was there`() {
        val filled = PayUi.to("0780000001", PayRoute.MOMO_NUMBER, known)!!
        assertEquals("5", filled.typing("5").amountText)
        assertEquals("55", filled.typing("5").typing("5").amountText)
        assertEquals("noughts go on to it", "120000", filled.typing("0").amountText)
        assertEquals("12000000", filled.typing("000").amountText)
        assertEquals("and then it is one you type", "1200005", filled.typing("0").typing("5").amountText)
        assertEquals("the last digit can be taken back", "1200", filled.takingBack().amountText)
        assertEquals("12005", filled.takingBack().typing("5").amountText)
        assertEquals("one you tapped is there as a whole too", "7", empty.withAmount("5000").typing("7").amountText)
        assertEquals("nought is no amount to go on from", "3", empty.typing("0").typing("3").amountText)
    }

    @Test
    fun `offers what this meter got, or the last ones where no message says which it was`() {
        assertEquals(listOf(10_500L, 6_000L), build(PayUi.to(METER, PayRoute.ELECTRICITY, known)!!).quickAmounts.take(2))
        val unnamed = data(power(4_000, now.minusDays(1), meter = null))
        assertEquals(4_000L, build(PayForm(PayeeKind.METER), unnamed).quickAmounts.first())
    }

    private companion object {
        const val METER = "12345678901"
        val SAVED = SampleData.today.let { today ->
            listOf(
                SavedPayee(1, PayeeKind.METER, METER, name = "Home", lastUsedAt = today.minusDays(4).atStartOfDay()),
                SavedPayee(2, PayeeKind.BANK, "20000000123", name = "I&M Bank", lastUsedAt = today.minusDays(5).atStartOfDay()),
                SavedPayee(3, PayeeKind.WATER, "30001234", name = "Parents", lastUsedAt = today.minusDays(6).atStartOfDay()),
            )
        }
    }
}

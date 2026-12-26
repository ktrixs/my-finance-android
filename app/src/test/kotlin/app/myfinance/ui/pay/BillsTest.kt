package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Categories
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.AMOUNT_AT_MTN
import app.myfinance.pay.CodeWay
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MtnCodes
import app.myfinance.pay.OWN_LINE
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SavedPayee
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Airtime and bills on the pay page. Meters, cards, numbers and amounts are made up. */
class BillsTest {
    private val now = LocalDateTime.of(2026, 12, 21, 18, 30)
    private var nextId = 1L

    private fun LocalDateTime.ms() = toInstant(ZoneOffset.ofHours(2)).toEpochMilli()

    private fun bill(name: String, amount: Long, at: LocalDateTime = now.minusDays(3), token: String? = null, description: String? = null, phone: String? = null): TransactionEntity {
        val id = nextId++
        return SampleData.schoolFees.copy(
            id = id, walletId = 1, direction = Direction.DEBIT, kind = TxKind.EXPENSE, amountMinor = amount, feeMinor = 0, balanceAfterMinor = null, occurredAt = at.ms(),
            counterparty = name, counterpartyPhone = phone, counterpartyBank = null, description = description, token = token, source = SourceChannel.SMS,
            template = Template.MOMO_BILL_PAYMENT, externalId = "T$id", dedupKey = "test:$id", categoryKey = null, loanWith = null,
        )
    }

    private fun data(vararg txs: TransactionEntity, saved: List<SavedPayee> = emptyList(), way: (PayRoute) -> CodeWay = CodeWay::start): PayData {
        val ledger = AnalyticsRepository.build(txs.sortedByDescending { it.occurredAt }, SampleData.wallets, emptyList())
        val summaries = listOf(WalletSummary(SampleData.wallets.first { it.type == Wallet.MOMO }, 60_000, now.minusHours(1).ms(), null, null, null))
        return PayData(summaries, ledger, saved = saved, codeWay = way)
    }

    private fun build(form: PayForm, data: PayData = data()) = PayUi.build(form, data, now)

    private val home = SavedPayee(1, PayeeKind.METER, "12345678901", name = "Home", lastUsedAt = now.minusDays(2))
    private val shop = SavedPayee(2, PayeeKind.METER, "12345678902", lastUsedAt = now.minusDays(9))
    private val aline = SavedPayee(3, PayeeKind.NUMBER, "0780000001", name = "My sister", momoName = "ALINE UWASE")

    @Test
    fun `every way to pay is on one of the two lists`() {
        assertEquals(PayRoute.entries.toSet(), PayText.ROUTES.toSet() + Bills.ALL.map { it.route })
        assertEquals("each once", PayRoute.entries.size, PayText.ROUTES.size + Bills.ALL.size)
        assertEquals("a bill has a button of its own where the app doesn't ask how much", Bills.ALL.filter { !it.route.asksHowMuch }, Bills.ALL.filter { it.button.isNotEmpty() })
        assertEquals(listOf(PayeeKind.METER, PayeeKind.WATER, PayeeKind.IREMBO, PayeeKind.TAXES), Bills.ALL.filter { it.needsNumber }.map { it.kind })
    }

    @Test
    fun `airtime is for your own line, unless you choose someone else`() {
        val data = data(bill("Airtime", 1_500), bill("Airtime", 1_000), saved = listOf(aline))
        val own = build(PayForm(PayeeKind.LINE), data)
        assertEquals("nothing left to choose", PayStep.HOW_MUCH, own.step)
        assertEquals("My own line", own.payee?.name)
        assertEquals("what you bought last comes first", listOf(1_500L, 1_000L, 500L, 2_000L), own.quickAmounts)
        assertEquals(listOf("My sister"), own.choices.map { it.name })
        assertEquals(Missing.AMOUNT, own.missing)

        val paying = build(PayForm(PayeeKind.LINE).withAmount("1000"), data)
        assertEquals(Categories.AIRTIME_DATA, paying.filed?.category)
        assertEquals(0L, paying.cost?.feeMinor)
        assertEquals("*182*2*1*1*1*1000#", codeOf(paying))

        val sister = PayForm(PayeeKind.LINE).withPayee(own.choices.single()).withAmount("1000")
        assertEquals("*182*2*1*1*2*1000*0780000001#", codeOf(build(sister, data)))
        val typed = build(PayForm(PayeeKind.LINE, query = "0780 000 009"), data)
        assertEquals("0780 000 009", typed.payee?.name)
        assertEquals("a number you typed is right when you say so", PayStep.WHO, typed.step)
        assertEquals("its start doesn't send airtime by eKash", PayRoute.AIRTIME, build(PayForm(PayeeKind.LINE, query = "0730000001").withAmount("500")).payment?.route)
        assertNotNull(PayText.check(build(PayForm(PayeeKind.LINE, query = "0730000001"))))
        assertNull(PayText.check(typed))
    }

    private fun codeOf(state: PayUiState): String? =
        state.payment?.let { MtnCodes.code(it.route, it.payee.digits!!, it.amountMinor, state.filledIn) }

    @Test
    fun `electricity goes to the meter you used last, unless you pick or type another`() {
        val data = data(bill("MTN Cash Power", 7_000, token = "12345-67890-11111-22222"), saved = listOf(shop, home))
        val state = build(PayForm(PayeeKind.METER), data)
        assertEquals(PayStep.HOW_MUCH, state.step)
        assertEquals("Home", state.payee?.name)
        assertEquals(listOf("Home", "12345678902"), state.choices.map { it.name })
        assertEquals(listOf(7_000L, 2_000L, 5_000L, 10_000L), state.quickAmounts)
        assertEquals("*720*1*12345678901*5000#", codeOf(build(PayForm(PayeeKind.METER).withAmount("5000"), data)))

        val another = PayForm(PayeeKind.METER, adding = true, step = PayStep.WHO)
        assertEquals("Type the meter number", PayText.missing(build(another, data)))
        assertEquals("not whole yet", Missing.PAYEE, build(another.copy(digits = "1234567"), data).missing)
        val new = build(another.copy(digits = "1234 5678 903", label = "Office"), data)
        assertEquals("Office" to "12345678903", new.payee?.let { it.name to it.digits })
        assertEquals("only you know when it is right", PayStep.WHO, new.step)
        assertEquals(PayStep.HOW_MUCH, build(another.copy(digits = "12345678903", step = PayStep.HOW_MUCH), data).step)
        assertEquals("the first one", Missing.PAYEE, build(PayForm(PayeeKind.METER)).missing)
        assertEquals("one that is there already, with a name at last", "Shop", build(another.copy(digits = "12345678902", label = "Shop"), data).payee?.name)
    }

    @Test
    fun `where MTN says how much, the page is one and asks for no more than the number`() {
        for (route in listOf(PayRoute.WATER, PayRoute.IREMBO, PayRoute.TAXES)) {
            val form = PayForm(route.to)
            assertEquals("$route", Missing.PAYEE, build(form).missing)
            val state = build(form.copy(digits = "3000 1234", step = PayStep.HOW_MUCH))
            assertEquals("$route has no second page", PayStep.WHO, state.step)
            assertNull("$route", state.missing)
            assertEquals("$route", AMOUNT_AT_MTN, state.payment?.amountMinor)
            assertTrue("$route: ${codeOf(state)}", codeOf(state)!!.endsWith("*30001234#"))
            assertNull("nothing to work out from no amount", state.cost)
            assertNull(state.safeAfter)
            assertNull(state.filed)
        }
        assertEquals("About 300 RWF", PayText.billFee(build(PayForm(PayeeKind.WATER))))
        assertEquals("None", PayText.billFee(build(PayForm(PayeeKind.IREMBO))))
        assertEquals("30 to 5,000 RWF, by the amount", PayText.billFee(build(PayForm(PayeeKind.TAXES))))
        assertNull("nobody says", PayText.billFee(build(PayForm(PayeeKind.TV))))
    }

    @Test
    fun `bundles, TV and CanalBox can be opened without any number`() {
        for (kind in listOf(PayeeKind.BUNDLES, PayeeKind.TV, PayeeKind.CANALBOX)) {
            val state = build(PayForm(kind))
            assertNull("$kind", state.missing)
            assertEquals("$kind", OWN_LINE, state.payment?.payee?.digits)
            assertEquals("$kind", FilledIn.KIND, state.filledIn)
        }
        val card = build(PayForm(PayeeKind.TV, digits = "20000000001"))
        assertEquals("20000000001", card.payment?.payee?.digits)
        assertEquals("the card is to paste", "*182*3*1#", codeOf(card))
        assertEquals("half a number is no number", Missing.PAYEE, build(PayForm(PayeeKind.TV, digits = "20")).missing)
        assertEquals("GP00A1B2C3", build(PayForm(PayeeKind.CANALBOX, digits = "gp00 a1b2-c3")).payee?.digits)
        assertEquals("no letters in a card's", Missing.PAYEE, build(PayForm(PayeeKind.TV, digits = "GP00A1B2C3")).missing)
    }

    @Test
    fun `says what MTN's window does with each bill`() {
        fun next(form: PayForm, way: (PayRoute) -> CodeWay = CodeWay::start) = PayText.next(build(form, data(way = way)))
        assertEquals("Next, MTN asks for your PIN. This app never sees it.", next(PayForm(PayeeKind.METER, digits = "12345678901")))
        assertEquals("Next, MTN shows whose water it is and what there is to pay, and asks for your PIN. This app never sees it.", next(PayForm(PayeeKind.WATER)))
        assertEquals(
            "Next, MTN asks for your TV company, your card number, how much and your PIN. The card number gets copied for you to paste.",
            next(PayForm(PayeeKind.TV, digits = "20000000001")),
        )
        assertFalse("nothing to paste", "paste" in next(PayForm(PayeeKind.TV)))
        assertTrue(next(PayForm(PayeeKind.BUNDLES)), next(PayForm(PayeeKind.BUNDLES)).endsWith("Choose to pay with MoMo: a bundle paid from your airtime won't be in your lists."))
        val menu = CodeWay(FilledIn.NOTHING, FilledIn.ALL)
        assertEquals(
            "Next, choose Pay bills in MTN's menu. It then asks for the meter number, how much and your PIN. The meter number gets copied for you to paste.",
            next(PayForm(PayeeKind.METER, digits = "12345678901")) { menu },
        )
        assertEquals("Pay 5,000 RWF", PayText.button(build(PayForm(PayeeKind.METER)), 5_000))
        assertEquals("Pay this bill", PayText.button(build(PayForm(PayeeKind.IREMBO)), null))
        assertEquals("See MTN's bundles", PayText.button(build(PayForm(PayeeKind.BUNDLES)), null))
    }

    private fun opened(route: PayRoute, digits: String, name: String? = null, amount: Long = if (route.asksHowMuch) 5_000 else AMOUNT_AT_MTN) = StartedPaymentEntity(
        id = 1, route = route, digits = digits, name = name, momoName = null, amountMinor = amount, startedAt = 0, utcOffsetSeconds = 7_200,
    )

    private fun ui(payment: StartedPaymentEntity, filledIn: FilledIn = CodeWay.start(payment.route).filledIn) = StartedUi.of(payment, null, filledIn, CodeWay.start(payment.route))

    @Test
    fun `calls a payment by what it is for`() {
        fun words(route: PayRoute, digits: String, name: String? = null) = ui(opened(route, digits, name)).let { it.name to it.to }
        assertEquals("Airtime for your own line" to null, words(PayRoute.AIRTIME, OWN_LINE))
        assertEquals("Airtime for My sister" to "0780 000 001", words(PayRoute.AIRTIME, "0780000001", "My sister"))
        assertEquals("Airtime for 0780 000 001" to null, words(PayRoute.AIRTIME, "0780000001"))
        assertEquals("Electricity for Home" to "Meter 12345678901", words(PayRoute.ELECTRICITY, "12345678901", "Home"))
        assertEquals("Electricity" to "Meter 12345678902", words(PayRoute.ELECTRICITY, "12345678902"))
        assertEquals("Bundles for your own line" to null, words(PayRoute.BUNDLES, OWN_LINE))
        assertEquals("TV" to null, words(PayRoute.TV, OWN_LINE))
        assertEquals("Irembo" to "Bill 880000000001", words(PayRoute.IREMBO, "880000000001"))
        assertEquals("Taxes" to "Declaration 4000001234", words(PayRoute.TAXES, "4000001234"))
        assertEquals("to 0780 000 001", PayText.name(ui(opened(PayRoute.MOMO_NUMBER, "0780000001"))))
        assertEquals("Electricity for Home, Meter 12345678901", PayText.toWhom(ui(opened(PayRoute.ELECTRICITY, "12345678901", "Home"))))
    }

    @Test
    fun `tells what to do in MTN's window for each bill`() {
        fun steps(route: PayRoute, digits: String, filledIn: FilledIn = CodeWay.start(route).filledIn) = PayText.steps(ui(opened(route, digits), filledIn)).map { it.title }
        val end = listOf("Check what MTN shows", "Type your MoMo PIN there")
        assertEquals(end, steps(PayRoute.ELECTRICITY, "12345678901"))
        assertEquals(end, steps(PayRoute.WATER, "30001234"))
        assertEquals(listOf("Type the amount") + end, steps(PayRoute.ELECTRICITY, "12345678901", FilledIn.PAYEE))
        assertEquals(listOf("Paste the meter number", "Type the amount") + end, steps(PayRoute.ELECTRICITY, "12345678901", FilledIn.KIND))
        assertEquals(listOf("Choose Pay bills", "Paste the meter number", "Type the amount") + end, steps(PayRoute.ELECTRICITY, "12345678901", FilledIn.NOTHING))
        assertEquals("the amount goes first there", listOf("Choose airtime", "Type the amount", "Paste the number") + end, steps(PayRoute.AIRTIME, "0780000001", FilledIn.KIND))
        assertEquals(listOf("Choose airtime", "Type the amount") + end, steps(PayRoute.AIRTIME, OWN_LINE, FilledIn.KIND))
        assertEquals(listOf("Choose your TV company", "Paste your card number") + end, steps(PayRoute.TV, "20000000001"))
        assertEquals(listOf("Choose your TV company", "Type your card number") + end, steps(PayRoute.TV, OWN_LINE))
        assertEquals(listOf("Type your router number") + end, steps(PayRoute.CANALBOX, OWN_LINE))
        assertEquals(listOf("Choose a bundle", "Choose MoMo to pay") + end, steps(PayRoute.BUNDLES, OWN_LINE))
        val last = PayText.steps(ui(opened(PayRoute.ELECTRICITY, "12345678901"))).last().text
        assertEquals("This app never sees it. Once it's paid, this page shows the token.", last)
        for (bill in Bills.ALL) for (level in MtnCodes.levels(bill.route)) {
            val said = PayText.steps(ui(opened(bill.route, OWN_LINE.ifEmpty { if (bill.needsNumber) "12345678901" else OWN_LINE }), level))
            assertTrue("$bill at $level says something in every step", said.all { it.title.isNotBlank() && it.text.isNotBlank() })
        }
    }

    @Test
    fun `gives a way out when MTN refuses the code for a bill`() {
        val meter = ui(opened(PayRoute.ELECTRICITY, "12345678901"))
        assertEquals("nobody has seen the whole code work", FilledIn.KIND, meter.surer)
        assertEquals("Go through MTN's menu instead. The meter number gets copied: press and hold to paste it there, then type 5000, then your PIN.", PayText.refused(meter, FilledIn.KIND))
        val water = ui(opened(PayRoute.WATER, "30001234"))
        assertEquals("Go through MTN's menu instead. The customer number gets copied: press and hold to paste it there, then type your PIN.", PayText.refused(water, FilledIn.KIND))
        val airtime = ui(opened(PayRoute.AIRTIME, OWN_LINE))
        assertEquals("Go through MTN's menu instead. Choose airtime, then type 5000, then your PIN.", PayText.refused(airtime, FilledIn.KIND))
        assertEquals(
            "Try MTN's whole menu. Choose Airtime and bundles there, then bundles. Follow what MTN asks, then type your PIN.",
            PayText.refused(ui(opened(PayRoute.BUNDLES, OWN_LINE)), FilledIn.NOTHING),
        )
        assertEquals("MTN may have trouble right now. Try later, or call MTN on 100.", PayText.refusedAnyway(PayeeKind.BUNDLES))
        assertEquals("MTN may have trouble right now, or can't pay this meter number. Try later, or call MTN on 100.", PayText.refusedAnyway(PayeeKind.METER))
    }

    @Test
    fun `shows the token of the meter it was bought for, and not the company as news`() {
        val message = bill("MTN Cash Power", 5_000, token = "12345-67890-11111-22222", description = "Electricity units: 27.9kwH, meter 12345678901").copy(id = 7)
        val ledger = AnalyticsRepository.build(listOf(message), SampleData.wallets, emptyList())
        fun paid(name: String?) = StartedUi.of(
            opened(PayRoute.ELECTRICITY, "12345678901", name).copy(status = PaymentStatus.PAID, transactionId = 7), ledger, FilledIn.ALL, CodeWay.start(PayRoute.ELECTRICITY),
        )
        assertEquals("Electricity for Home", paid("Home").name)
        assertEquals(TokenUi("12345-67890-11111-22222", "27.9", "Home"), paid("Home").paid?.token)
        assertEquals("meter 12345678901", paid(null).paid?.token?.meter)
        assertNull(paid("Home").paid?.name)
        assertEquals(Categories.UTILITIES, paid("Home").paid?.category)
        assertEquals("27.9 units for Home", paid("Home").paid?.token?.about)
        assertEquals("Electricity token: 12345-67890-11111-22222\n27.9 units for Home", paid("Home").paid?.token?.message)
        assertNull(TokenUi("12345-67890-11111-22222").about)
        assertEquals("For Home", TokenUi("12345-67890-11111-22222", meter = "Home").about)
        assertEquals(mapOf("12345678901" to "Home"), TokenUi.meters(listOf(home, shop, aline)))
    }

    @Test
    fun `buys the same again, from a payment's own page`() {
        val power = bill("MTN Cash Power", 7_000, token = "12345-67890-11111-22222", description = "Electricity units: 39.1kwH, meter 12345678902")
        val airtime = bill("Airtime", 1_000, phone = "250780000001")
        val own = bill("Airtime", 500)
        val water = bill("WASAC", 9_300)
        val data = data(power, airtime, own, water, saved = listOf(home, shop, aline))
        fun again(tx: TransactionEntity) = build(PayUi.again(data.ledger.rows.single { it.id == tx.id }, data), data)
        again(power).let { state ->
            assertEquals("the meter of that payment, not the last one used", "12345678902", state.payment?.payee?.digits)
            assertEquals(PayRoute.ELECTRICITY to 7_000L, state.payment?.let { it.route to it.amountMinor })
            assertEquals(PayStep.HOW_MUCH, state.step)
        }
        assertEquals("My sister" to 1_000L, again(airtime).payment?.let { it.payee.name to it.amountMinor })
        assertEquals("My own line" to 500L, again(own).payment?.let { it.payee.name to it.amountMinor })
        assertEquals("no water number known", Missing.PAYEE, again(water).missing)
        assertEquals("Buy again", PayText.again(PayRoute.ELECTRICITY))
        assertEquals("Pay again", PayText.again(PayRoute.WATER))
        assertNull("another bill the next time", PayText.again(PayRoute.IREMBO))
        assertEquals("Move money again", PayText.again(PayRoute.EKASH_ACCOUNT))
    }

    @Test
    fun `opens for the one you tapped, by number`() {
        val data = data(saved = listOf(home, shop, aline))
        fun to(digits: String, route: PayRoute) = build(PayUi.to(digits, route, data), data).let { it.step to it.payee?.name }
        assertEquals(PayStep.HOW_MUCH to "Shop 052341", to("052341", PayRoute.MOMO_PAY))
        assertEquals(PayStep.HOW_MUCH to "My sister", to("0780000001", PayRoute.MOMO_NUMBER))
        assertEquals(PayStep.HOW_MUCH to "12345678902", to("12345678902", PayRoute.ELECTRICITY))
        assertEquals(PayStep.HOW_MUCH to "My sister", to("0780000001", PayRoute.AIRTIME))
    }

    @Test
    fun `warns about buying the same again within minutes`() {
        val data = data(bill("MTN Cash Power", 5_000, at = now.minusMinutes(4), token = "12345-67890-11111-22222"), saved = listOf(home))
        val state = build(PayForm(PayeeKind.METER).withAmount("5000"), data)
        assertEquals("You already paid this amount for electricity at 18:26. This would be a second payment.", PayText.same(state.same!!, state.payee!!))
        assertNull(build(PayForm(PayeeKind.LINE).withAmount("5000"), data).same)
    }

    @Test
    fun `says under each what is known of it`() {
        fun about(payee: KnownPayee) = PayText.about(payee)
        assertEquals("Meter 12345678901", about(KnownPayee(PayeeKind.METER, "12345678901", given = "Home")))
        assertEquals("Meter number", about(KnownPayee(PayeeKind.METER, "12345678901")))
        assertEquals("The line your MoMo is on", about(PayUi.MY_LINE))
        assertEquals("0780 000 001", about(KnownPayee(PayeeKind.LINE, "0780000001", given = "My sister")))
        assertEquals("Router GP00A1B2C3", about(KnownPayee(PayeeKind.CANALBOX, "GP00A1B2C3", given = "Home")))
    }
}

package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.PlannedPaymentEntity
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SavedPayee
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.home.PlanSettings
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the Pay screen makes of what is filled in. People, numbers, codes and amounts are made up. */
class PayUiTest {
    private val now = LocalDateTime.of(2026, 12, 21, 18, 30)
    private val zone = ZoneOffset.ofHours(2)
    private var nextId = 1L

    private fun LocalDateTime.ms() = toInstant(zone).toEpochMilli()

    private fun tx(
        template: Template,
        name: String?,
        amount: Long,
        at: LocalDateTime = now.minusDays(3),
        phone: String? = null,
        bank: String? = null,
        direction: Direction = Direction.DEBIT,
        fee: Long = 0,
        balance: Long? = null,
        description: String? = null,
        category: String? = null,
        loanWith: String? = null,
    ): TransactionEntity {
        val id = nextId++
        return SampleData.schoolFees.copy(
            id = id, walletId = 1, direction = direction, kind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME, amountMinor = amount,
            feeMinor = fee, balanceAfterMinor = balance, occurredAt = at.ms(), counterparty = name, counterpartyPhone = phone, counterpartyBank = bank,
            description = description, source = SourceChannel.SMS, template = template, externalId = "T$id", dedupKey = "test:$id", categoryKey = category,
            loanWith = loanWith,
        )
    }

    private fun sent(name: String, amount: Long, at: LocalDateTime = now.minusDays(3), phone: String? = "2507XXXXXXXX", category: String? = null) =
        tx(Template.MOMO_P2P_SENT, name, amount, at, phone, category = category)

    /** By eKash: MoMo's message has the name, and no number at all. */
    private fun toAirtel(name: String, amount: Long, at: LocalDateTime = now.minusDays(3)) = tx(Template.MOMO_BANK_TRANSFER, name, amount, at, bank = "AIRTEL", fee = 20)

    /** The page as it opens for an Airtel number. */
    private val airtel = PayForm(network = Network.AIRTEL)

    private fun shop(name: String, amount: Long, at: LocalDateTime = now.minusDays(3)) = tx(Template.MOMO_MERCHANT_PAYMENT, name, amount, at)

    private fun data(
        vararg txs: TransactionEntity,
        saved: List<SavedPayee> = emptyList(),
        waiting: List<StartedPaymentEntity> = emptyList(),
        planned: List<PlannedPaymentEntity> = emptyList(),
        rules: List<CategoryRuleEntity> = emptyList(),
        momo: Long? = 60_000,
        plan: PlanSettings = PlanSettings(),
    ): PayData {
        val ledger = AnalyticsRepository.build(txs.sortedByDescending { it.occurredAt }, SampleData.wallets, rules, planned = planned)
        val wallet = SampleData.wallets.first { it.type == Wallet.MOMO }
        val summaries = listOf(WalletSummary(wallet, momo, now.minusHours(1).ms(), null, null, null))
        return PayData(summaries, ledger, rules, saved = saved, waiting = waiting, plan = plan)
    }

    private fun build(form: PayForm, data: PayData = data()) = PayUi.build(form, data, now)

    private val aline = SavedPayee(1, PayeeKind.NUMBER, "0780000001", name = "My sister", momoName = "ALINE UWASE")
    private val account = SavedPayee(2, PayeeKind.BANK, "20000000123", name = "I&M Bank")

    // Who

    @Test
    fun `a whole number is who gets it, known or not`() {
        val known = build(PayForm(query = "+250 780 000 001"), data(saved = listOf(aline)))
        assertEquals("My sister", known.payee?.name)
        val new = build(PayForm(query = "0780 000 002"), data(saved = listOf(aline)))
        assertEquals("0780 000 002", new.payee?.name)
        assertEquals(Missing.AMOUNT, new.missing)
        assertTrue(new.first)
        assertNull(build(PayForm(query = "078000000")).payee)
    }

    @Test
    fun `finds people by part of a number or of any of their names`() {
        val data = data(sent("SILAS SIBOMANA", 5_000), sent("GRACE INGABIRE", 5_000), saved = listOf(aline))
        fun found(typed: String) = build(PayForm(query = typed), data).choices.map { it.name }
        assertEquals(listOf("My sister"), found("sis"))
        assertEquals(listOf("My sister"), found("uwa"))
        assertEquals(listOf("My sister"), found("07800"))
        assertEquals(listOf("My sister"), found("+250 780"))
        assertEquals(listOf("Grace Ingabire"), found("ingabire gr"))
        assertEquals(emptyList<String>(), found("0733"))
        assertEquals(Missing.PAYEE, build(PayForm(query = "sis"), data).missing)
    }

    @Test
    fun `lists a few people at first, more when you ask, and never hundreds at once`() {
        val people = data(*Array(300) { sent("SILAS P${'A' + it / 26}${'A' + it % 26}", 5_000, now.minusHours(it.toLong())) })
        fun shown(form: PayForm) = build(form, people).let { it.choices.size to it.moreChoices }
        assertEquals(PayUi.FEW to 300 - PayUi.FEW, shown(PayForm()))
        assertEquals("searching", 8 to 292, shown(PayForm(query = "silas")))
        assertEquals("the one meant", 1 to 0, shown(PayForm(query = "silas pbc")))
        val asked = PayForm(showing = PayUi.FEW + PayUi.MORE)
        assertEquals(28 to 272, shown(asked))
        assertEquals(28 to 272, shown(asked.copy(query = "silas")))
    }

    @Test
    fun `lists all your own accounts`() {
        val accounts = List(7) { SavedPayee(it + 1L, PayeeKind.BANK, "2000000010$it", name = "Bank $it") }
        val state = build(PayForm(PayeeKind.BANK), data(saved = accounts))
        assertEquals(7 to 0, state.choices.size to state.moreChoices)
    }

    @Test
    fun `a short code can be a shop of its own and the start of another's`() {
        val state = build(PayForm(PayeeKind.SHOP, query = "0523"), data(shop("HILLVIEW MARKET 052341", 9_000)))
        assertEquals("Shop 0523", state.payee?.name)
        assertEquals(listOf("Hillview Market"), state.choices.map { it.name })
        assertEquals("Hillview Market", build(PayForm(PayeeKind.SHOP, query = "052341"), data(shop("HILLVIEW MARKET 052341", 9_000))).payee?.name)
    }

    @Test
    fun `someone whose number MoMo hides needs it typed once`() {
        val data = data(sent("Silas S.", 5_000, phone = "*********996"))
        val silas = data.people.single()
        val before = build(PayForm(picked = silas, amountText = "5000"), data)
        assertEquals(Missing.DIGITS, before.missing)
        assertNull(before.payment)
        val wrong = build(PayForm(picked = silas, digits = "0780000001", amountText = "5000"), data)
        assertEquals("the messages show another end", "996", wrong.shouldEndWith)
        val right = build(PayForm(picked = silas, digits = "0780000996", amountText = "5000"), data)
        assertNull(right.shouldEndWith)
        assertEquals("0780000996", right.payment?.payee?.digits)
        assertEquals("Silas S.", right.payment?.payee?.momoName)
        assertFalse("paid before, only never by number", right.first)
    }

    @Test
    fun `offers the number of someone with the same name in full, unless it can't be theirs`() {
        val whole = sent("SILAS SIBOMANA", 5_000, now.minusDays(200), phone = "250780000996")
        fun offered(vararg more: TransactionEntity, end: String = "2507XXXXXXXX", typed: String = ""): String? {
            val data = data(whole, sent("Silas S.", 5_000, phone = end), *more)
            val silas = data.people.first { it.digits == null }
            return build(PayForm(picked = silas, digits = typed), data).maybeSame?.digits
        }
        assertEquals("0780000996", offered())
        assertEquals("0780000996", offered(end = "*********996"))
        assertNull("another end", offered(end = "*********111"))
        assertNull("two of them", offered(sent("SILAS SEBUHORO", 5_000, now.minusDays(100), phone = "250780000997")))
        assertNull("you are typing it", offered(typed = "078"))
    }

    @Test
    fun `pays by MoMo within MTN and by eKash to Airtel, unless you know better`() {
        fun route(form: PayForm, data: PayData = data()) = build(form.withAmount("20000"), data).payment?.route
        assertEquals(PayRoute.MOMO_NUMBER, route(PayForm(query = "0780000001")))
        assertEquals(PayRoute.EKASH_NUMBER, route(PayForm(query = "0730000001")))
        assertEquals("the number has the last word on what you chose before it", PayRoute.MOMO_NUMBER, route(airtel.copy(query = "0780000001")))
        assertEquals("and you have it on the number", PayRoute.EKASH_NUMBER, route(PayForm(query = "0780000001").to(PayRoute.EKASH_NUMBER)))
        val moved = data(saved = listOf(aline.copy(network = Network.AIRTEL)))
        assertEquals("as it was paid before", PayRoute.EKASH_NUMBER, route(PayForm(query = "0780000001"), moved))
        assertEquals(PayRoute.MOMO_NUMBER, route(PayForm(query = "0780000001").to(PayRoute.MOMO_NUMBER), moved))
        assertEquals(PayRoute.MOMO_PAY, route(PayForm(PayeeKind.SHOP, query = "052341")))
        assertEquals(PayRoute.EKASH_ACCOUNT, route(PayForm(PayeeKind.BANK), data(saved = listOf(account))))
    }

    @Test
    fun `the choice on top follows the number from its third digit on`() {
        fun shown(form: PayForm) = build(form).let { it.network to it.startsLike }
        assertEquals(Network.MTN to null, shown(PayForm()))
        assertEquals(Network.MTN to null, shown(PayForm(query = "07")))
        assertEquals("as chosen, so there is nothing to explain", Network.MTN to null, shown(PayForm(query = "078")))
        assertEquals(Network.AIRTEL to Network.AIRTEL, shown(PayForm(query = "073")))
        assertEquals(Network.AIRTEL to Network.AIRTEL, shown(PayForm(query = "+250 72")))

        assertEquals(Network.AIRTEL to null, shown(airtel))
        assertEquals(Network.AIRTEL to null, shown(airtel.copy(query = "0730000001")))
        assertEquals(Network.MTN to Network.MTN, shown(airtel.copy(query = "078")))
        assertEquals("a name says nothing", Network.AIRTEL to null, shown(airtel.copy(query = "aline")))
        assertEquals("a shop is on neither", null to null, shown(PayForm(PayeeKind.SHOP, query = "0730")))
    }

    @Test
    fun `what you say of a number holds while you finish it, and not for the next one`() {
        fun shown(form: PayForm) = build(form).let { it.network to it.startsLike }
        val said = PayForm(query = "0780").to(PayRoute.EKASH_NUMBER)
        assertEquals(Network.AIRTEL to Network.MTN, shown(said))
        assertEquals(Network.AIRTEL to Network.MTN, shown(said.copy(query = "0780000001")))
        assertEquals("another start is another number", Network.MTN to Network.MTN, shown(said.copy(query = "0790000001")))
        val someone = said.withPayee(KnownPayee(PayeeKind.NUMBER, "0780000001", given = "From your contacts"))
        assertEquals(Network.MTN to Network.MTN, shown(someone))
        assertEquals(Network.AIRTEL to Network.MTN, shown(someone.to(PayRoute.EKASH_NUMBER)))
        assertEquals("back to choosing, on the page you see", Network.AIRTEL to null, shown(someone.withoutPayee(Network.AIRTEL)))
    }

    @Test
    fun `offers the people on Airtel apart, and finds everyone by name`() {
        val people = data(sent("GRACE INGABIRE", 5_000), toAirtel("SANDRINE UWERA", 9_000), saved = listOf(aline, aline.copy(id = 5, digits = "0720000002", name = "Patrick")))
        fun offered(form: PayForm) = build(form, people).choices.map { it.name }
        assertEquals(listOf("My sister", "Grace Ingabire"), offered(PayForm()))
        assertEquals(listOf("Patrick", "Sandrine Uwera"), offered(airtel))
        assertEquals("nothing is typed yet", listOf("Patrick", "Sandrine Uwera"), offered(airtel.copy(query = "+")))
        assertEquals(listOf("Sandrine Uwera"), offered(PayForm(query = "sandrine")))
        assertEquals(listOf("Grace Ingabire"), offered(airtel.copy(query = "grace")))
        assertEquals("nobody there yet", emptyList<String>(), build(airtel, data(sent("GRACE INGABIRE", 5_000))).choices.map { it.name })
    }

    @Test
    fun `someone paid on Airtel is paid there again, unless you give another number of theirs`() {
        val data = data(toAirtel("SANDRINE UWERA", 9_000))
        val form = PayForm(picked = data.people.single(), amountText = "9000")
        assertEquals(Network.AIRTEL, build(form, data).network)
        assertEquals(PayRoute.EKASH_NUMBER, build(form.copy(digits = "0730000001"), data).payment?.route)
        assertEquals("they have an MTN number too", PayRoute.MOMO_NUMBER, build(form.copy(digits = "0780000001"), data).payment?.route)
        assertEquals("a start that tells nothing", PayRoute.EKASH_NUMBER, build(form.copy(digits = "0750000001"), data).payment?.route)
        assertEquals("only what is new needs saying", listOf(null, Network.MTN), listOf("0730000001", "0780000001").map { build(form.copy(digits = it), data).startsLike })
        assertEquals("before there is a number", Network.MTN, build(form.to(PayRoute.MOMO_NUMBER), data).network)

        val grace = data(sent("GRACE INGABIRE", 5_000))
        val moved = PayForm(picked = grace.people.single(), digits = "0730000001", amountText = "5000")
        assertEquals("never an Airtel number in MTN's own code", PayRoute.EKASH_NUMBER, build(moved, grace).payment?.route)
    }

    // One page after the other

    @Test
    fun `asks how much once it is clear who gets it, and not before you say that a number is right`() {
        val data = data(sent("Silas S.", 5_000), saved = listOf(aline, account))
        fun page(form: PayForm) = build(form, data).step
        assertEquals(PayStep.WHO, page(PayForm()))
        assertEquals("one digit may still be wrong", PayStep.WHO, page(PayForm(query = "0780000001")))
        assertEquals(PayStep.HOW_MUCH, page(PayForm(query = "0780000001", step = PayStep.HOW_MUCH)))
        assertEquals("not a whole number yet", PayStep.WHO, page(PayForm(query = "078", step = PayStep.HOW_MUCH)))
        val (sister, silas) = data.people.partition { it.digits != null }.let { it.first.single() to it.second.single() }
        assertEquals("a tap says it all", PayStep.HOW_MUCH, page(PayForm(query = "sis").withPayee(sister)))
        assertEquals("their number is missing", PayStep.WHO, page(PayForm(query = "sil").withPayee(silas)))
        assertEquals(PayStep.WHO, page(PayForm().withPayee(silas).copy(digits = "0780000003")))
        assertEquals("your one account needs no choosing", PayStep.HOW_MUCH, page(PayForm(PayeeKind.BANK)))
        assertEquals("unless you came to choose", PayStep.WHO, page(PayForm().to(PayRoute.EKASH_ACCOUNT)))
    }

    @Test
    fun `going back to who gets it keeps how much`() {
        val form = PayForm(query = "0780000001", step = PayStep.HOW_MUCH).typing("5000")
        assertEquals(PayStep.WHO to "5000", form.looking("ali").let { it.step to it.amountText })
        assertEquals("5000", form.withoutPayee().amountText)
        val sister = data(saved = listOf(aline)).people.single()
        val other = form.withPayee(sister).looking("grace")
        assertEquals("looking for someone else lets go of the one before", listOf(null, "grace", "5000"), listOf(other.picked, other.query, other.amountText))
    }

    @Test
    fun `lists the others under the one you chose`() {
        val data = data(sent("GRACE INGABIRE", 5_000), saved = listOf(aline))
        val sister = data.people.first { it.digits != null }
        assertEquals(listOf("Grace Ingabire"), build(PayForm().withPayee(sister), data).choices.map { it.name })
        assertEquals("only their number is missing", emptyList<String>(), build(PayForm().withPayee(data.people.last()), data).choices.map { it.name })
    }

    // How much

    @Test
    fun `an amount grows and shrinks by the keys, and never beyond what fits`() {
        fun PayForm.press(vararg keys: String) = keys.fold(this) { form, key -> if (key == "<") form.takingBack() else form.typing(key) }.amountText
        val empty = PayForm()
        assertEquals("12500", empty.press("1", "2", "5", "0", "0"))
        assertEquals("a first nought says nothing", "5", empty.press("0", "000", "5"))
        assertEquals("5000", empty.press("5", "000"))
        assertEquals("12", empty.press("1", "2", "5", "<"))
        assertEquals("", empty.press("1", "<", "<"))
        assertEquals("three noughts go in whole or not at all", "1234560", empty.press("123456", "000", "0"))
        assertEquals("99999999", empty.press("99999999", "9"))
    }

    @Test
    fun `takes an amount however it is typed, up to what MoMo sends`() {
        assertEquals(12_500L, PayForm().withAmount("12,500 RWF").amountMinor)
        assertEquals(500L, PayForm().withAmount("00500").amountMinor)
        assertNull(PayForm().withAmount("0").amountMinor)
        assertNull(PayForm().withAmount("").amountMinor)
        val most = build(PayForm(query = "0780000001", amountText = "10000000"))
        assertNull(most.missing)
        val more = build(PayForm(query = "0780000001").withAmount("10000001"))
        assertTrue(more.tooLarge)
        assertEquals(Missing.AMOUNT, more.missing)
        assertNull(more.payment)
    }

    @Test
    fun `counts the fee, and says where the rest would come from`() {
        fun cost(form: PayForm) = build(form).cost!!
        val sent = cost(PayForm(query = "0780000001", amountText = "20000"))
        assertEquals(listOf(250L, 39_750L), listOf(sent.feeMinor, sent.leftMinor))
        assertEquals(20L, cost(PayForm(query = "0730000001", amountText = "20000")).feeMinor)
        assertEquals(0L, cost(PayForm(PayeeKind.SHOP, query = "052341", amountText = "20000")).feeMinor)
        assertTrue(cost(PayForm(query = "0780000001", amountText = "60000")).tooMuch)
        assertNull("nothing typed, nothing to count", build(PayForm(query = "0780000001")).cost)
        assertNull("no message with a balance yet", build(PayForm(query = "0780000001", amountText = "500"), data(momo = null)).cost!!.leftMinor)
    }

    @Test
    fun `offers what you paid them last, then round amounts`() {
        val data = data(shop("HILLVIEW MARKET 052341", 9_400), shop("HILLVIEW MARKET 052341", 1_000, now.minusDays(9)))
        assertEquals(listOf(9_400L, 1_000L, 2_000L, 5_000L), build(PayForm(PayeeKind.SHOP, picked = data.shops.single()), data).quickAmounts)
        assertEquals(listOf(1_000L, 2_000L, 5_000L, 10_000L), build(PayForm()).quickAmounts)
    }

    @Test
    fun `what is left today goes down by what a payment costs`() {
        val plan = PlanSettings(salaryMinor = 900_000, savePercent = 0)
        val data = data(tx(Template.MOMO_RECEIVED, "BRIGHTWAVE LTD", 900_000, now.minusDays(1), direction = Direction.CREDIT), momo = 600_000, plan = plan)
        val now = build(PayForm(query = "0780000001"), data).left!!
        assertEquals("nothing is paid yet", now.shareMinor, now.leftMinor)
        assertEquals(now.leftMinor - 60_250, build(PayForm(query = "0780000001", amountText = "60000"), data).left!!.leftMinor)
        assertNull("your own money moving", build(PayForm(PayeeKind.BANK, amountText = "60000"), data).left)
    }

    @Test
    fun `a payment to make takes nothing from today, as it was set aside`() {
        val tuition = PlannedPaymentEntity(1, "Tuition", 450_000, "RWF", monthly = false, createdAt = now.minusDays(10).ms(), utcOffsetSeconds = zone.totalSeconds)
        val data = data(shop("SOMEWHERE", 4_000), planned = listOf(tuition), momo = 800_000)
        val state = build(PayForm(PayeeKind.SHOP, query = "052341", amountText = "450000"), data)
        assertEquals("Tuition", state.planned)
        assertEquals(build(PayForm(PayeeKind.SHOP, query = "052341"), data).left!!.leftMinor, state.left!!.leftMinor)
        assertNull(build(PayForm(PayeeKind.SHOP, query = "052341", amountText = "45000"), data).planned)
    }

    // What for

    @Test
    fun `files it as it will be once MoMo's message is in`() {
        val rule = CategoryRuleEntity("n:ALINE UWASE", Categories.GIFTS.key, "Aline Uwase", 0)
        fun filed(form: PayForm, data: PayData = data()) = build(form, data).filed?.let { it.category to it.source }
        assertEquals(Categories.TRANSPORT to CategorySource.GUESS, filed(PayForm(query = "0780000001", amountText = "1500")))
        assertEquals(Categories.SENT_PEOPLE to CategorySource.AUTO, filed(PayForm(query = "0780000001", amountText = "15000")))
        assertEquals(Categories.GIFTS to CategorySource.RULE, filed(PayForm(query = "0780000001", amountText = "1500"), data(saved = listOf(aline), rules = listOf(rule))))
        assertEquals(Categories.HEALTH to CategorySource.YOU, filed(PayForm(query = "0780000001", amountText = "1500", categoryKey = Categories.HEALTH.key)))
        assertNull("no one to say it of yet", filed(PayForm(amountText = "1500")))
        assertNull("your own money", filed(PayForm(PayeeKind.BANK, amountText = "1500"), data(saved = listOf(account))))
    }

    @Test
    fun `paying back what you owe is a loan, and anything well above it isn't`() {
        val borrowed = tx(Template.MOMO_RECEIVED, "GRACE INGABIRE", 30_000, direction = Direction.CREDIT, category = Categories.LOANS.key)
        val data = data(borrowed, saved = listOf(aline.copy(name = null, momoName = "GRACE INGABIRE")))
        fun filed(amount: String) = build(PayForm(query = "0780000001", amountText = amount), data).filed
        assertEquals(Filed(Categories.LOANS, CategorySource.LOAN), filed("30000"))
        assertEquals(Filed(Categories.LOANS, CategorySource.LOAN), filed("10000"))
        assertEquals(Categories.SENT_PEOPLE, filed("90000")?.category)
    }

    // Twice

    @Test
    fun `warns about paying the same again within minutes`() {
        val paid = data(sent("ALINE UWASE", 5_000, now.minusMinutes(4)), saved = listOf(aline))
        val form = PayForm(query = "0780000001", amountText = "5000")
        assertEquals(SamePayment(now.minusMinutes(4), confirmed = true), build(form, paid).same)
        assertNull("another amount", build(form.withAmount("6000"), paid).same)
        assertNull("someone else", build(form.copy(query = "0780000002"), paid).same)
        assertNull("a while ago", build(form, data(sent("ALINE UWASE", 5_000, now.minusMinutes(40)), saved = listOf(aline))).same)
    }

    @Test
    fun `warns about a code opened moments ago that MoMo hasn't answered`() {
        fun opened(at: LocalDateTime) = StartedPaymentEntity(
            id = 1, route = PayRoute.MOMO_NUMBER, digits = "0780000001", name = null, momoName = null, amountMinor = 5_000,
            startedAt = at.ms(), utcOffsetSeconds = zone.totalSeconds, categoryKey = null, note = null, loanWith = null,
        )
        val form = PayForm(query = "0780000001", amountText = "5000")
        assertEquals(SamePayment(now.minusMinutes(2), confirmed = false), build(form, data(waiting = listOf(opened(now.minusMinutes(2))))).same)
        assertNull(build(form, data(waiting = listOf(opened(now.minusMinutes(20))))).same)
        assertNull("the same number on Airtel is another payment", build(form.to(PayRoute.EKASH_NUMBER), data(waiting = listOf(opened(now)))).same)
    }

    // From a past payment, or a loan

    @Test
    fun `pays the same again, to the same one`() {
        val past = sent("ALINE UWASE", 7_500, category = Categories.GIFTS.key)
        val data = data(past, shop("HILLVIEW MARKET 052341", 9_400), saved = listOf(aline))
        val person = PayUi.again(data.ledger.rows.first { it.id == past.id }, data)
        assertEquals(listOf(PayeeKind.NUMBER, "0780000001", "7500", Categories.GIFTS.key), listOf(person.kind, person.picked?.digits, person.amountText, person.categoryKey))
        assertNull("ready to pay", build(person, data).missing)
        val market = PayUi.again(data.ledger.rows.first { it.entity.template == Template.MOMO_MERCHANT_PAYMENT }, data)
        assertEquals(listOf(PayeeKind.SHOP, "052341", "9400"), listOf(market.kind, market.picked?.digits, market.amountText))
    }

    @Test
    fun `pays again someone two people share a name with, once you give the number`() {
        val past = sent("Silas S.", 7_500, phone = "*********996")
        val data = data(past, saved = listOf(aline.copy(momoName = "Silas S."), aline.copy(id = 5, digits = "0780000002", momoName = "Silas S.")))
        val form = PayUi.again(data.ledger.rows.single(), data)
        assertNull(form.picked!!.digits)
        assertEquals("996", form.picked!!.numberEnd)
        assertEquals(Missing.DIGITS, build(form, data).missing)
    }

    @Test
    fun `pays again on Airtel whoever was paid there`() {
        val past = toAirtel("SANDRINE UWERA", 9_000)
        val twoOfThem = listOf(aline.copy(momoName = "SANDRINE UWERA"), aline.copy(id = 5, digits = "0730000002", momoName = "SANDRINE UWERA"))
        val data = data(past, saved = twoOfThem)
        val form = PayUi.again(data.ledger.rows.single(), data)
        assertNull("which of them, the message doesn't say", form.picked!!.digits)
        assertEquals(Network.AIRTEL, build(form, data).network)
        assertEquals(PayRoute.EKASH_NUMBER, build(form.copy(digits = "0730000002"), data).payment?.route)
    }

    @Test
    fun `pays again to your own account by eKash`() {
        val moved = tx(Template.MOMO_BANK_TRANSFER, "JEAN MUGISHA", 50_000, bank = "IMBANK")
        val data = data(moved, saved = listOf(account))
        val form = PayUi.again(data.ledger.rows.single(), data)
        assertEquals(PayRoute.EKASH_ACCOUNT, build(form, data).payment?.route)
        assertEquals(50_000L, build(form, data).payment?.amountMinor)
    }

    @Test
    fun `pays back all that is owed`() {
        val borrowed = tx(Template.MOMO_RECEIVED, "GRACE INGABIRE", 30_000, direction = Direction.CREDIT, category = Categories.LOANS.key)
        val back = sent("GRACE INGABIRE", 10_000, now.minusDays(1), category = Categories.LOANS.key)
        val data = data(borrowed, back, saved = listOf(aline.copy(name = null, momoName = "Grace I.")))
        val state = build(PayUi.payBack(data.ledger.loans.accounts.single(), data), data)
        assertEquals("Grace I.", state.payee?.name)
        assertEquals(20_000L, state.payment?.amountMinor)
        assertEquals("Grace Ingabire", state.payment?.loanWith)
        assertEquals(Categories.LOANS, state.filed?.category)
    }

    @Test
    fun `someone else than the loan was with is an ordinary payment`() {
        val form = PayForm(query = "0780000001", categoryKey = Categories.LOANS.key, loanWith = "Grace Ingabire").withoutPayee()
        assertEquals(listOf(null, null, ""), listOf(form.loanWith, form.categoryKey, form.query))
        assertEquals(Categories.GIFTS.key, PayForm(categoryKey = Categories.GIFTS.key).withoutPayee().categoryKey)
    }

    // Your own accounts

    @Test
    fun `moves money to the account you used last unless you pick another`() {
        val other = SavedPayee(3, PayeeKind.BANK, "99990000111122", name = "Savings", lastUsedAt = now.minusDays(2))
        val data = data(saved = listOf(account.copy(lastUsedAt = now.minusDays(9)), other))
        assertEquals("Savings", build(PayForm(PayeeKind.BANK), data).payee?.name)
        assertEquals("I&M Bank", build(PayForm(PayeeKind.BANK, picked = data.accounts.last()), data).payee?.name)
        assertEquals(Missing.PAYEE, build(PayForm(PayeeKind.BANK, adding = true, amountText = "5000"), data).missing)
        assertEquals(Missing.PAYEE, build(PayForm(PayeeKind.BANK, amountText = "5000")).missing)
    }

    @Test
    fun `offers the account MoMo's messages name, and checks the one you type against them`() {
        fun fromBank(account: String) = tx(
            Template.MOMO_RECEIVED_WITH_SENDER_INFO, "JEAN MUGISHA", 50_000, direction = Direction.CREDIT, bank = "IMBANK",
            description = "Sender:JEAN MUGISHA,AcctId:$account,FSP:IM Bank", category = Categories.TRANSFERS.key,
        )
        val whole = data(fromBank("20000000123"))
        assertEquals("20000000123", build(PayForm(PayeeKind.BANK), whole).accountOffered)
        assertNull("it is saved already", build(PayForm(PayeeKind.BANK, adding = true), data(fromBank("20000000123"), saved = listOf(account))).accountOffered)
        val masked = data(fromBank("XXXXXXXX123"))
        assertNull(build(PayForm(PayeeKind.BANK), masked).accountOffered)
        assertEquals("123", build(PayForm(PayeeKind.BANK, digits = "20000000124"), masked).shouldEndWith)
        assertNull(build(PayForm(PayeeKind.BANK, digits = "20000000123"), masked).shouldEndWith)
        assertNull("another bank's", build(PayForm(PayeeKind.BANK, digits = "20000000124", label = "Savings"), masked).shouldEndWith)
    }

    @Test
    fun `another kind of payee keeps how much, another network also who`() {
        val form = airtel.copy(query = "0780000001", amountText = "5000", note = "Lunch", categoryKey = Categories.GIFTS.key)
        val shop = PayForm(PayeeKind.SHOP, amountText = "5000", note = "Lunch", step = PayStep.WHO)
        assertEquals(shop, form.to(PayRoute.MOMO_PAY))
        assertEquals(shop, shop.to(PayRoute.MOMO_PAY))
        assertEquals(airtel.copy(amountText = "5000", note = "Lunch", step = PayStep.WHO), shop.to(PayRoute.EKASH_NUMBER))
        val mtn = form.to(PayRoute.MOMO_NUMBER)
        assertEquals(form.copy(network = Network.MTN, networkFor = "078"), mtn)
        assertEquals(form.copy(networkFor = "078"), mtn.to(PayRoute.EKASH_NUMBER))
    }

    @Test
    fun `half a year of payments has regulars to pick from`() {
        val state = PayUi.build(PayForm(), SampleData.payData(), now)
        assertNotNull(state.choices.firstOrNull { it.name == "Aline" })
        assertTrue("the ones with a number first", state.choices.first().digits != null)
    }
}

package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.insights.Categories
import app.myfinance.parser.Template
import app.myfinance.pay.CodeWay
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.NewPayment
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SimCard
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the page of an opened payment says. People, numbers and codes are made up. */
class StartedUiTest {
    private fun opened(route: PayRoute, digits: String, name: String? = null, momoName: String? = null) = StartedPaymentEntity(
        id = 1, route = route, digits = digits, name = name, momoName = momoName, amountMinor = 5_000, startedAt = 0, utcOffsetSeconds = 7_200,
    )

    private fun ui(payment: StartedPaymentEntity, filledIn: FilledIn = FilledIn.ALL, way: CodeWay = CodeWay.start(payment.route)) =
        StartedUi.of(payment, null, filledIn, way)

    private fun words(payment: StartedPaymentEntity) = ui(payment).let { listOf(it.name, it.to, it.nameAtMtn) }

    @Test
    fun `names who it goes to, and what MTN should call them`() {
        assertEquals(listOf("My sister", "0780 000 001", "Aline Uwase"), words(opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE")))
        assertEquals(listOf("Aline Uwase", "0780 000 001", "Aline Uwase"), words(opened(PayRoute.MOMO_NUMBER, "0780000001", momoName = "ALINE UWASE")))
        assertEquals("a number says it all", listOf("0780 000 001", null, null), words(opened(PayRoute.MOMO_NUMBER, "0780000001")))
        assertEquals(listOf("Hillview Market", "052341", "Hillview Market"), words(opened(PayRoute.MOMO_PAY, "052341", momoName = "HILLVIEW MARKET 052341")))
        assertEquals(listOf("I&M Bank", "•••• 123", null), words(opened(PayRoute.EKASH_ACCOUNT, "20000000123", "I&M Bank")))
    }

    @Test
    fun `is the same before anything is opened`() {
        val sister = KnownPayee(PayeeKind.NUMBER, "0780000001", given = "My sister", momoName = "ALINE UWASE")
        val ready = StartedUi.of(NewPayment(PayRoute.MOMO_NUMBER, sister, 5_000), FilledIn.ALL)
        assertEquals(ui(opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE")).copy(id = 0), ready)
        assertEquals("to My sister, 0780 000 001", PayText.toWhom(ready))
        assertEquals("to 0780 000 001", PayText.toWhom(ui(opened(PayRoute.MOMO_NUMBER, "0780000001"))))
    }

    @Test
    fun `knows the code it opened, and a surer one where there is one`() {
        fun codes(route: PayRoute, digits: String) = FilledIn.entries.map { ui(opened(route, digits), it) }.map { it.code to it.surer }
        assertEquals(
            listOf("*182#" to null, "*182*1*1#" to FilledIn.NOTHING, "*182*1*1*0780000001#" to FilledIn.KIND, "*182*1*1*0780000001*5000#" to FilledIn.KIND),
            codes(PayRoute.MOMO_NUMBER, "0780000001"),
        )
        assertEquals(
            listOf("*182*8*1*052341#" to FilledIn.NOTHING, "*182*8*1*052341*5000#" to FilledIn.PAYEE),
            codes(PayRoute.MOMO_PAY, "052341").drop(2),
        )
    }

    @Test
    fun `says what MoMo's message said, once it is in`() {
        val message = SampleData.schoolFees.copy(
            id = 7, walletId = 1, amountMinor = 5_000, feeMinor = 100, balanceAfterMinor = 41_300, counterparty = "ALINE UWASE", description = null,
            template = Template.MOMO_P2P_SENT,
        )
        val ledger = AnalyticsRepository.build(listOf(message), SampleData.wallets, emptyList())
        val paid = opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister").copy(status = PaymentStatus.PAID, transactionId = 7)
        fun said(payment: StartedPaymentEntity, ledger: Ledger?) = StartedUi.of(payment, ledger, FilledIn.ALL, CodeWay.start(payment.route)).paid
        assertEquals(StartedUi.Paid(7, 5_000, 100, 41_300, "Aline Uwase", Categories.SENT_PEOPLE), said(paid, ledger))
        assertEquals("another amount was typed in MTN's window", 5_000L, said(paid.copy(amountMinor = 500), ledger)?.amountMinor)
        assertNull("not paid", said(paid.copy(status = PaymentStatus.WAITING), ledger))
        assertEquals("the ledger hasn't read it yet", StartedUi.Paid(7, 5_000, 0, null, null, null), said(paid, null))
    }

    @Test
    fun `offers less to type once a payment went through with less filled in`() {
        val paid = opened(PayRoute.EKASH_NUMBER, "0730000001").copy(status = PaymentStatus.PAID, transactionId = 7)
        val menu = CodeWay(works = FilledIn.KIND, most = FilledIn.ALL)
        fun less(filledIn: FilledIn, way: CodeWay) = ui(paid, filledIn, way).paid?.less
        assertEquals(StartedUi.LessToType(FilledIn.ALL, chosen = false), less(FilledIn.KIND, menu))
        assertEquals(StartedUi.LessToType(FilledIn.ALL, chosen = true), less(FilledIn.KIND, menu.trying()))
        assertNull("it was tried with this one", less(FilledIn.ALL, menu.trying().usedFor(1)))
        assertNull("you said no", less(FilledIn.KIND, menu.enough()))
        assertNull("not how such payments go now", less(FilledIn.NOTHING, menu))
        assertNull("nothing left to save", less(FilledIn.ALL, CodeWay.start(paid.route)))
        assertNull("only once it's paid", ui(paid.copy(status = PaymentStatus.WAITING), FilledIn.KIND, menu).paid)
    }

    @Test
    fun `tells what to do in MTN's window, starting from where the code went`() {
        val sister = opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE")
        val payment = ui(sister)
        assertEquals(listOf("Check the name MTN shows", "Type your MoMo PIN there"), PayText.steps(payment, Opened.DIALLED).map { it.title })
        assertEquals("It should be Aline Uwase.", PayText.steps(payment, Opened.DIALLED).first().text)
        assertEquals("Type the amount" to "5000", PayText.steps(ui(sister, FilledIn.PAYEE)).first().let { it.title to it.text })
        assertEquals("It should be your own.", PayText.steps(ui(opened(PayRoute.EKASH_ACCOUNT, "20000000123", "I&M Bank"))).first().text)

        fun dialer(severalSims: Boolean) = PayText.steps(payment, Opened.IN_DIALER, severalSims).first()
        assertEquals(PayText.Step("Tap the call button", "The code is already filled in."), dialer(severalSims = false))
        assertEquals("The code is already filled in. Call from the SIM with your MoMo.", dialer(severalSims = true).text)
    }

    @Test
    fun `tells what to paste and type in MTN's menu`() {
        fun first(route: PayRoute, digits: String) = PayText.steps(ui(opened(route, digits), FilledIn.KIND)).take(2).map { it.title to it.text }
        val paste = "Press and hold where you type, then tap Paste."
        assertEquals(
            listOf("Paste the number" to "0780 000 001 is copied for you. $paste", "Type the amount" to "5000"),
            first(PayRoute.MOMO_NUMBER, "0780000001"),
        )
        assertEquals("not shown in full", "Paste your account number" to "It is copied for you. $paste", first(PayRoute.EKASH_ACCOUNT, "20000000123").first())
        assertEquals(
            listOf("Tap the call button", "Paste the number", "Type the amount", "Check the name MTN shows", "Type your MoMo PIN there"),
            PayText.steps(ui(opened(PayRoute.EKASH_NUMBER, "0730000001"), FilledIn.KIND), Opened.IN_DIALER).map { it.title },
        )
    }

    /** By their names: MTN has numbered them differently over time. */
    @Test
    fun `tells what to choose in MTN's whole menu`() {
        fun first(route: PayRoute, digits: String) = PayText.steps(ui(opened(route, digits), FilledIn.NOTHING)).take(2).map { it.title }
        fun choice(route: PayRoute, digits: String) = PayText.steps(ui(opened(route, digits), FilledIn.NOTHING)).first().let { it.title to it.text }
        assertEquals(listOf("Choose Send money", "Paste the number"), first(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals("Choose Send money" to "Then to another MTN number.", choice(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals("Choose Send money" to "Then to an Airtel number, by eKash.", choice(PayRoute.EKASH_NUMBER, "0730000001"))
        assertEquals("Choose Send money" to "Then to a bank account, by eKash.", choice(PayRoute.EKASH_ACCOUNT, "20000000123"))
        assertEquals("Choose MoMoPay" to "Then to pay a shop.", choice(PayRoute.MOMO_PAY, "052341"))
    }

    @Test
    fun `says all there is to do before MTN's window covers the page`() {
        assertEquals("Next, MTN asks for your PIN. This app never sees it.", PayText.asks(PayeeKind.BANK, FilledIn.ALL))
        assertEquals("Next, MTN asks how much and for your PIN. This app never sees it.", PayText.asks(PayeeKind.SHOP, FilledIn.PAYEE))
        assertEquals(
            "Next, MTN asks for your account number, how much and your PIN. The account number gets copied for you to paste.",
            PayText.asks(PayeeKind.BANK, FilledIn.KIND),
        )
        assertEquals(
            "Next, choose MoMoPay in MTN's menu. It then asks for the shop's code, how much and your PIN. The code gets copied for you to paste.",
            PayText.asks(PayeeKind.SHOP, FilledIn.NOTHING),
        )
    }

    @Test
    fun `says what to do when MTN refuses the code`() {
        fun refused(route: PayRoute, digits: String, filledIn: FilledIn) =
            ui(opened(route, digits), filledIn).let { PayText.openSurer(it.surer!!) to PayText.refused(it, it.surer!!) }
        val paste = "The number gets copied: press and hold to paste it there, then type 5000, then your PIN."
        assertEquals("Open MTN's menu" to "Go through MTN's menu instead. $paste", refused(PayRoute.EKASH_NUMBER, "0730000001", FilledIn.ALL))
        assertEquals(
            "Open MTN's whole menu" to "Try MTN's whole menu. Choose Send money there, then to an Airtel number, by eKash. $paste",
            refused(PayRoute.EKASH_NUMBER, "0730000001", FilledIn.KIND),
        )
        assertEquals(
            "Open it without the amount" to "Let MTN ask how much instead. Type 5000 there, then your PIN.",
            refused(PayRoute.MOMO_PAY, "052341", FilledIn.ALL),
        )
        val work = SimCard(id = 3, slot = 1, name = "Work", mtn = true)
        assertEquals("MTN says no at once when a SIM has no MoMo. This went out on SIM 1, Work.", PayText.refusedOnSim(work))
        assertEquals("Use SIM 1 instead", PayText.openOnSim(work))
        assertEquals("one without a name", "SIM 2", PayText.sim(SimCard(id = 7, slot = 2, name = "", mtn = null)))
    }

    @Test
    fun `says what the app can fill in the next time`() {
        val careful = "If MTN refuses that, nothing is paid, and the app goes back to this way."
        assertEquals(
            "The app can fill in your account number and the amount too, so that MTN only asks for your PIN. $careful",
            PayText.typeLess(PayeeKind.BANK, FilledIn.KIND, FilledIn.ALL),
        )
        assertEquals("The app can fill in the amount too, so that MTN only asks for your PIN. $careful", PayText.typeLess(PayeeKind.SHOP, FilledIn.PAYEE, FilledIn.ALL))
        assertEquals(
            "The app can choose Send money for you, so that MTN only asks for the number, how much and your PIN. $careful",
            PayText.typeLess(PayeeKind.NUMBER, FilledIn.NOTHING, FilledIn.KIND),
        )
        assertEquals("The next time, MTN only asks for your PIN.", PayText.lessNextTime(PayeeKind.NUMBER, FilledIn.ALL))
    }
}

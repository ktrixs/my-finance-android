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
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the page of an opened payment says. People, numbers and codes are made up. */
class StartedUiTest {
    private fun opened(route: PayRoute, digits: String, name: String? = null, momoName: String? = null) = StartedPaymentEntity(
        id = 1, route = route, digits = digits, name = name, momoName = momoName, amountMinor = 5_000, startedAt = 0, utcOffsetSeconds = 7_200,
    )

    private fun ui(payment: StartedPaymentEntity, filledIn: FilledIn = CodeWay.sure(payment.route), way: CodeWay = CodeWay.startOf(payment.route)) =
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
        val ready = StartedUi.of(NewPayment(PayRoute.MOMO_NUMBER, sister, 5_000), FilledIn.NOTHING)
        assertEquals(ui(opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE")).copy(id = 0), ready)
        assertEquals("to My sister, 0780 000 001", PayText.toWhom(ready))
        assertEquals("to 0780 000 001", PayText.toWhom(ui(opened(PayRoute.MOMO_NUMBER, "0780000001"))))
    }

    @Test
    fun `knows the code it opened, and a surer one where there is one`() {
        fun codes(route: PayRoute, digits: String) = FilledIn.entries.map { ui(opened(route, digits), it) }.map { it.code to it.surer }
        assertEquals(
            listOf("*182*1*1#" to null, "*182*1*1*0780000001#" to FilledIn.NOTHING, "*182*1*1*0780000001*5000#" to FilledIn.PAYEE),
            codes(PayRoute.MOMO_NUMBER, "0780000001"),
        )
        assertEquals(listOf("*182*8*1*052341#" to null, "*182*8*1*052341*5000#" to FilledIn.PAYEE), codes(PayRoute.MOMO_PAY, "052341").drop(1))
    }

    @Test
    fun `says what MoMo's message said, once it is in`() {
        val message = SampleData.schoolFees.copy(
            id = 7, walletId = 1, amountMinor = 5_000, feeMinor = 100, balanceAfterMinor = 41_300, counterparty = "ALINE UWASE", description = null,
            template = Template.MOMO_P2P_SENT,
        )
        val ledger = AnalyticsRepository.build(listOf(message), SampleData.wallets, emptyList())
        val paid = opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister").copy(status = PaymentStatus.PAID, transactionId = 7)
        val refused = CodeWay(FilledIn.NOTHING, FilledIn.NOTHING)
        fun said(payment: StartedPaymentEntity, ledger: Ledger?) = StartedUi.of(payment, ledger, FilledIn.NOTHING, refused).paid
        assertEquals(StartedUi.Paid(7, 5_000, 100, 41_300, "Aline Uwase", Categories.SENT_PEOPLE), said(paid, ledger))
        assertEquals("another amount was typed in MTN's window", 5_000L, said(paid.copy(amountMinor = 500), ledger)?.amountMinor)
        assertNull("not paid", said(paid.copy(status = PaymentStatus.WAITING), ledger))
        assertEquals("the ledger hasn't read it yet", StartedUi.Paid(7, 5_000, 0, null, null, null), said(paid, null))
    }

    @Test
    fun `offers less to type after a payment that shows how far MTN goes along`() {
        val paid = opened(PayRoute.EKASH_NUMBER, "0730000001").copy(status = PaymentStatus.PAID, transactionId = 7)
        val menu = CodeWay.startOf(PayRoute.EKASH_NUMBER)
        fun less(filledIn: FilledIn, way: CodeWay) = ui(paid, filledIn, way).paid?.less
        assertEquals(StartedUi.LessToType(FilledIn.PAYEE, chosen = false), less(FilledIn.NOTHING, menu))
        val trying = menu.trying(FilledIn.PAYEE)
        assertEquals(StartedUi.LessToType(FilledIn.PAYEE, chosen = true), less(FilledIn.NOTHING, trying))
        assertEquals("it just worked, so one step further", StartedUi.LessToType(FilledIn.ALL, chosen = false), less(FilledIn.PAYEE, trying.usedFor(1)))
        assertNull("another payment is still trying it out", less(FilledIn.PAYEE, trying.usedFor(2)))
        assertNull("you said no", less(FilledIn.NOTHING, menu.enough()))
        assertNull("not how such payments go now", less(FilledIn.ALL, menu))
        assertNull("only once it's paid", ui(paid.copy(status = PaymentStatus.WAITING), FilledIn.NOTHING, menu).paid)
    }

    @Test
    fun `tells what to do in MTN's window, starting from where the code went`() {
        val sister = opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE")
        val payment = ui(sister, FilledIn.ALL)
        assertEquals(listOf("Check the name MTN shows", "Type your MoMo PIN there"), PayText.steps(payment, Opened.DIALLED).map { it.title })
        assertEquals("It should be Aline Uwase.", PayText.steps(payment, Opened.DIALLED).first().text)
        assertEquals("Tap the call button", PayText.steps(payment, Opened.IN_DIALER).first().title)
        assertEquals("Type the amount" to "5000", PayText.steps(ui(sister, FilledIn.PAYEE)).first().let { it.title to it.text })
        assertEquals("It should be your own.", PayText.steps(ui(opened(PayRoute.EKASH_ACCOUNT, "20000000123", "I&M Bank"), FilledIn.ALL)).first().text)
    }

    @Test
    fun `tells what to paste and type in MTN's menu`() {
        fun first(route: PayRoute, digits: String) = PayText.steps(ui(opened(route, digits), FilledIn.NOTHING)).take(2).map { it.title to it.text }
        val paste = "Press and hold where you type, then tap Paste."
        assertEquals(
            listOf("Paste the number" to "0780 000 001 is copied for you. $paste", "Type the amount" to "5000"),
            first(PayRoute.MOMO_NUMBER, "0780000001"),
        )
        assertEquals("not shown in full", "Paste your account number" to "It is copied for you. $paste", first(PayRoute.EKASH_ACCOUNT, "20000000123").first())
        assertEquals(
            listOf("Tap the call button", "Paste the number", "Type the amount", "Check the name MTN shows", "Type your MoMo PIN there"),
            PayText.steps(ui(opened(PayRoute.EKASH_NUMBER, "0730000001")), Opened.IN_DIALER).map { it.title },
        )
    }

    @Test
    fun `says all there is to do before MTN's window covers the page`() {
        assertEquals(
            "Next, MTN asks for your account number, how much and your PIN. The account number gets copied for you to paste.",
            PayText.asks(PayeeKind.BANK, FilledIn.NOTHING),
        )
        fun refused(route: PayRoute, digits: String, filledIn: FilledIn) = ui(opened(route, digits), filledIn).let { PayText.refused(it, it.surer!!) }
        assertEquals(
            "Use MTN's own menu, like before. The number gets copied: press and hold to paste it there, then type 5000, then your PIN.",
            refused(PayRoute.EKASH_NUMBER, "0730000001", FilledIn.PAYEE),
        )
        assertEquals("Let MTN ask how much, like before. Type 5000 there, then your PIN.", refused(PayRoute.MOMO_PAY, "052341", FilledIn.ALL))
        assertEquals(
            "The app can fill in your account number too, so that MTN only asks how much and for your PIN. If MTN refuses that, nothing is paid, " +
                "and the app goes back to this way.",
            PayText.typeLess(PayeeKind.BANK, FilledIn.PAYEE),
        )
    }
}

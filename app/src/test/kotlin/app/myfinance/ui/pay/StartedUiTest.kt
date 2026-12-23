package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.insights.Categories
import app.myfinance.parser.Template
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

    private fun words(payment: StartedPaymentEntity) = StartedUi.of(payment, null).let { listOf(it.name, it.to, it.nameAtMtn) }

    @Test
    fun `names who it goes to, and what MTN should call them`() {
        assertEquals(listOf("My sister", "0780 000 001", "Aline Uwase"), words(opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE")))
        assertEquals(listOf("Aline Uwase", "0780 000 001", "Aline Uwase"), words(opened(PayRoute.MOMO_NUMBER, "0780000001", momoName = "ALINE UWASE")))
        assertEquals("a number says it all", listOf("0780 000 001", null, null), words(opened(PayRoute.MOMO_NUMBER, "0780000001")))
        assertEquals(listOf("Hillview Market", "052341", "Hillview Market"), words(opened(PayRoute.MOMO_PAY, "052341", momoName = "HILLVIEW MARKET 052341")))
        assertEquals(listOf("I&M Bank", "•••• 123", null), words(opened(PayRoute.EKASH_ACCOUNT, "20000000123", "I&M Bank")))
    }

    @Test
    fun `gives the code to dial by hand`() {
        assertEquals("*182*1*1*0780000001*5000#", StartedUi.of(opened(PayRoute.MOMO_NUMBER, "0780000001"), null).code)
        assertEquals("*182*1*2*0730000001*5000#", StartedUi.of(opened(PayRoute.EKASH_NUMBER, "0730000001"), null).code)
        assertEquals("*182*1*2*20000000123*5000#", StartedUi.of(opened(PayRoute.EKASH_ACCOUNT, "20000000123"), null).code)
        assertEquals("*182*8*1*052341*5000#", StartedUi.of(opened(PayRoute.MOMO_PAY, "052341"), null).code)
    }

    @Test
    fun `gives MTN's menu, and what to paste there, in case it refuses the code`() {
        val person = StartedUi.of(opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister"), null)
        assertEquals(listOf("*182*1*1#", "0780000001"), listOf(person.menuCode, person.digits))
        val own = StartedUi.of(opened(PayRoute.EKASH_ACCOUNT, "20000000123", "I&M Bank"), null)
        assertEquals(listOf("*182*1*2#", "20000000123"), listOf(own.menuCode, own.digits))
    }

    @Test
    fun `says what MoMo's message said, once it is in`() {
        val message = SampleData.schoolFees.copy(
            id = 7, walletId = 1, amountMinor = 5_000, feeMinor = 100, balanceAfterMinor = 41_300, counterparty = "ALINE UWASE", description = null,
            template = Template.MOMO_P2P_SENT,
        )
        val ledger = AnalyticsRepository.build(listOf(message), SampleData.wallets, emptyList())
        val paid = opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister").copy(status = PaymentStatus.PAID, transactionId = 7)
        assertEquals(StartedUi.Paid(7, 100, 41_300, "Aline Uwase", Categories.SENT_PEOPLE), StartedUi.of(paid, ledger).paid)
        assertNull("not paid", StartedUi.of(paid.copy(status = PaymentStatus.WAITING), ledger).paid)
        assertEquals("the ledger hasn't read it yet", StartedUi.Paid(7, 0, null, null, null), StartedUi.of(paid, null).paid)
    }

    @Test
    fun `tells what to do in MTN's window, starting from where the code went`() {
        val payment = StartedUi.of(opened(PayRoute.MOMO_NUMBER, "0780000001", "My sister", "ALINE UWASE"), null)
        assertEquals(listOf("Check the name MTN shows", "Type your MoMo PIN there"), PayText.steps(payment, Opened.DIALLED).map { it.title })
        assertEquals("It should be Aline Uwase.", PayText.steps(payment, Opened.DIALLED).first().text)
        assertEquals("Tap the call button", PayText.steps(payment, Opened.IN_DIALER).first().title)
        val own = StartedUi.of(opened(PayRoute.EKASH_ACCOUNT, "20000000123", "I&M Bank"), null)
        assertEquals("It should be your own.", PayText.steps(own, null).first().text)
        assertEquals(PayeeKind.BANK, own.kind)
    }

    @Test
    fun `tells what to paste and type in MTN's menu`() {
        fun first(route: PayRoute, digits: String) = PayText.steps(StartedUi.of(opened(route, digits), null), Opened.DIALLED, byMenu = true).take(2).map { it.title to it.text }
        val paste = "Press and hold where you type, then tap Paste."
        assertEquals(
            listOf("Paste the number" to "It's copied: 0780 000 001. $paste", "Type the amount" to "5000"),
            first(PayRoute.MOMO_NUMBER, "0780000001"),
        )
        assertEquals("Paste the shop's code" to "It's copied: 052341. $paste", first(PayRoute.MOMO_PAY, "052341").first())
        assertEquals("not shown in full", "Paste your account number" to "It's copied. $paste", first(PayRoute.EKASH_ACCOUNT, "20000000123").first())
        val inDialer = PayText.steps(StartedUi.of(opened(PayRoute.MOMO_PAY, "052341"), null), Opened.IN_DIALER, byMenu = true)
        assertEquals(
            listOf("Tap the call button", "Paste the shop's code", "Type the amount", "Check the name MTN shows", "Type your MoMo PIN there"),
            inDialer.map { it.title },
        )
    }

    @Test
    fun `says all there is to do before the menu covers the page`() {
        fun words(route: PayRoute, digits: String) = PayText.refused(StartedUi.of(opened(route, digits), null))
        assertEquals(
            "Try MTN's own menu instead. The number gets copied: press and hold to paste it there, then type 5000, then your PIN.",
            words(PayRoute.EKASH_NUMBER, "0730000001"),
        )
        assertEquals(
            "Try MTN's own menu instead. The shop's code gets copied: press and hold to paste it there, then type 5000, then your PIN.",
            words(PayRoute.MOMO_PAY, "052341"),
        )
        assertEquals(
            "Try MTN's own menu instead. Your account number gets copied: press and hold to paste it there, then type 5000, then your PIN.",
            words(PayRoute.EKASH_ACCOUNT, "20000000123"),
        )
        assertEquals(
            "Then the code isn't the problem. MTN may have trouble right now, or can't pay this account number. Try later, or call MTN on 100.",
            PayText.refusedInMenu(PayeeKind.BANK),
        )
    }
}

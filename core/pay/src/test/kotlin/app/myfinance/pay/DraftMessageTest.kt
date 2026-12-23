package app.myfinance.pay

import app.myfinance.insights.Categories
import app.myfinance.insights.Categorizer
import app.myfinance.parser.TxKind
import app.myfinance.pay.Payments.NOW
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DraftMessageTest {
    private val aline = KnownPayee(PayeeKind.NUMBER, "0780000001", given = "My sister", momoName = "ALINE UWASE")

    private fun draft(route: PayRoute, payee: KnownPayee = aline, amount: Long = 5_000) = DraftMessage.of(route, payee, amount, 100, NOW)

    @Test
    fun `is told apart by its route, as MoMo's message is`() {
        for (route in PayRoute.entries) assertEquals(setOf(route), PaymentMatch.routesOf(draft(route)), "$route")
    }

    @Test
    fun `is the message the payment would then be tied to`() {
        for (route in PayRoute.entries) {
            val waiting = WaitingPayment(1, route, "0780000001", 5_000, NOW, momoName = "ALINE UWASE")
            assertEquals(waiting, PaymentMatch.find(draft(route), listOf(waiting)), "$route")
        }
    }

    @Test
    fun `carries MoMo's name for someone, which rules are kept under`() {
        assertEquals("ALINE UWASE", draft(PayRoute.MOMO_NUMBER).counterparty)
        assertEquals("My sister", draft(PayRoute.MOMO_NUMBER, aline.copy(momoName = null)).counterparty)
        assertEquals("250780000001", draft(PayRoute.MOMO_NUMBER).counterpartyPhone)
    }

    @Test
    fun `is filed as the payment will be`() {
        val shop = KnownPayee(PayeeKind.SHOP, "05234", momoName = "HILLVIEW SUPERMARKET")
        val filed = Categorizer()
        assertEquals(Categories.GROCERIES, filed.categorize(draft(PayRoute.MOMO_PAY, shop)).category)
        assertEquals(Categories.SENT_PEOPLE, filed.categorize(draft(PayRoute.EKASH_NUMBER)).category)
        assertEquals(Categories.TRANSPORT, filed.categorize(draft(PayRoute.MOMO_NUMBER, amount = 1_500)).category, "a moto fare")
        val account = KnownPayee(PayeeKind.BANK, "20000000123", given = "I&M Bank")
        assertEquals(TxKind.INTERNAL_TRANSFER, draft(PayRoute.EKASH_ACCOUNT, account).kind)
        assertEquals(Categories.TRANSFERS, filed.categorize(draft(PayRoute.EKASH_ACCOUNT, account)).category)
    }
}

package app.myfinance.pay

import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.pay.Payments.NOW
import app.myfinance.pay.Payments.byEkash
import app.myfinance.pay.Payments.payment
import app.myfinance.pay.Payments.toPerson
import app.myfinance.pay.Payments.toShop
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class PaymentMatchTest {
    private val started = NOW.minusMinutes(1)

    private fun waiting(
        id: Long,
        route: PayRoute = PayRoute.MOMO_NUMBER,
        digits: String = "0780000001",
        amount: Long = 5_000,
        startedAt: LocalDateTime = started,
        momoName: String? = null,
        dropped: Boolean = false,
    ) = WaitingPayment(id, route, digits, amount, startedAt, momoName, dropped)

    private fun found(message: app.myfinance.insights.Txn, vararg waiting: WaitingPayment) = PaymentMatch.find(message, waiting.toList())?.id

    @Test
    fun `finds each kind of payment by the message MoMo sends for it`() {
        val person = waiting(1)
        val airtel = waiting(2, PayRoute.EKASH_NUMBER, "0730000001")
        val bank = waiting(3, PayRoute.EKASH_ACCOUNT, "12345678002")
        val shop = waiting(4, PayRoute.MOMO_PAY, "05234")
        val all = arrayOf(person, airtel, bank, shop)
        assertEquals(1, found(toPerson("Silas S.", 5_000, phone = "2507XXXXXXXX"), *all))
        assertEquals(2, found(byEkash("SANDRINE UWERA", "AIRTEL", 5_000), *all))
        assertEquals(3, found(byEkash("JEAN MUGISHA", "IMBANK", 5_000), *all))
        assertEquals(3, found(byEkash("JEAN MUGISHA", "BANKOFKIGALI", 5_000), *all))
        assertEquals(4, found(toShop("KAMALIZA TRADING", 5_000), *all))
        assertEquals(4, found(payment(Template.MOMO_REQUEST_TO_PAY, "KAMALIZA TRADING", 5_000), *all))
    }

    @Test
    fun `takes a bill paid to eKash for either kind of eKash payment`() {
        val bill = payment(Template.MOMO_BILL_PAYMENT, "eKash", 5_000)
        assertEquals(2, found(bill, waiting(1), waiting(2, PayRoute.EKASH_NUMBER, "0730000001", momoName = "SANDRINE UWERA")))
        assertEquals(3, found(bill, waiting(3, PayRoute.EKASH_ACCOUNT, "12345678002")))
        assertNull(found(payment(Template.MOMO_BILL_PAYMENT, "MTN Cash Power", 5_000), waiting(2, PayRoute.EKASH_NUMBER, "0730000001")))
    }

    @Test
    fun `needs the same amount at about the same time`() {
        assertNull(found(toPerson("Silas S.", 5_100), waiting(1)))
        assertNull(found(toPerson("Silas S.", 5_000, NOW.plusMinutes(30)), waiting(1)))
        assertNull(found(toPerson("Silas S.", 5_000, NOW.minusMinutes(10)), waiting(1)))
        assertEquals(1, found(toPerson("Silas S.", 5_000, started.minusSeconds(50)), waiting(1)), "MTN's clock runs a little behind")
        assertEquals(1, found(toPerson("Silas S.", 5_000, started.plusMinutes(19)), waiting(1)))
    }

    @Test
    fun `takes another amount typed in MTN's window only from a message that shows the payee`() {
        val silas = waiting(1, momoName = "SILAS SIBOMANA")
        assertEquals(1, found(toPerson("Silas S.", 50_000, phone = "250780000001"), silas))
        assertEquals(1, found(toPerson("SILAS SIBOMANA", 50_000, phone = "2507XXXXXXXX"), silas))
        assertNull(found(toPerson("SILAS MUGABO", 50_000), silas), "one name in common can be another Silas")
        assertNull(found(toPerson("SILAS SIBOMANA", 50_000, phone = "250780000002"), silas))
        assertNull(found(toPerson("SILAS SIBOMANA", 50_000, NOW.plusMinutes(30)), silas))
        assertNull(found(toPerson("SILAS SIBOMANA", 50_000), silas.copy(dropped = true)), "you said you didn't pay")
        assertEquals(2, found(toPerson("SILAS SIBOMANA", 50_000), silas, waiting(2, amount = 50_000)), "the same amount goes first")
        assertEquals(3, found(toShop("KAMALIZA TRADING 05234", 1_500), waiting(3, PayRoute.MOMO_PAY, "05234", amount = 1_200)))
    }

    @Test
    fun `is not fooled by a payment to someone else`() {
        assertNull(found(toPerson("PATRICK NSHUTI", 5_000, phone = "250780000002"), waiting(1)))
        assertNull(found(toPerson("PATRICK NSHUTI", 5_000, phone = "*********002"), waiting(1)))
        assertNull(found(toPerson("PATRICK NSHUTI", 5_000, phone = "2507XXXXXXXX"), waiting(1, momoName = "ALINE UWASE")))
        assertNull(found(toShop("HILLVIEW MARKET 07777", 5_000), waiting(4, PayRoute.MOMO_PAY, "05234", momoName = "KAMALIZA TRADING 05234")))
        assertNull(found(payment(Template.MOMO_RECEIVED, "ALINE UWASE", 5_000, direction = Direction.CREDIT), waiting(1)))
    }

    @Test
    fun `knows a name MoMo has started to shorten`() {
        assertEquals(1, found(toPerson("Silas S.", 5_000, phone = "2507XXXXXXXX"), waiting(1, momoName = "SILAS SIBOMANA")))
    }

    @Test
    fun `goes by the number first, then the name, then the time`() {
        val a = waiting(1, digits = "0780000001", startedAt = NOW.minusMinutes(6))
        val b = waiting(2, digits = "0780000002", startedAt = NOW.minusMinutes(1))
        assertEquals(1, found(toPerson("Silas S.", 5_000, phone = "*********01"), a, b))
        assertEquals(1, found(toPerson("Aline U.", 5_000), a.copy(momoName = "ALINE UWASE"), b))
        assertEquals(2, found(toPerson("Silas S.", 5_000), a, b))
        val shop = waiting(3, PayRoute.MOMO_PAY, "05234", startedAt = NOW.minusMinutes(8))
        val other = waiting(4, PayRoute.MOMO_PAY, "07777", startedAt = NOW.minusMinutes(1))
        assertEquals(3, found(toShop("KAMALIZA TRADING 05234", 5_000), shop, other))
    }

    @Test
    fun `believes the message over you saying you didn't pay`() {
        assertEquals(1, found(toPerson("Silas S.", 5_000), waiting(1, dropped = true)))
        assertEquals(2, found(toPerson("Silas S.", 5_000), waiting(1, dropped = true), waiting(2, startedAt = NOW.minusMinutes(9))))
    }

    @Test
    fun `finds the payment that failed by its amount and time`() {
        val text = "*143*R*Y'ello, the transaction with amount 5000 RWF for KAMALIZA TRADING with message: failed at 2026-12-21 18:30:00 ."
        val shop = waiting(4, PayRoute.MOMO_PAY, "05234")
        assertEquals(4, PaymentMatch.findFailed(text, NOW, listOf(waiting(1, amount = 500), shop))?.id)
        assertEquals(4, PaymentMatch.findFailed("Your payment of 5,000.00 RWF has failed.", NOW, listOf(shop))?.id)
        assertNull(PaymentMatch.findFailed("Your payment of 15000 RWF has failed.", NOW, listOf(shop)))
        assertNull(PaymentMatch.findFailed(text, NOW.plusHours(1), listOf(shop)))
        assertNull(PaymentMatch.findFailed(text, NOW, listOf(shop.copy(dropped = true))))
    }
}

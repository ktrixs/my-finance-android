package app.myfinance.pay

import app.myfinance.insights.Txn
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

    private fun found(message: Txn, vararg waiting: WaitingPayment) = PaymentMatch.find(message, waiting.toList())?.id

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

    private fun bill(name: String, amount: Long = 5_000, at: LocalDateTime = NOW) = payment(Template.MOMO_BILL_PAYMENT, name, amount, at)

    /** One waiting payment for each kind of bill, under an id of its own. */
    private val bills = PayRoute.entries.filter { it.to.isBill }.associateWith { route ->
        waiting(100L + route.ordinal, route, if (route.to == PayeeKind.LINE) OWN_LINE else "12345678901", if (route.asksHowMuch) 5_000 else AMOUNT_AT_MTN)
    }

    @Test
    fun `finds a bill by the company MoMo names`() {
        fun paid(message: Txn) = found(message, waiting(1), waiting(4, PayRoute.MOMO_PAY, "05234"), *bills.values.toTypedArray())?.let { id -> bills.entries.single { it.value.id == id }.key }
        assertEquals(PayRoute.AIRTIME, paid(bill("Airtime")))
        assertEquals(PayRoute.ELECTRICITY, paid(bill("MTN Cash Power")))
        assertEquals(PayRoute.TV, paid(bill("Canalplus", 12_000)))
        assertEquals(PayRoute.TV, paid(bill("StarTimes", 9_000)))
        assertEquals(PayRoute.BUNDLES, paid(bill("Bundles and Packs", 1_000)))
        assertEquals(PayRoute.WATER, paid(bill("WASAC Group", 7_400)))
        assertEquals(PayRoute.CANALBOX, paid(bill("Canal Box", 30_000)))
        assertEquals(PayRoute.TAXES, paid(bill("RRA", 60_000)))
        assertEquals(PayRoute.IREMBO, paid(payment(Template.MOMO_REQUEST_TO_PAY, "IREMBO Ltd", 1_500)))
        assertEquals(PayRoute.BUNDLES, paid(payment(Template.MOMO_REQUEST_TO_PAY, "Data Bundle MTN", 500)))
    }

    @Test
    fun `takes the amount of a bill from MoMo, and one typed in MTN's window too`() {
        val power = bills.getValue(PayRoute.ELECTRICITY)
        assertEquals(power.id, found(bill("MTN Cash Power", 10_000), power))
        assertNull(found(bill("MTN Cash Power", 10_000), power.copy(dropped = true)), "you said you didn't pay")
        assertEquals(power.id, found(bill("MTN Cash Power", 5_000), power.copy(dropped = true)), "that very amount")
        assertNull(found(bill("MTN Cash Power", 5_000, NOW.plusMinutes(30)), power))
        val irembo = bills.getValue(PayRoute.IREMBO)
        assertEquals(irembo.id, found(payment(Template.MOMO_REQUEST_TO_PAY, "IREMBO Ltd", 1_500), irembo.copy(dropped = true)))
    }

    @Test
    fun `lets a company it never heard of be the bill that is waiting, and nothing else`() {
        val unknown = bill("WSC Collections", 7_400)
        val water = bills.getValue(PayRoute.WATER)
        assertEquals(water.id, found(unknown, water, bills.getValue(PayRoute.IREMBO), bills.getValue(PayRoute.ELECTRICITY)))
        assertNull(found(unknown, water.copy(dropped = true)), "you said you didn't pay")
        assertNull(found(unknown, bills.getValue(PayRoute.IREMBO), waiting(4, PayRoute.MOMO_PAY, "05234", amount = 7_400)))
        val shop = payment(Template.MOMO_REQUEST_TO_PAY, "KAMALIZA TRADING", 5_000)
        assertEquals(4, found(shop, water, waiting(4, PayRoute.MOMO_PAY, "05234")), "a shop with that very amount goes first")
        assertEquals(water.id, found(shop, water))
        assertNull(found(bill("eKash", 5_000), water))
        assertNull(found(toPerson("Silas S.", 5_000), water))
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

    @Test
    fun `finds the bill that failed by the company`() {
        fun failed(text: String, vararg waiting: WaitingPayment) = PaymentMatch.findFailed(text, NOW, waiting.toList())?.id
        fun direct(name: String, amount: Long) = "*143*TxId:11*S*Your payment of $amount RWF to $name with token has failed at 2026-12-21 18:30:00. Message: - -. *EN#"
        fun requested(name: String, amount: Long) = "*143*R*Y'ello, the transaction with amount $amount RWF for $name with message: 880000000001 failed at 2026-12-21 18:30:00 ."
        val all = arrayOf(waiting(1), waiting(4, PayRoute.MOMO_PAY, "05234"), *bills.values.toTypedArray())
        assertEquals(bills.getValue(PayRoute.AIRTIME).id, failed(direct("Airtime", 5_000), *all))
        assertEquals(bills.getValue(PayRoute.ELECTRICITY).id, failed(direct("MTN Cash Power", 7_000), *all), "another amount, typed in MTN's window")
        assertEquals(bills.getValue(PayRoute.IREMBO).id, failed(requested("IREMBO Ltd", 1_500), *all))
        assertEquals(bills.getValue(PayRoute.WATER).id, failed(direct("WSC Collections", 7_400), bills.getValue(PayRoute.WATER), waiting(1)))
        assertNull(failed(direct("Airtime", 5_000), waiting(1), waiting(4, PayRoute.MOMO_PAY, "05234")), "not the money to a person")
        assertEquals(1, failed("Your payment of 5,000.00 RWF has failed.", waiting(1), bills.getValue(PayRoute.WATER)), "no company, so no bill without an amount")
        val home = waiting(21, PayRoute.ELECTRICITY, "12345678901", amount = 2_000)
        val shop = waiting(22, PayRoute.ELECTRICITY, "12345678902", amount = 7_000, startedAt = NOW.minusMinutes(9))
        assertEquals(22, failed(direct("MTN Cash Power", 7_000), home, shop), "the same amount goes first")
    }
}

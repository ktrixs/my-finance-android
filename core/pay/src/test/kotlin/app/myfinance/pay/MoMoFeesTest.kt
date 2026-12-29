package app.myfinance.pay

import app.myfinance.parser.Template
import app.myfinance.pay.Payments.NOW
import app.myfinance.pay.Payments.byEkash
import app.myfinance.pay.Payments.payment
import app.myfinance.pay.Payments.toPerson
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MoMoFeesTest {
    private val today = NOW.toLocalDate()

    @Test
    fun `starts from the published fees`() {
        fun toMtn(amount: Long) = MoMoFees.estimate(PayRoute.MOMO_NUMBER, amount, emptyList(), today)
        assertEquals(listOf(20L, 20L, 100L, 100L, 250L, 250L, 1_500L), listOf(1L, 1_000L, 1_001L, 10_000L, 10_001L, 150_000L, 150_001L).map(::toMtn))
        assertEquals(5_000, toMtn(MtnCodes.MOST))
        assertEquals(20, MoMoFees.estimate(PayRoute.EKASH_ACCOUNT, 500_000, emptyList(), today))
        assertEquals(20, MoMoFees.estimate(PayRoute.EKASH_NUMBER, 500, emptyList(), today))
        assertEquals(0, MoMoFees.estimate(PayRoute.MOMO_PAY, 500_000, emptyList(), today))
    }

    @Test
    fun `knows what MTN charges for bills`() {
        fun fee(route: PayRoute, amount: Long) = MoMoFees.estimate(route, amount, emptyList(), today)
        for (route in listOf(PayRoute.AIRTIME, PayRoute.ELECTRICITY, PayRoute.IREMBO, PayRoute.BUNDLES)) assertEquals(0, fee(route, 20_000), "$route")
        assertEquals(300, fee(PayRoute.WATER, AMOUNT_AT_MTN))
        assertEquals(
            listOf(30L, 100L, 100L, 600L, 600L, 1_500L, 1_500L, 5_000L),
            listOf(999L, 1_000L, 5_000L, 5_001L, 40_000L, 40_001L, 300_000L, 300_001L).map { fee(PayRoute.TAXES, it) },
        )
        val water = payment(Template.MOMO_BILL_PAYMENT, "WASAC", 7_400, NOW.minusDays(20), fee = 250)
        val power = payment(Template.MOMO_BILL_PAYMENT, "MTN Cash Power", 5_000, NOW.minusDays(2), fee = 10)
        assertEquals(250, MoMoFees.estimate(PayRoute.WATER, AMOUNT_AT_MTN, listOf(water, power), today))
        assertEquals(10, MoMoFees.estimate(PayRoute.ELECTRICITY, 2_000, listOf(water, power), today))
    }

    @Test
    fun `follows what your own messages say it charges now`() {
        val history = listOf(
            toPerson("ALINE UWASE", 4_000, NOW.minusDays(40), fee = 100),
            toPerson("PATRICK NSHUTI", 6_000, NOW.minusDays(3), fee = 80),
            toPerson("PATRICK NSHUTI", 600, NOW.minusDays(1), fee = 10),
            byEkash("SANDRINE UWERA", "AIRTEL", 9_000, NOW.minusDays(2), fee = 15),
        )
        assertEquals(80, MoMoFees.estimate(PayRoute.MOMO_NUMBER, 5_000, history, today))
        assertEquals(10, MoMoFees.estimate(PayRoute.MOMO_NUMBER, 900, history, today))
        assertEquals(250, MoMoFees.estimate(PayRoute.MOMO_NUMBER, 20_000, history, today), "no payment that size yet")
        assertEquals(15, MoMoFees.estimate(PayRoute.EKASH_ACCOUNT, 200_000, history, today), "eKash costs the same everywhere")
    }

    @Test
    fun `a payment that cost nothing doesn't make the next one free`() {
        fun paid(days: Long, fee: Long) = byEkash("SANDRINE UWERA", "AIRTEL", 9_000, NOW.minusDays(days), fee = fee)
        fun next(vararg fees: Long) = MoMoFees.estimate(PayRoute.EKASH_ACCOUNT, 9_000, fees.mapIndexed { i, fee -> paid(i + 1L, fee) }, today)
        assertEquals(20, next(0, 20, 20), "the newest was to a company's account")
        assertEquals(20, next(0, 0, 0, 20, 0), "nor were four of the newest five")
        assertEquals(0, next(0, 0, 0, 0, 0, 20), "free for good")
        assertEquals(20, next(40, 20, 20), "the newest paid for USSD as well")
        assertEquals(30, next(30, 30, 30, 20, 20, 20, 20), "a new fee, three payments in")
        assertEquals(30, next(30, 20), "a draw goes to the newest")

        fun inShop(days: Long, fee: Long) = payment(Template.MOMO_MERCHANT_PAYMENT, "HILLVIEW MARKET", 9_000, NOW.minusDays(days), fee = fee)
        val shops = listOf(inShop(1, 40), inShop(2, 0), inShop(3, 0))
        assertEquals(0, MoMoFees.estimate(PayRoute.MOMO_PAY, 9_000, shops, today), "MoMoPay is free, but for once")
    }

    @Test
    fun `leaves out messages too old to trust`() {
        val history = listOf(byEkash("SANDRINE UWERA", "AIRTEL", 9_000, NOW.minusDays(120), fee = 600))
        assertEquals(20, MoMoFees.estimate(PayRoute.EKASH_NUMBER, 9_000, history, today))
    }
}

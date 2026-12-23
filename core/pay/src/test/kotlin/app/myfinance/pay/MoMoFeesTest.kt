package app.myfinance.pay

import app.myfinance.pay.Payments.NOW
import app.myfinance.pay.Payments.byEkash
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
    fun `leaves out messages too old to trust`() {
        val history = listOf(byEkash("SANDRINE UWERA", "AIRTEL", 9_000, NOW.minusDays(120), fee = 600))
        assertEquals(20, MoMoFees.estimate(PayRoute.EKASH_NUMBER, 9_000, history, today))
    }
}

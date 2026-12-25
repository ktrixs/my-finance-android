package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class MtnCodesTest {
    private fun codes(route: PayRoute, to: String, amount: Long) = FilledIn.entries.map { MtnCodes.code(route, to, amount, it) }

    @Test
    fun `writes the codes for each kind of payment, from MTN's whole menu to all of it filled in`() {
        assertEquals(listOf("*182#", "*182*1*1#", "*182*1*1*0780000001#", "*182*1*1*0780000001*5000#"), codes(PayRoute.MOMO_NUMBER, "0780000001", 5_000))
        assertEquals(listOf("*182#", "*182*1*2#", "*182*1*2*0730000001#", "*182*1*2*0730000001*5000#"), codes(PayRoute.EKASH_NUMBER, "0730000001", 5_000))
        assertEquals(listOf("*182#", "*182*1*2#", "*182*1*2*12345678002#", "*182*1*2*12345678002*50000#"), codes(PayRoute.EKASH_ACCOUNT, "12345678002", 50_000))
        assertEquals(listOf("*182#", "*182*8*1#", "*182*8*1*05234#", "*182*8*1*05234*1200#"), codes(PayRoute.MOMO_PAY, "05234", 1_200))
    }

    @Test
    fun `an MTN number is paid by MoMo and an Airtel number by eKash`() {
        Network.entries.forEach { assertEquals(it, PayRoute.of(PayeeKind.NUMBER, it).network) }
        assertEquals(PayRoute.EKASH_NUMBER, PayRoute.of(PayeeKind.NUMBER, Network.AIRTEL))
        PayRoute.entries.forEach { assertEquals(it, PayRoute.of(it.to, it.network ?: Network.MTN)) }
    }

    @Test
    fun `never puts anything but the right digits in a code`() {
        assertFalse(MtnCodes.fits(PayRoute.MOMO_NUMBER, "780000001"))
        assertFalse(MtnCodes.fits(PayRoute.MOMO_NUMBER, "+250780000001"))
        assertFalse(MtnCodes.fits(PayRoute.EKASH_NUMBER, "0780000001*9"))
        assertFalse(MtnCodes.fits(PayRoute.EKASH_ACCOUNT, "1234 5678"))
        assertFalse(MtnCodes.fits(PayRoute.EKASH_ACCOUNT, "12345"))
        assertFalse(MtnCodes.fits(PayRoute.MOMO_PAY, "12"))
        assertFalse(MtnCodes.fits(PayRoute.MOMO_PAY, "05234#"))
        assertFalse(MtnCodes.fits(PayRoute.MOMO_PAY, ""))
        assertTrue(MtnCodes.fits(PayRoute.MOMO_PAY, "05234"))
        assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.MOMO_PAY, "05234*1#", 100, FilledIn.PAYEE) }
    }

    @Test
    fun `refuses an amount no payment can have`() {
        for (amount in listOf(0, -5, MtnCodes.MOST + 1)) {
            assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.MOMO_PAY, "05234", amount, FilledIn.ALL) }
        }
    }
}

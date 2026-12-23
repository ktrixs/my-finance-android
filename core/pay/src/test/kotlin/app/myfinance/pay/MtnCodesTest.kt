package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class MtnCodesTest {
    @Test
    fun `writes the code for each kind of payment`() {
        assertEquals("*182*1*1*0780000001*5000#", MtnCodes.pay(PayRoute.MOMO_NUMBER, "0780000001", 5_000))
        assertEquals("*182*1*2*0730000001*5000#", MtnCodes.pay(PayRoute.EKASH_NUMBER, "0730000001", 5_000))
        assertEquals("*182*1*2*12345678002*50000#", MtnCodes.pay(PayRoute.EKASH_ACCOUNT, "12345678002", 50_000))
        assertEquals("*182*8*1*05234*1200#", MtnCodes.pay(PayRoute.MOMO_PAY, "05234", 1_200))
    }

    @Test
    fun `opens MTN's own menu at the same kind of payment`() {
        assertEquals("*182*1*1#", MtnCodes.menu(PayRoute.MOMO_NUMBER))
        assertEquals("*182*1*2#", MtnCodes.menu(PayRoute.EKASH_NUMBER))
        assertEquals("*182*1*2#", MtnCodes.menu(PayRoute.EKASH_ACCOUNT))
        assertEquals("*182*8*1#", MtnCodes.menu(PayRoute.MOMO_PAY))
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
        assertThrows<IllegalArgumentException> { MtnCodes.pay(PayRoute.MOMO_PAY, "05234*1#", 100) }
    }

    @Test
    fun `refuses an amount no payment can have`() {
        assertThrows<IllegalArgumentException> { MtnCodes.pay(PayRoute.MOMO_PAY, "05234", 0) }
        assertThrows<IllegalArgumentException> { MtnCodes.pay(PayRoute.MOMO_PAY, "05234", -5) }
        assertThrows<IllegalArgumentException> { MtnCodes.pay(PayRoute.MOMO_PAY, "05234", MtnCodes.MOST + 1) }
    }
}

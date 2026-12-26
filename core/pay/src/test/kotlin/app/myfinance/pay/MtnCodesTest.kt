package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class MtnCodesTest {
    private fun codes(route: PayRoute, to: String, amount: Long = AMOUNT_AT_MTN) = MtnCodes.levels(route).map { MtnCodes.code(route, to, amount, it) }

    @Test
    fun `writes the codes for each kind of payment, from MTN's whole menu to all of it filled in`() {
        assertEquals(listOf("*182#", "*182*1*1#", "*182*1*1*0780000001#", "*182*1*1*0780000001*5000#"), codes(PayRoute.MOMO_NUMBER, "0780000001", 5_000))
        assertEquals(listOf("*182#", "*182*1*2#", "*182*1*2*0730000001#", "*182*1*2*0730000001*5000#"), codes(PayRoute.EKASH_NUMBER, "0730000001", 5_000))
        assertEquals(listOf("*182#", "*182*1*2#", "*182*1*2*12345678002#", "*182*1*2*12345678002*50000#"), codes(PayRoute.EKASH_ACCOUNT, "12345678002", 50_000))
        assertEquals(listOf("*182#", "*182*8*1#", "*182*8*1*05234#", "*182*8*1*05234*1200#"), codes(PayRoute.MOMO_PAY, "05234", 1_200))
    }

    @Test
    fun `writes the codes for airtime and bills, as far as MTN takes them`() {
        assertEquals(listOf("*182#", "*182*2*1#", "*182*2*1*1*1*500#"), codes(PayRoute.AIRTIME, OWN_LINE, 500))
        assertEquals(listOf("*182#", "*182*2*1#", "*182*2*1*1*2*500*0790000001#"), codes(PayRoute.AIRTIME, "0790000001", 500))
        assertEquals(listOf("*182#", "*720*1#", "*720*1*12345678901#", "*720*1*12345678901*5000#"), codes(PayRoute.ELECTRICITY, "12345678901", 5_000))
        assertEquals(listOf("*182#", "*182*3*5#", "*182*3*5*30001234#"), codes(PayRoute.WATER, "30001234"))
        assertEquals(listOf("*182#", "*182*3*7#", "*182*3*7*880000000001#"), codes(PayRoute.IREMBO, "880000000001"))
        assertEquals(listOf("*182#", "*182*3*6#", "*182*3*6*4000001234#"), codes(PayRoute.TAXES, "4000001234"))
        assertEquals(listOf("*182#", "*182*3*1#"), codes(PayRoute.TV, "20000000001"))
        assertEquals(listOf("*182#", "*182*2*4#"), codes(PayRoute.CANALBOX, "GP00A1B2C3"))
        assertEquals(listOf("*182#", "*345#"), codes(PayRoute.BUNDLES, OWN_LINE))
    }

    @Test
    fun `every kind of payee has a way to be paid`() {
        for (kind in PayeeKind.entries) assertEquals(kind, PayRoute.of(kind).to)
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
    fun `needs a number for a bill where MTN's code takes one, and nowhere else`() {
        fun fitting(to: String) = PayRoute.entries.filter { it.to.isBill && MtnCodes.fits(it, to) }.toSet()
        assertEquals(setOf(PayRoute.AIRTIME, PayRoute.TV, PayRoute.BUNDLES, PayRoute.CANALBOX), fitting(""))
        assertEquals(setOf(PayRoute.CANALBOX), fitting("GP00A1B2C3"))
        assertTrue(MtnCodes.fits(PayRoute.AIRTIME, "0790000001"))
        assertFalse(MtnCodes.fits(PayRoute.AIRTIME, "79000000"))
        assertFalse(MtnCodes.fits(PayRoute.ELECTRICITY, "1234567890"), "a digit short")
        assertTrue(MtnCodes.fits(PayRoute.ELECTRICITY, "1234567890123"))
        for (route in listOf(PayRoute.ELECTRICITY, PayRoute.WATER, PayRoute.IREMBO, PayRoute.TAXES, PayRoute.TV, PayRoute.CANALBOX)) {
            assertFalse(MtnCodes.fits(route, "12345678901*1#"), "$route")
        }
    }

    @Test
    fun `leaves the amount of a bill to MTN, and asks for it where the code holds it`() {
        assertEquals(
            setOf(PayRoute.WATER, PayRoute.IREMBO, PayRoute.TV, PayRoute.BUNDLES, PayRoute.CANALBOX, PayRoute.TAXES),
            PayRoute.entries.filterNot { it.asksHowMuch }.toSet(),
        )
        assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.IREMBO, "880000000001", 5_000, FilledIn.PAYEE) }
        assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.ELECTRICITY, "12345678901", AMOUNT_AT_MTN, FilledIn.ALL) }
        assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.IREMBO, "880000000001", AMOUNT_AT_MTN, FilledIn.ALL) }
        assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.AIRTIME, "0790000001", 500, FilledIn.PAYEE) }
    }

    @Test
    fun `refuses an amount no payment can have`() {
        for (amount in listOf(0, -5, MtnCodes.MOST + 1)) {
            assertThrows<IllegalArgumentException> { MtnCodes.code(PayRoute.MOMO_PAY, "05234", amount, FilledIn.ALL) }
        }
    }
}

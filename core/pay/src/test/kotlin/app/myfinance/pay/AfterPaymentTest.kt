package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AfterPaymentTest {
    @Test
    fun `leaves the rest on MoMo`() {
        val after = AfterPayment(5_000, 100, balanceMinor = 12_000, overdraftMinor = null)
        assertEquals(6_900, after.leftMinor)
        assertEquals(0, after.missingMinor)
        assertFalse(after.usesOverdraft)
        assertFalse(after.tooMuch)
    }

    @Test
    fun `turns to the overdraft for what is missing`() {
        val after = AfterPayment(5_000, 100, balanceMinor = 2_000, overdraftMinor = 20_000)
        assertEquals(0, after.leftMinor)
        assertEquals(3_100, after.missingMinor)
        assertTrue(after.usesOverdraft)
        assertFalse(after.tooMuch)
    }

    @Test
    fun `says when there isn't enough`() {
        assertTrue(AfterPayment(5_000, 100, balanceMinor = 2_000, overdraftMinor = null).tooMuch)
        assertTrue(AfterPayment(50_000, 250, balanceMinor = 2_000, overdraftMinor = 20_000).tooMuch)
        assertFalse(AfterPayment(5_000, 100, balanceMinor = 5_100, overdraftMinor = null).tooMuch)
        assertEquals(5_600, AfterPayment(5_000, 100, balanceMinor = -500, overdraftMinor = 20_000).copy(amountMinor = 5_500).missingMinor)
    }

    @Test
    fun `says nothing when MoMo's balance isn't known`() {
        val after = AfterPayment(5_000, 100, balanceMinor = null, overdraftMinor = null)
        assertNull(after.leftMinor)
        assertFalse(after.tooMuch)
    }
}

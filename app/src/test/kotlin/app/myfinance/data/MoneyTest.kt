package app.myfinance.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MoneyTest {
    @Test
    fun `RWF has no decimals and USDT keeps six`() {
        assertEquals(12_345L, Money.toMinor(BigDecimal("12345"), "RWF"))
        assertEquals(12_500_000L, Money.toMinor(BigDecimal("12.5"), "USDT"))
        assertEquals(123_450L, Money.toMinor(BigDecimal("1234.50"), "USD"))
        assertEquals(BigDecimal("12.500000"), Money.fromMinor(12_500_000L, "USDT"))
    }

    @Test
    fun `formats with thousands separators and an optional sign`() {
        assertEquals("12,345 RWF", Money.format(12_345L, "RWF"))
        assertEquals("+12,345 RWF", Money.format(12_345L, "RWF", signed = true))
        assertEquals("\u2212500 RWF", Money.format(-500L, "RWF", signed = true))
        assertEquals("1,234.50 USD", Money.format(123_450L, "USD"))
        assertEquals("12.50 USDT", Money.format(12_500_000L, "USDT"))
        assertEquals("0.123456 USDT", Money.format(123_456L, "USDT"))
    }

    @Test
    fun `rough amounts drop digits that would look exact`() {
        assertEquals(303_000L, Money.rough(303_179L, "RWF"))
        assertEquals(689_000L, Money.rough(689_473L, "RWF"))
        assertEquals(12_300L, Money.rough(12_345L, "RWF"))
        assertEquals(5_500L, Money.rough(5_500L, "RWF"))
        assertEquals(950L, Money.rough(950L, "RWF"))
        assertEquals(12_000_000L, Money.rough(12_340_000L, "USDT"))
    }

    @Test
    fun `reads what a person types`() {
        assertEquals(BigDecimal("1500"), Money.parseInput("1,500"))
        assertEquals(BigDecimal("12.5"), Money.parseInput(" 12.5 "))
        assertNull(Money.parseInput("0"))
        assertNull(Money.parseInput("-3"))
        assertNull(Money.parseInput("abc"))
    }
}

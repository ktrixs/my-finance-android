package app.myfinance.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
    fun `large amounts are said in millions`() {
        assertEquals("191 million RWF", Money.about(190_926_900L, "RWF"))
        assertEquals("4.7 million RWF", Money.about(4_690_000L, "RWF"))
        assertEquals("5 million RWF", Money.about(4_990_000L, "RWF"))
        assertEquals("10 million RWF", Money.about(9_960_000L, "RWF"))
        assertEquals("1.2 billion RWF", Money.about(1_200_000_000L, "RWF"))
        assertEquals("1 billion RWF", Money.about(999_900_000L, "RWF"))
        assertEquals("640,000 RWF", Money.about(640_423L, "RWF"))
        assertEquals("\u22122.5 million RWF", Money.about(-2_500_000L, "RWF"))
    }

    @Test
    fun `short amounts for chart axes`() {
        assertEquals("950", Money.compact(950L, "RWF"))
        assertEquals("12.5K", Money.compact(12_500L, "RWF"))
        assertEquals("250M", Money.compact(250_000_000L, "RWF"))
        assertEquals("1.5B", Money.compact(1_500_000_000L, "RWF"))
        assertEquals("0", Money.compact(0L, "RWF"))
        assertEquals("12K", Money.compact(12_040L, "RWF"))
        assertEquals("to the cent while that says something", "9.99", Money.compact(9_990_000L, "USDT"))
        assertEquals("12.5", Money.compact(12_500_000L, "USDT"))
        assertEquals("250", Money.compact(249_990_000L, "USDT"))
        assertEquals("0.05", Money.compact(5L, "USD"))
    }

    @Test
    fun `amounts are written as Java's own formatting writes them`() {
        val symbols = DecimalFormatSymbols(Locale.US)
        val patterns = mapOf("RWF" to "#,##0", "USD" to "#,##0.00", "USDT" to "#,##0.00####")
        patterns.forEach { (currency, pattern) ->
            val java = DecimalFormat(pattern, symbols)
            amounts().forEach { minor ->
                val digits = java.format(Money.fromMinor(minor, currency).abs())
                val minus = if (minor < 0) "\u2212" else ""
                assertEquals("$minus$digits", Money.number(minor, currency))
                assertEquals(if (minor > 0) "+$digits" else "$minus$digits", Money.number(minor, currency, signed = true))
            }
        }
    }

    @Test
    fun `short amounts are rounded like exact arithmetic`() {
        listOf("RWF", "USD", "USDT").forEach { currency ->
            amounts().filter { it > 0 }.forEach { minor ->
                val value = Money.fromMinor(minor, currency)
                val (unit, letter) = when {
                    value >= BigDecimal(1_000_000_000) -> BigDecimal(1_000_000_000) to "B"
                    value >= BigDecimal(1_000_000) -> BigDecimal(1_000_000) to "M"
                    value >= BigDecimal(10_000) -> BigDecimal(1_000) to "K"
                    else -> BigDecimal.ONE to ""
                }
                val scaled = value.divide(unit)
                val decimals = if (scaled >= BigDecimal(100)) 0 else if (letter.isEmpty()) 2 else 1
                val digits = scaled.setScale(decimals, RoundingMode.HALF_UP).toPlainString()
                val text = if (decimals == 0) digits else digits.trimEnd('0').trimEnd('.')
                val grouped = if (letter.isEmpty() && value >= BigDecimal(1_000)) "${text.dropLast(3)},${text.takeLast(3)}" else text
                assertEquals("$minor $currency", grouped + letter, Money.compact(minor, currency))
                assertEquals("\u2212$grouped$letter", Money.compact(-minor, currency))
            }
        }
    }

    /** Zero, the numbers around each power of ten, and a few thousand made-up ones of every length. */
    private fun amounts(): List<Long> {
        val random = Random(2026)
        val edges = generateSequence(1L) { it * 10 }.take(15).flatMap { listOf(it - 1, it, it + 1, it * 5, it * 995 / 100) }
        val others = generateSequence { random.nextLong(1, listOf(1_000L, 1_000_000L, 1_000_000_000L, 1_000_000_000_000L, 1_000_000_000_000_000L).random(random)) }
        return (edges + others.take(5_000)).flatMap { listOf(it, -it) }.toList()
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

package app.myfinance.data

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Amounts are stored as whole numbers of each currency's smallest unit. Every figure on screen, in a chart or
 * in the search goes through here, so the digits are written directly instead of with a DecimalFormat, which
 * is slow to set up on Android.
 */
object Money {
    /** Decimal places kept per currency: RWF has none, USDT is kept to 6. */
    fun scale(currency: String): Int = when {
        currency.equals("RWF", ignoreCase = true) -> 0
        currency.equals("USDT", ignoreCase = true) -> 6
        else -> 2
    }

    fun toMinor(amount: BigDecimal, currency: String): Long {
        val digits = scale(currency)
        return amount.setScale(digits, RoundingMode.HALF_UP).movePointRight(digits).longValueExact()
    }

    fun fromMinor(minor: Long, currency: String): BigDecimal = BigDecimal.valueOf(minor, scale(currency))

    /** "12,345 RWF", "1,234.50 USD", "12.50 USDT"; with [signed], "+12,345 RWF" or "−500 RWF". */
    fun format(minor: Long, currency: String, signed: Boolean = false): String =
        "${number(minor, currency, signed)} $currency"

    /** The amount without its currency: "12,345", "+12,345", "−500", "1,234.50". */
    fun number(minor: Long, currency: String, signed: Boolean = false): String {
        val decimals = scale(currency)
        val digits = magnitude(minor).toString().padStart(decimals + 1, '0')
        val whole = digits.length - decimals
        val sign = if (minor < 0) MINUS else if (signed && minor > 0) "+" else ""
        if (decimals == 0) return sign + grouped(digits)
        // Two decimals at least; USDT's other four only as far as they aren't zero.
        var end = digits.length
        while (end > whole + 2 && digits[end - 1] == '0') end--
        return sign + grouped(digits.substring(0, whole)) + "." + digits.substring(whole, end)
    }

    /**
     * An amount said with "about": 303,179 becomes 303,000 and 12,345 becomes 12,300, so a
     * rough figure doesn't look exact.
     */
    fun rough(minor: Long, currency: String): Long {
        val value = fromMinor(minor, currency)
        val abs = value.abs()
        val step = when {
            abs >= BigDecimal(100_000) -> BigDecimal(1_000)
            abs >= BigDecimal(10_000) -> BigDecimal(100)
            abs >= BigDecimal(1_000) -> BigDecimal(10)
            abs >= BigDecimal(10) -> BigDecimal.ONE
            else -> return minor
        }
        val rounded = value.divide(step).setScale(0, RoundingMode.HALF_UP).multiply(step)
        return toMinor(rounded, currency)
    }

    /** A large amount in words, for figures nobody needs to the franc: "191 million RWF", "4.7 million RWF". */
    fun about(minor: Long, currency: String): String {
        val one = tenTo(scale(currency))
        val amount = magnitude(minor)
        val (unit, word) = when {
            amount >= 999_500_000 * one -> 1_000_000_000 * one to "billion"
            amount >= 1_000_000 * one -> 1_000_000 * one to "million"
            else -> return format(rough(minor, currency), currency)
        }
        val tenths = rounded(amount * 10, unit)
        val text = if (tenths < 100) oneDecimal(tenths) else grouped(rounded(amount, unit).toString())
        return "${if (minor < 0) MINUS else ""}$text $word $currency"
    }

    /** Short form for chart axes and tight spaces: "950", "9.99", "12.5K", "1.2M", "1.5B". */
    fun compact(minor: Long, currency: String): String {
        val one = tenTo(scale(currency))
        val amount = magnitude(minor)
        val text = when {
            amount >= 1_000_000_000 * one -> short(amount, 1_000_000_000 * one) + "B"
            amount >= 1_000_000 * one -> short(amount, 1_000_000 * one) + "M"
            amount >= 10_000 * one -> short(amount, 1_000 * one) + "K"
            amount >= 1_000 * one -> grouped(rounded(amount, one).toString())
            amount >= 100 * one -> rounded(amount, one).toString()
            // Of so little every cent says something.
            else -> decimals(rounded(amount * 100, one).toString().padStart(3, '0'))
        }
        return if (minor < 0) MINUS + text else text
    }

    /** [amount] counted in [unit]s, with one decimal while that says something: "250", "12.5", "12". */
    private fun short(amount: Long, unit: Long): String =
        if (amount >= 100 * unit) rounded(amount, unit).toString() else oneDecimal(rounded(amount * 10, unit))

    /** The last two digits of [hundredths] behind the point, as far as they aren't zero: "9.99", "12.5", "250". */
    private fun decimals(hundredths: String): String = (hundredths.dropLast(2) + "." + hundredths.takeLast(2)).trimEnd('0').trimEnd('.')

    /** 47 tenths is "4.7", and 50 is "5". */
    private fun oneDecimal(tenths: Long): String = if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

    /** "1234567" is "1,234,567". */
    private fun grouped(digits: String): String {
        if (digits.length <= 3) return digits
        return buildString(digits.length + digits.length / 3) {
            digits.forEachIndexed { i, digit ->
                if (i > 0 && (digits.length - i) % 3 == 0) append(',')
                append(digit)
            }
        }
    }

    private fun rounded(amount: Long, unit: Long): Long = (amount + unit / 2) / unit

    private fun magnitude(minor: Long): Long = if (minor < 0) -minor else minor

    private fun tenTo(power: Int): Long {
        var value = 1L
        repeat(power) { value *= 10 }
        return value
    }

    private const val MINUS = "\u2212"

    /** Reads what a person typed: "1,500", "12.5". Null when it is not a positive number. */
    fun parseInput(text: String): BigDecimal? =
        text.replace(",", "").trim().toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
}

package app.myfinance.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Amounts are stored as whole numbers of each currency's smallest unit. */
object Money {
    /** Decimal places kept per currency: RWF has none, USDT is kept to 6. */
    fun scale(currency: String): Int = when (currency.uppercase(Locale.ROOT)) {
        "RWF" -> 0
        "USDT" -> 6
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
        val value = fromMinor(minor, currency)
        val digits = scale(currency)
        val pattern = when {
            digits == 0 -> "#,##0"
            currency.equals("USDT", ignoreCase = true) -> "#,##0.00####"
            else -> "#,##0." + "0".repeat(digits)
        }
        val text = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(value.abs())
        val sign = when {
            value.signum() < 0 -> "\u2212"
            signed && value.signum() > 0 -> "+"
            else -> ""
        }
        return "$sign$text"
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
        val value = fromMinor(minor, currency).toDouble()
        val abs = kotlin.math.abs(value)
        val (scaled, word) = when {
            abs >= 999_500_000 -> value / 1_000_000_000 to "billion"
            abs >= 1_000_000 -> value / 1_000_000 to "million"
            else -> return format(rough(minor, currency), currency)
        }
        val digits = if (kotlin.math.abs(scaled) < 9.95) "#,##0.#" else "#,##0"
        val text = DecimalFormat(digits, DecimalFormatSymbols(Locale.US)).apply { roundingMode = RoundingMode.HALF_UP }.format(kotlin.math.abs(scaled))
        return "${if (value < 0) "\u2212" else ""}$text $word $currency"
    }

    /** Short form for chart axes and tight spaces: "950", "12.5K", "1.2M", "1.5B". */
    fun compact(minor: Long, currency: String): String {
        val value = fromMinor(minor, currency).toDouble()
        val sign = if (value < 0) "\u2212" else ""
        val abs = kotlin.math.abs(value)
        fun trim(x: Double) = if (x >= 100 || x == kotlin.math.floor(x)) "%.0f".format(Locale.US, x) else "%.1f".format(Locale.US, x)
        return sign + when {
            abs >= 1_000_000_000 -> trim(abs / 1_000_000_000) + "B"
            abs >= 1_000_000 -> trim(abs / 1_000_000) + "M"
            abs >= 10_000 -> trim(abs / 1_000) + "K"
            abs >= 1_000 -> DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).format(abs)
            else -> trim(abs)
        }
    }

    /** Reads what a person typed: "1,500", "12.5". Null when it is not a positive number. */
    fun parseInput(text: String): BigDecimal? =
        text.replace(",", "").trim().toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
}

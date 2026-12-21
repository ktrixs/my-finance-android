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
    fun format(minor: Long, currency: String, signed: Boolean = false): String {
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
        return "$sign$text $currency"
    }

    /** Reads what a person typed: "1,500", "12.5". Null when it is not a positive number. */
    fun parseInput(text: String): BigDecimal? =
        text.replace(",", "").trim().toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
}

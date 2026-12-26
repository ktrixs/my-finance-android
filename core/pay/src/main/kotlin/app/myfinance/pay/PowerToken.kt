package app.myfinance.pay

import kotlin.math.absoluteValue

/**
 * Electricity as MoMo's message about it tells it: the digits to type into the meter, in the groups MoMo writes them
 * in, and the units they are good for ("Electricity units: 27.9kwH").
 */
data class PowerToken(
    val digits: String,
    /** "27.9"; null when the message leaves it out. */
    val units: String? = null,
    /** The meter it was bought for, when it was paid from the app: a token works in no other one. */
    val meter: String? = null,
) {
    companion object {
        private val DIGITS = Regex("""\d[\d -]{8,}\d""")
        private val UNITS = Regex("""units:?\s*(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
        private val METER = Regex("""\bmeter (\d+)""", RegexOption.IGNORE_CASE)

        /** [digits] in two parts of about the same length, broken between two groups: "12345-67890-" and "11111-22222". */
        fun halves(digits: String): List<String> {
            val between = digits.indices.filter { !digits[it].isDigit() }.minByOrNull { (2 * it + 1 - digits.length).absoluteValue }
            val first = between?.plus(1) ?: (digits.length / 2)
            return listOf(digits.take(first), digits.drop(first))
        }

        /** From the token and the description that MoMo's message gave; null for a payment that brought none. */
        fun of(token: String?, description: String?): PowerToken? {
            val digits = token?.trim()?.takeIf(DIGITS::matches) ?: return null
            return PowerToken(digits, description?.let { UNITS.find(it) }?.groupValues?.get(1), description?.let { METER.find(it) }?.groupValues?.get(1))
        }
    }
}

package app.myfinance.parser

/** Names as I&M's alerts write them: the reason for the transfer follows the name, with nothing in between. */
object ImBankNames {
    /** "PAY", "PAYEE", "PAYMENT" and the many ways they get mistyped. */
    private val PAYEE = Regex("""PA[YUT][AEDMNRTUY]{0,6}""", RegexOption.IGNORE_CASE)

    /** I&M's app won't send without a reason, so most are a few letters typed to get past it. */
    private const val A_FEW_LETTERS = 4

    /** Whether [reason] says nothing about the payment. */
    fun isEmptyReason(reason: String): Boolean = ' ' !in reason && (reason.length <= A_FEW_LETTERS || PAYEE.matches(reason))

    /**
     * "ANGEL RUSARO PAY" and "ANGEL RUSARO PAYEE" -> "ANGEL RUSARO", so one person has one name. A reason that says
     * something stays with the name, and so does a second word, which may well be the family name.
     */
    fun withoutEmptyReason(name: String): String {
        val words = ParseUtils.normalizeSpaces(name).split(' ')
        return (if (words.size >= 3 && isEmptyReason(words.last())) words.dropLast(1) else words).joinToString(" ")
    }
}

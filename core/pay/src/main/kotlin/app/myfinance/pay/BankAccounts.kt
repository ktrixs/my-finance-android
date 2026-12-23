package app.myfinance.pay

/** Bank account numbers, as typed and as messages show them. */
object BankAccounts {
    private val LENGTHS = 6..20

    /** The digits of an account number as typed, spaces and dashes left out; null when it can't be one. */
    fun clean(text: String): String? {
        if (text.any { it !in '0'..'9' && it != '-' && !it.isWhitespace() }) return null
        return text.filter { it in '0'..'9' }.takeIf { it.length in LENGTHS }
    }

    /** "•••• 002": enough to know which account it is, and no more. */
    fun masked(digits: String): String = "•••• " + digits.takeLast(3)

    /** The digits a message leaves at the end of a masked account: "XXXXXXXX002" gives "002". Null when it leaves none. */
    fun visibleEnd(shown: String?): String? = shown?.trim()?.takeLastWhile { it in '0'..'9' }?.takeIf { it.length >= 2 }

    /**
     * The account MoMo names when money comes in from a bank ("Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank").
     * Whole in some messages, masked in others.
     */
    fun inMessage(description: String?): String? =
        description?.let { ACCOUNT.find(it) }?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    private val ACCOUNT = Regex("""\bAcctId:\s*([^,\s]+)""", RegexOption.IGNORE_CASE)
}

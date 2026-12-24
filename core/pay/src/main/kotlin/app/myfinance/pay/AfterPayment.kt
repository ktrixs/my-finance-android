package app.myfinance.pay

/** What a payment does to the money on MoMo. */
data class AfterPayment(
    val amountMinor: Long,
    val feeMinor: Long,
    /** What MoMo last said it holds; null before any message has. */
    val balanceMinor: Long?,
    /** What MoMo's overdraft can still give; null when it was never used. */
    val overdraftMinor: Long?,
) {
    val totalMinor: Long get() = amountMinor + feeMinor

    /** Left on MoMo afterwards, never less than nothing: the overdraft pays the rest. */
    val leftMinor: Long? get() = balanceMinor?.let { (it - totalMinor).coerceAtLeast(0) }

    /** What MoMo itself doesn't have. */
    val missingMinor: Long get() = balanceMinor?.let { (totalMinor - it.coerceAtLeast(0)).coerceAtLeast(0) } ?: 0

    /** The overdraft would pay what is missing. */
    val usesOverdraft: Boolean get() = missingMinor > 0 && missingMinor <= (overdraftMinor ?: 0)

    /** Neither MoMo nor its overdraft has enough, as far as the messages tell. */
    val tooMuch: Boolean get() = missingMinor > (overdraftMinor ?: 0)
}

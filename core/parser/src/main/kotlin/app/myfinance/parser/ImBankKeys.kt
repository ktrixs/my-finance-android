package app.myfinance.parser

import java.math.BigDecimal

/**
 * The key that keeps one I&M alert from being saved twice. The bank's reference alone can't: a payment and the
 * charge for it share one, and the counter behind it starts again every business day, so the same reference comes
 * back on another day. With the value date, the direction and the amount it names one line of the statement. An
 * alert the bank sends twice still gives the same key.
 */
object ImBankKeys {
    /** [valueDate] is an ISO date ("2026-12-15"), or null when the alert states none. */
    fun of(reference: String, valueDate: String?, direction: Direction, amount: BigDecimal): String {
        val line = listOf(
            reference.filterNot(Char::isWhitespace),
            valueDate.orEmpty(),
            if (direction == Direction.DEBIT) "D" else "C",
            amount.stripTrailingZeros().toPlainString(),
        )
        return ParseUtils.idKey(Wallet.IM_BANK, line.joinToString(":"))
    }
}

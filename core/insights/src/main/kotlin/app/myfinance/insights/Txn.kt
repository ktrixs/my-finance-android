package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** A saved transaction, as the analysis needs it. Amounts are in the currency's smallest unit. */
data class Txn(
    val id: Long,
    val wallet: Wallet,
    val direction: Direction,
    val kind: TxKind,
    val template: Template?,
    val source: SourceChannel,
    val amountMinor: Long,
    val feeMinor: Long,
    val currency: String,
    /** Local time as the provider stated it (Kigali time for MoMo and I&M). */
    val at: LocalDateTime,
    val counterparty: String? = null,
    val counterpartyBank: String? = null,
    val description: String? = null,
    /** The category you picked for this one transaction, if any. */
    val categoryOverride: String? = null,
    val note: String? = null,
    /** The wallet's balance after this transaction, as the message stated it. */
    val balanceAfterMinor: Long? = null,
    /** For an overdraft use: what MoMoAdvance said is still available afterwards. */
    val overdraftAvailableMinor: Long? = null,
    /** Who a loan is with, when you named someone other than the payee (cash handed over, a repayment from a relative). */
    val loanWith: String? = null,
    /**
     * Your answer to "which payment to make is this?": null lets the app match it by amount,
     * [PlannedPayments.NONE] says it is none of them, anything else is that payment's id.
     */
    val plannedChoice: Long? = null,
    /**
     * For USDT bought with MoMo or I&M money: the other side of the buy (the Binance credit for the
     * payment, the payment for the Binance credit).
     */
    val conversionId: Long? = null,
) {
    val date: LocalDate get() = at.toLocalDate()
}

/**
 * The key a "use this category every time" rule is saved under: who the money went to or came
 * from, written the same way however the message spelled it.
 */
object MatchKeys {
    private val NON_WORD = Regex("""[^A-Z0-9& ]""")
    private val SPACES = Regex("""\s+""")
    private val DIGITS = Regex("""\d+""")
    private val MONTHS = Regex(
        """\b(JAN(UARY)?|FEB(RUARY)?|MAR(CH)?|APR(IL)?|MAY|JUNE?|JULY?|AUG(UST)?|SEPT?(EMBER)?|OCT(OBER)?|NOV(EMBER)?|DEC(EMBER)?)\b""",
    )

    fun of(txn: Txn): String? {
        txn.counterparty?.let(::normalize)?.takeIf { it.isNotEmpty() }?.let { return "n:$it" }
        val description = txn.description?.let(::normalize)
            ?.replace(DIGITS, " ")?.replace(MONTHS, " ")?.replace(SPACES, " ")?.trim()
        return description?.takeIf { it.length >= 3 }?.let { "d:$it" }
    }

    private val MARKS = Regex("""\p{M}+""")

    /** "Café  Neza Ltd." -> "CAFE NEZA LTD". */
    fun normalize(text: String): String {
        // Most names in MoMo and I&M messages are plain ASCII: those skip taking accents off.
        val plain = if (text.all { it.code < 128 }) text else Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "")
        return plain.uppercase(Locale.ROOT).replace(NON_WORD, " ").replace(SPACES, " ").trim()
    }
}

package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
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
    /** What it cost on top: as the message says, or as the balances show ([feeWorkedOut]). */
    val feeMinor: Long,
    val currency: String,
    /** Local time as the provider stated it (Kigali time for MoMo and I&M). */
    val at: LocalDateTime,
    val counterparty: String? = null,
    /** The other side's phone number as the message shows it: whole, or with most of it masked. */
    val counterpartyPhone: String? = null,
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
    /** The provider's own number for it (MoMo's TxId, I&M's transaction reference). */
    val reference: String? = null,
    /** The other side's number, when the message quotes it: an I&M credit gives the TxId of the MoMo payment it came from. */
    val linkedReference: String? = null,
    /** No message names the fee: it was worked out from the balances, see [UnnamedCharges]. */
    val feeWorkedOut: Boolean = false,
) {
    val date: LocalDate get() = at.toLocalDate()

    /** Whether it happened in [month]. */
    fun isIn(month: YearMonth): Boolean = at.monthValue == month.monthValue && at.year == month.year
}

/**
 * The key a "use this category every time" rule is saved under: who the money went to or came
 * from, written the same way however the message spelled it. Worked out for every saved transaction
 * each time one changes, so it goes over the letters once instead of using regular expressions.
 */
object MatchKeys {
    /** What a key made from a name starts with. */
    internal const val NAME = "n:"

    fun of(txn: Txn): String? {
        val name = if (txn.template == Template.MOMO_MERCHANT_PAYMENT) txn.counterparty?.let(ShopNames::toldBy) else txn.counterparty
        name?.let(::normalize)?.takeIf { it.isNotEmpty() }?.let { return NAME + it }
        return txn.description?.let(::normalize)?.let(::withoutDates)?.takeIf { it.length >= 3 }?.let { "d:$it" }
    }

    /** The key that a payment to the shop of [key] has now, for a key from when one with the code in it was made for each till. */
    fun withoutCode(key: String): String = if (key.startsWith(NAME)) NAME + ShopNames.toldBy(key.removePrefix(NAME)) else key

    /** "Café  Neza Ltd." -> "CAFE NEZA LTD". */
    fun normalize(text: String): String {
        // Most names in MoMo and I&M messages are plain ASCII: those skip taking accents off.
        val upper = if (text.all { it.code < 128 }) text else unaccented(text).uppercase(Locale.ROOT)
        val out = StringBuilder(upper.length)
        for (c in upper) {
            when {
                isKeyLetter(c) || c == '&' -> out.append(c)
                c in 'a'..'z' -> out.append(c - 32)
                else -> out.space()
            }
        }
        return out.withoutEndSpace()
    }

    /** Whether [c] is part of a word in normalized text; a space or "&" parts words. */
    internal fun isKeyLetter(c: Char): Boolean = c in 'A'..'Z' || c in '0'..'9'

    /** Normalized [text] without digits and month names, so "Rent December 2026" is "RENT" every month. */
    private fun withoutDates(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c in 'A'..'Z') {
                var end = i + 1
                while (end < text.length && text[end] in 'A'..'Z') end++
                if (isMonth(text, i, end)) out.space() else out.append(text, i, end)
                i = end
            } else {
                if (c == '&') out.append(c) else out.space()
                i++
            }
        }
        return out.withoutEndSpace()
    }

    private fun isMonth(text: String, from: Int, to: Int): Boolean =
        to - from in 3..9 && MONTHS.any { it.length == to - from && text.startsWith(it, from) }

    /** One space, unless the text so far is empty or already ends with one. */
    private fun StringBuilder.space() {
        if (isNotEmpty() && last() != ' ') append(' ')
    }

    private fun StringBuilder.withoutEndSpace(): String = if (endsWith(' ')) substring(0, length - 1) else toString()

    /** [text] without its accents: "é" becomes "e". */
    private fun unaccented(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "")

    private val MARKS = Regex("""\p{M}+""")

    private val MONTHS = listOf(
        "JAN", "JANUARY", "FEB", "FEBRUARY", "MAR", "MARCH", "APR", "APRIL", "MAY", "JUN", "JUNE", "JUL", "JULY",
        "AUG", "AUGUST", "SEP", "SEPT", "SEPTEMBER", "OCT", "OCTOBER", "NOV", "NOVEMBER", "DEC", "DECEMBER",
    )
}

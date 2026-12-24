package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import java.time.Duration

/**
 * I&M gives a transfer that failed back with an alert of its own, "REVERSED : " and the line of the payment. The two
 * cancel out, so the money coming back is matched with the payment it undoes.
 */
internal object GivenBack {
    /** Most come back within minutes; a transfer to another bank can take days. */
    private val WITHIN: Duration = Duration.ofDays(30)

    private val REVERSED = Regex("""^REVERSED\s*:\s*""", RegexOption.IGNORE_CASE)

    /** Each payment that came back, by the id of the alert that gave it back. */
    fun find(txns: List<Txn>): Map<Long, Txn> {
        val back = txns.filter { it.template == Template.IMBANK_EMAIL_ALERT && it.direction == Direction.CREDIT && it.kind == TxKind.REFUND }
        if (back.isEmpty()) return emptyMap()
        val paid = txns.filter { it.template == Template.IMBANK_EMAIL_ALERT && it.direction == Direction.DEBIT }
            .groupBy { it.currency to it.amountMinor }
        val used = HashSet<Long>()
        val found = HashMap<Long, Txn>()
        for (refund in back.sortedBy { it.at }) {
            val payment = paid[refund.currency to refund.amountMinor].orEmpty()
                .filter { it.id !in used && !it.at.isAfter(refund.at) && Duration.between(it.at, refund.at) <= WITHIN && sameLine(it, refund) }
                .maxByOrNull { it.at } ?: continue
            used += payment.id
            found[refund.id] = payment
        }
        return found
    }

    /** With "REVERSED : " in front, the bank cuts a long line short. */
    private fun sameLine(payment: Txn, refund: Txn): Boolean {
        val original = payment.description?.let(MatchKeys::normalize)?.takeIf { it.isNotEmpty() } ?: return false
        val repeated = refund.description?.replace(REVERSED, "")?.let(MatchKeys::normalize)?.takeIf { it.isNotEmpty() } ?: return false
        return original.startsWith(repeated) || repeated.startsWith(original)
    }
}

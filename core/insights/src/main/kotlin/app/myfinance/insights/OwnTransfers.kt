package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import java.time.Duration

/**
 * Money you move between I&M and MoMo leaves two messages: I&M's alert and MoMo's SMS. When one of them is
 * known to be yours, so is the other, whatever name or words it carries: the same amount can't leave one of
 * your accounts, reach the other in the same minutes and still have been spent.
 */
internal object OwnTransfers {
    /** The money arrives within seconds, but I&M's time has no seconds and the two clocks differ a little. */
    private val APART: Duration = Duration.ofMinutes(10)

    /** An alert and an SMS that may be about the same money. */
    private class Match(val left: Txn, val arrived: Txn, val bothYours: Boolean, val apart: Duration)

    /** Whether [t] can be one side of a transfer between I&M and MoMo. */
    fun isBetweenBankAndMoMo(t: Txn): Boolean =
        t.template == Template.IMBANK_EMAIL_ALERT || canReachBank(t) || cameFromBank(t)

    /** Whether [t], your own money moving, is one that MoMo says is with your I&M account. */
    fun isMoMoWithBank(t: Txn): Boolean =
        if (t.direction == Direction.CREDIT) cameFromBank(t) && t.counterpartyBank == Categorizer.IMBANK
        else canReachBank(t) && (t.counterpartyBank == null || t.counterpartyBank == Categorizer.IMBANK)

    /** MoMo money that can have gone to an I&M account. MoMo has also written those as a bill paid to "eKash". */
    private fun canReachBank(t: Txn): Boolean = t.template == Template.MOMO_BANK_TRANSFER || t.template == Template.MOMO_BILL_PAYMENT

    /** MoMo money that came out of an I&M account, or out of a bank account MoMo's old message doesn't name. */
    private fun cameFromBank(t: Txn): Boolean = when (t.template) {
        Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO -> t.counterpartyBank == Categorizer.IMBANK
        Template.MOMO_BANK_DEPOSIT -> true
        else -> false
    }

    /**
     * The ids of both sides of every transfer in [txns]. [isYours] tells which messages are already known to be
     * your own money moving; between I&M and MoMo at least one side has to be.
     */
    fun find(txns: List<Txn>, isYours: (Txn) -> Boolean): Set<Long> = bankToMoMo(txns, isYours) + moMoToBank(txns)

    /**
     * I&M to MoMo shares no number, so the amount and the time tell. Each arrival belongs to one transfer: with
     * two of the same amount close together, the one that is yours on both sides goes first, then the closest.
     */
    private fun bankToMoMo(txns: List<Txn>, isYours: (Txn) -> Boolean): Set<Long> {
        val left = txns.filter { it.template == Template.IMBANK_EMAIL_ALERT && it.direction == Direction.DEBIT }
            .groupBy { it.currency to it.amountMinor }
        if (left.isEmpty()) return emptySet()
        val matches = txns.filter(::cameFromBank).flatMap { arrived ->
            val arrivedYours = isYours(arrived)
            left[arrived.currency to arrived.amountMinor].orEmpty().mapNotNull { alert ->
                val apart = Duration.between(alert.at, arrived.at).abs()
                if (apart > APART) return@mapNotNull null
                val leftYours = isYours(alert)
                if (arrivedYours || leftYours) Match(alert, arrived, arrivedYours && leftYours, apart) else null
            }
        }
        val found = HashSet<Long>()
        matches.sortedWith(compareByDescending<Match> { it.bothYours }.thenBy { it.apart }).forEach { match ->
            if (match.left.id !in found && match.arrived.id !in found) {
                found += match.left.id
                found += match.arrived.id
            }
        }
        return found
    }

    /** MoMo to I&M is exact: the I&M alert quotes the number of the MoMo payment. */
    private fun moMoToBank(txns: List<Txn>): Set<Long> {
        val arrived = txns.filter {
            it.template == Template.IMBANK_EMAIL_ALERT && it.direction == Direction.CREDIT && it.linkedReference != null
        }.associateBy { it.linkedReference }
        if (arrived.isEmpty()) return emptySet()
        return txns.filter { canReachBank(it) && it.reference != null }
            .flatMap { sent -> arrived[sent.reference]?.let { listOf(sent.id, it.id) }.orEmpty() }
            .toSet()
    }
}

package app.myfinance.insights

import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.LocalDateTime

/** Where MoMo's overdraft (MoMoAdvance) stands. */
data class OverdraftState(
    /** What you owe now: zero once it is all paid back. */
    val owedMinor: Long,
    /** What you can still use, when the messages give it away. */
    val availableMinor: Long?,
    /** Your limit: what was available plus what was owed, at the last use. */
    val limitMinor: Long?,
    val lastUsedAt: LocalDateTime?,
    /** When the app last saw it paid back in full. */
    val clearedAt: LocalDateTime?,
) {
    val used: Boolean get() = lastUsedAt != null

    companion object {
        val NEVER_USED = OverdraftState(0, null, null, null, null)
    }
}

/**
 * Works out what is owed on MoMo's overdraft from its messages. MoMoAdvance takes its money back out
 * of the next money that arrives, before any of it reaches your balance: so whenever a MoMo message
 * shows a balance above zero, nothing is owed, whatever messages the app may have missed.
 */
object OverdraftTracker {
    fun state(txns: List<Txn>): OverdraftState {
        val relevant = txns
            .filter { (it.wallet == Wallet.MOMO || it.wallet == Wallet.MOMO_ADVANCE) && it.currency == "RWF" }
            .sortedWith(compareBy({ it.at }, { it.id }))
        if (relevant.none { it.template == Template.MOMO_ADVANCE_USED }) return OverdraftState.NEVER_USED

        var owed = 0L
        // Whether [owed] started from a moment known to be zero, so the limit can be worked out.
        var baselineKnown = false
        var limit: Long? = null
        var lastAvailable: Long? = null
        var repaidSinceUse = 0L
        var lastUsedAt: LocalDateTime? = null
        var clearedAt: LocalDateTime? = null

        for (t in relevant) {
            when {
                t.template == Template.MOMO_ADVANCE_USED -> {
                    owed += t.amountMinor + t.feeMinor
                    val available = t.overdraftAvailableMinor
                    if (available != null) {
                        if (baselineKnown) {
                            limit = available + owed
                        } else if (limit != null) {
                            // Missed messages: what is available says what is owed.
                            owed = maxOf(owed, limit - available)
                            baselineKnown = true
                        }
                        lastAvailable = available
                        repaidSinceUse = 0
                    }
                    lastUsedAt = t.at
                }
                t.template == Template.MOMO_ADVANCE_REPAID -> {
                    val before = owed
                    owed = maxOf(0L, owed - t.amountMinor)
                    repaidSinceUse += minOf(before, t.amountMinor)
                    if (before > 0 && owed == 0L) clearedAt = t.at
                }
                t.wallet == Wallet.MOMO && (t.balanceAfterMinor ?: 0L) > 0L -> {
                    if (owed > 0) clearedAt = t.at
                    repaidSinceUse += owed
                    owed = 0
                    baselineKnown = true
                }
            }
        }
        val available = when {
            limit != null -> maxOf(0L, limit - owed)
            lastAvailable != null -> lastAvailable + repaidSinceUse
            else -> null
        }
        return OverdraftState(owed, available, limit, lastUsedAt, clearedAt)
    }
}

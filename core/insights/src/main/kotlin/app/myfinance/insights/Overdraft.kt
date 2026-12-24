package app.myfinance.insights

import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** What was owed on the overdraft from this moment on. */
data class OwedPoint(val at: LocalDateTime, val owedMinor: Long)

/** Where MoMo's overdraft (MoMoAdvance, or K'avance) stands. */
data class OverdraftState(
    /** What you owe now, charges included: zero once it is all paid back. */
    val owedMinor: Long,
    /** What you can still use: your limit less what you have used. Charges don't come off it. */
    val availableMinor: Long?,
    /** Your limit: what was available after a use, plus everything used by then. */
    val limitMinor: Long?,
    val lastUsedAt: LocalDateTime?,
    /** When the app last saw it paid back in full. */
    val clearedAt: LocalDateTime?,
    /** The part of [owedMinor] that is charges: a fee for each use, and interest for each day since. */
    val chargesMinor: Long = 0,
    /**
     * The interest MoMo took back with a repayment, by the repayment's id. No message names it: it is what was paid
     * back beyond what was used and the fees for using it, once everything is cleared.
     */
    val interest: Map<Long, Long> = emptyMap(),
    /** What was owed after each message that changed it, oldest first. */
    val history: List<OwedPoint> = emptyList(),
) {
    val used: Boolean get() = lastUsedAt != null

    companion object {
        val NEVER_USED = OverdraftState(0, null, null, null, null)
    }
}

/**
 * Works out what is owed on MoMo's overdraft from its messages, by MoMo's own terms: a fee of 3.25% each time it is
 * used, which its message states; 0.75% interest a day on what is used, which no message states; and what comes back
 * pays the charges first. MoMo takes its money back out of the next money that arrives, before any of it reaches
 * your balance: so whenever a MoMo message shows a balance above zero, nothing is owed, whatever messages the app may
 * have missed. In the same way, what MoMo says is still available tells how much is used.
 */
object OverdraftTracker {
    /** [today] adds the interest since the last message, while something is owed. */
    fun state(txns: List<Txn>, today: LocalDate? = null): OverdraftState {
        val relevant = txns
            .filter { (it.wallet == Wallet.MOMO || it.wallet == Wallet.MOMO_ADVANCE) && it.currency == "RWF" }
            .sortedWith(compareBy({ it.at }, { it.id }))
        if (relevant.none { it.template == Template.MOMO_ADVANCE_USED }) return OverdraftState.NEVER_USED
        val walk = Walk()
        for (t in relevant) {
            when {
                t.template == Template.MOMO_ADVANCE_USED -> walk.use(t)
                t.template == Template.MOMO_ADVANCE_REPAID -> walk.repay(t)
                t.wallet == Wallet.MOMO && (t.balanceAfterMinor ?: 0L) > 0L -> walk.positiveBalance(t.at)
            }
            walk.note(t.at)
        }
        return walk.end(today)
    }

    /** From the first use after nothing was owed until everything is paid back. */
    private class Spell(val fromNothing: Boolean) {
        var used = 0L
        var fees = 0L
        var repaid = 0L
        var interest = 0L
        var lastRepayment: Long? = null
    }

    /** Amounts ending in "Parts" are ten-thousandths of a franc, so that daily interest isn't rounded away. */
    private class Walk {
        private var used = 0L
        private var chargeParts = 0L
        private var limit: Long? = null
        private var available: Long? = null

        /** Whether it is certain that nothing is owed right now. False at first: earlier messages may be missing. */
        private var clear = false
        private var day: LocalDate? = null
        private var spell: Spell? = null
        private val interest = LinkedHashMap<Long, Long>()
        private var lastUsedAt: LocalDateTime? = null
        private var clearedAt: LocalDateTime? = null
        private val history = ArrayList<OwedPoint>()

        private val owed: Long get() = used + roundedUp(chargeParts)

        /** Keeps what is owed as of [at], when it is something new. */
        fun note(at: LocalDateTime) {
            if (owed != (history.lastOrNull()?.owedMinor ?: 0L)) history += OwedPoint(at, owed)
        }

        fun use(t: Txn) {
            passDaysUntil(t.date)
            val left = t.overdraftAvailableMinor
            val fromNothing = clear || (left != null && left + t.amountMinor == limit)
            if (fromNothing) {
                finishSpell()
                used = 0
                chargeParts = 0
            }
            val now = spell ?: Spell(fromNothing).also { spell = it }
            used += t.amountMinor
            if (left != null) {
                val known = limit
                when {
                    fromNothing -> limit = left + used
                    // What is left says what is used, whatever messages are missing.
                    known != null && known - left >= t.amountMinor -> used = known - left
                    // More is left than the limit allows for: MoMo raised it.
                    known != null -> limit = left + used
                }
                available = left
            }
            chargeParts += t.feeMinor * PARTS
            now.used += t.amountMinor
            now.fees += t.feeMinor
            clear = false
            lastUsedAt = t.at
        }

        fun repay(t: Txn) {
            passDaysUntil(t.date)
            spell?.let {
                it.repaid += t.amountMinor
                it.lastRepayment = t.id
            }
            val owedBefore = used + chargeParts
            val toCharges = minOf(t.amountMinor * PARTS, chargeParts)
            chargeParts -= toCharges
            val toUsed = minOf(used, t.amountMinor - toCharges / PARTS)
            used -= toUsed
            available = available?.plus(toUsed)
            if (used == 0L && chargeParts == 0L) {
                if (owedBefore > 0) clearedAt = t.at
                // With uses missing from before, some may still be owed.
                clear = spell?.fromNothing == true
            }
        }

        fun positiveBalance(at: LocalDateTime) {
            // The message about the money that came in can be read before the one about what was taken out of it.
            passDaysUntil(at.toLocalDate())
            if (used > 0 || chargeParts > 0) clearedAt = at
            available = available?.plus(used)
            used = 0
            chargeParts = 0
            clear = true
        }

        fun end(today: LocalDate?): OverdraftState {
            if (today != null) passDaysUntil(today)
            if (clear) finishSpell()
            return OverdraftState(
                owedMinor = owed,
                availableMinor = limit?.let { maxOf(0L, it - used) } ?: available,
                limitMinor = limit,
                lastUsedAt = lastUsedAt,
                clearedAt = clearedAt,
                chargesMinor = roundedUp(chargeParts),
                interest = interest,
                history = history,
            )
        }

        private fun passDaysUntil(date: LocalDate) {
            val from = day
            if (from != null && date.isAfter(from) && used > 0) {
                val parts = used * DAILY_INTEREST_PARTS * ChronoUnit.DAYS.between(from, date)
                chargeParts += parts
                spell?.let { it.interest += parts }
            }
            if (from == null || date.isAfter(from)) day = date
        }

        /**
         * What came back beyond what was used and its fees is the interest. It is only taken as that when it agrees
         * with the terms: a missing message would leave a gap of a whole payment.
         */
        private fun finishSpell() {
            val done = spell ?: return
            spell = null
            val repayment = done.lastRepayment ?: return
            if (!done.fromNothing) return
            val paid = done.repaid - done.used - done.fees
            val expected = roundedUp(done.interest)
            val room = ROUNDING + expected / 20
            if (paid > 0 && paid in expected - room..expected + room) interest[repayment] = paid
        }

        private fun roundedUp(parts: Long): Long = (parts + PARTS - 1) / PARTS
    }

    private const val PARTS = 10_000L

    /** 0.75% a day. */
    private const val DAILY_INTEREST_PARTS = 75L

    /** MoMo rounds each charge its own way: over a spell that came to 6 francs at most. */
    private const val ROUNDING = 10L
}

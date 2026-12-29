package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import java.time.Duration
import java.time.LocalDateTime

/** Some of a payment that came back, as each of the two knows the other: its transaction, when that was and how much. */
data class Back(val txnId: Long, val at: LocalDateTime, val minor: Long)

/**
 * What came back of a payment is taken off that payment, so that it counts for what it cost you in the end, in the month
 * you made it: money left on a card that you put on it in July and took off in August never was July's spending, and no
 * month has less than nothing in it. What there is no payment for counts as money that came in.
 *
 * Betting has a rule of its own, see [Betting].
 */
object MoneyBack {
    /**
     * How long one of just that amount, or one with nothing in common but what you filed it under, is likelier than what
     * was paid last. Two of the same round amount months apart say nothing.
     */
    private val LATELY: Duration = Duration.ofDays(30)

    /** What comes back within this of a payment is likely some of that one: the change, or what a card had left. */
    private val JUST_PAID: Duration = Duration.ofHours(12)

    /** [all] with what came back marked on both sides, see [Categorized.back]. [people] knows who has more than one spelling. */
    fun settle(all: List<Categorized>, people: SamePeople = SamePeople.NONE): List<Categorized> {
        val refunds = all.filter(::isMoneyBack).sortedWith(OLDEST_FIRST)
        if (refunds.isEmpty()) return all
        val payments = all.filter { it.txn.direction == Direction.DEBIT && it.category != Categories.BETTING && it.category.type != CategoryType.LOAN }
            .sortedWith(OLDEST_FIRST.reversed())
        val byId = payments.associateBy { it.txn.id }
        val byPayee = payments.filter { it.matchKey != null }.groupBy { people.of(it.matchKey!!) }
        val reversed = GivenBack.find(all.map { it.txn })

        val left = HashMap<Long, Long>()
        fun left(payment: Categorized): Long = left[payment.txn.id] ?: payment.txn.amountMinor
        val back = HashMap<Long, MutableList<Back>>()
        for (refund in refunds) {
            val t = refund.txn
            var open = t.amountMinor
            fun takeOff(payment: Categorized) {
                val part = minOf(open, left(payment))
                if (part <= 0) return
                open -= part
                left[payment.txn.id] = left(payment) - part
                back.getOrPut(payment.txn.id) { ArrayList(1) } += Back(t.id, t.at, part)
                back.getOrPut(t.id) { ArrayList(1) } += Back(payment.txn.id, payment.txn.at, part)
            }
            fun before(list: List<Categorized>?) = list.orEmpty().filter { it.txn.currency == t.currency && !it.txn.at.isAfter(t.at) }

            // Where the bank says which one it was, it is that one and no other.
            val known = reversed[t.id]
            if (known != null) {
                byId[known.id]?.let(::takeOff)
                continue
            }
            val there = before(refund.matchKey?.let { byPayee[people.of(it)] })
            fun within(list: List<Categorized>, time: Duration) = list.filter { Duration.between(it.txn.at, t.at) <= time }
            // One of just that amount is the likeliest, unless something else was only just paid. After that, what was paid last.
            within(there, JUST_PAID).ifEmpty { within(there, LATELY) }.firstOrNull { left(it) == open }?.let(::takeOff)
            for (payment in there) if (open > 0) takeOff(payment)
            // Filed among payments to someone else: a friend's share of a meal.
            if (there.isEmpty() && refund.category.type == CategoryType.SPENDING) {
                within(before(payments), LATELY).filter { it.category == refund.category }.forEach { if (open > 0) takeOff(it) }
            }
        }
        if (back.isEmpty()) return all
        return all.map { c -> back[c.txn.id]?.let { c.copy(back = it) } ?: c }
    }

    /** Money in that is counted among payments, or that its message calls a refund. */
    private fun isMoneyBack(c: Categorized): Boolean = c.txn.direction == Direction.CREDIT && when {
        c.category == Categories.BETTING -> false
        c.category.type == CategoryType.SPENDING -> true
        else -> c.category == Categories.REFUNDS && c.txn.kind == TxKind.REFUND
    }

    private val OLDEST_FIRST = compareBy<Categorized>({ it.txn.at }, { it.txn.id })
}

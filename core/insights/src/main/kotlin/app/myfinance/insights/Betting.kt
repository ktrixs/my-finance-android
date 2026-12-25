package app.myfinance.insights

import app.myfinance.parser.Direction
import java.time.YearMonth

/** What went into betting and what came back out of it. */
data class BettingTotal(
    val putInMinor: Long,
    val cameBackMinor: Long,
    /** How many times you put money in. */
    val payments: Int,
    /** How many times money came back. */
    val payouts: Int,
) {
    /** What it cost you; below 0 when more came back than went in. */
    val costMinor: Long get() = putInMinor - cameBackMinor
}

/**
 * Betting goes by the month. What you take back out of a betting account is your own money for as long as it is no
 * more than what you put in, so it comes off that instead of counting as income. In a month you are ahead, what is on
 * top was won: that alone counts as income, and none of the month's betting as spending. So every month has one figure
 * for betting, and money in less money out still is what your balances did.
 */
object Betting {
    /**
     * [all] with your winnings marked, payment by payment in the order they came: what the month looked like on any
     * day of it then stays as it was, however it goes on.
     */
    fun settle(all: List<Categorized>): List<Categorized> {
        val betting = all.filter { it.category == Categories.BETTING }
        if (betting.isEmpty()) return all
        val won = HashMap<Long, Long>()
        for (month in betting.groupBy { YearMonth.from(it.txn.date) to it.txn.currency }.values) {
            var ahead = 0L
            for (t in month.map { it.txn }.sortedWith(compareBy<Txn> { it.at }.thenBy { it.id })) {
                val before = ahead
                ahead += if (t.direction == Direction.CREDIT) t.amountMinor else -t.amountMinor
                won[t.id] = ahead.coerceAtLeast(0) - before.coerceAtLeast(0)
            }
        }
        return all.map { c ->
            val part = won[c.txn.id] ?: 0L
            if (c.wonMinor == part) c else c.copy(wonMinor = part)
        }
    }

    /** What the betting among [all] came to, in amounts of one currency. */
    fun total(all: List<Categorized>): BettingTotal {
        val (back, paid) = all.filter { it.category == Categories.BETTING }.map { it.txn }.partition { it.direction == Direction.CREDIT }
        return BettingTotal(paid.sumOf { it.amountMinor }, back.sumOf { it.amountMinor }, paid.size, back.size)
    }
}

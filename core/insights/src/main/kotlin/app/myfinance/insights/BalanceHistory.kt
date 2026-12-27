package app.myfinance.insights

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * A balance a provider stated after a transaction, and what that transaction had added to it (below zero: taken away).
 * [id] goes up in the order that the messages were saved in.
 */
data class BalancePoint(val walletId: Long, val at: LocalDateTime, val balanceMinor: Long, val changeMinor: Long = 0, val id: Long = 0)

object BalanceHistory {
    private val IN_ORDER = compareBy<BalancePoint>({ it.at }, { it.walletId }, { it.id })

    /**
     * Which of the balances that a wallet had at the [sameTime] was the last one. I&M's times have no seconds, and its
     * emails don't always come in the order that the money moved in. The figures tell: a payment starts from the balance
     * that the one before it left, so the last balance is the one that no other started from. Where that doesn't settle
     * it, the last one saved counts, which is at the end.
     */
    fun <T> newest(sameTime: List<T>, balance: (T) -> Long, change: (T) -> Long): T {
        if (sameTime.size == 1) return sameTime.first()
        val ends = sameTime.filterIndexed { i, one ->
            // I&M can have taken its charge in between, which no message says.
            sameTime.withIndex().none { (j, next) -> j != i && balance(one) - (balance(next) - change(next)) in 0..UnnamedCharges.MOST_FOR_EKASH }
        }
        return ends.singleOrNull() ?: sameTime.last()
    }

    /**
     * The total of your wallets' balances at the end of each day from [from] to [to], less what the overdraft owed
     * then ([owed]: MoMo states a balance of 0 while it is in use). Each wallet keeps its last stated balance until a
     * new one arrives. Before its first message a wallet stands at what it held just before that message, so the
     * total doesn't jump the day the app gets to know an account. Null for every day when no balance is known.
     */
    fun daily(points: List<BalancePoint>, from: LocalDate, to: LocalDate, owed: List<OwedPoint> = emptyList()): List<Long?> {
        if (to.isBefore(from)) return emptyList()
        val sorted = points.sortedWith(IN_ORDER)
        val latest = HashMap<Long, Long>()
        for (point in sorted) latest.getOrPut(point.walletId) { (point.balanceMinor - point.changeMinor).coerceAtLeast(0) }
        var next = 0
        var nextOwed = 0
        var owedNow = 0L
        val days = ArrayList<Long?>()
        var day = from
        while (!day.isAfter(to)) {
            while (next < sorted.size && !sorted[next].at.toLocalDate().isAfter(day)) {
                val point = sorted[next]
                var end = next + 1
                while (end < sorted.size && sorted[end].at == point.at && sorted[end].walletId == point.walletId) end++
                latest[point.walletId] = newest(sorted.subList(next, end), BalancePoint::balanceMinor, BalancePoint::changeMinor).balanceMinor
                next = end
            }
            while (nextOwed < owed.size && !owed[nextOwed].at.toLocalDate().isAfter(day)) owedNow = owed[nextOwed++].owedMinor
            days += if (latest.isEmpty()) null else latest.values.sum() - owedNow
            day = day.plusDays(1)
        }
        return days
    }
}

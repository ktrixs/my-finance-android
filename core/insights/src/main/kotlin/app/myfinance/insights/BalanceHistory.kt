package app.myfinance.insights

import java.time.LocalDate
import java.time.LocalDateTime

/** A balance a provider stated after a transaction, and what that transaction had added to it (below zero: taken away). */
data class BalancePoint(val walletId: Long, val at: LocalDateTime, val balanceMinor: Long, val changeMinor: Long = 0)

object BalanceHistory {
    /**
     * The total of your wallets' balances at the end of each day from [from] to [to], less what the overdraft owed
     * then ([owed]: MoMo states a balance of 0 while it is in use). Each wallet keeps its last stated balance until a
     * new one arrives. Before its first message a wallet stands at what it held just before that message, so the
     * total doesn't jump the day the app gets to know an account. Null for every day when no balance is known.
     */
    fun daily(points: List<BalancePoint>, from: LocalDate, to: LocalDate, owed: List<OwedPoint> = emptyList()): List<Long?> {
        if (to.isBefore(from)) return emptyList()
        val sorted = points.sortedBy { it.at }
        val latest = HashMap<Long, Long>()
        for (point in sorted) latest.getOrPut(point.walletId) { (point.balanceMinor - point.changeMinor).coerceAtLeast(0) }
        var next = 0
        var nextOwed = 0
        var owedNow = 0L
        val days = ArrayList<Long?>()
        var day = from
        while (!day.isAfter(to)) {
            while (next < sorted.size && !sorted[next].at.toLocalDate().isAfter(day)) {
                latest[sorted[next].walletId] = sorted[next].balanceMinor
                next++
            }
            while (nextOwed < owed.size && !owed[nextOwed].at.toLocalDate().isAfter(day)) owedNow = owed[nextOwed++].owedMinor
            days += if (latest.isEmpty()) null else latest.values.sum() - owedNow
            day = day.plusDays(1)
        }
        return days
    }
}

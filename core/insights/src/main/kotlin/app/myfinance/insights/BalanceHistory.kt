package app.myfinance.insights

import java.time.LocalDate
import java.time.LocalDateTime

/** A balance a provider stated after a transaction. */
data class BalancePoint(val walletId: Long, val at: LocalDateTime, val balanceMinor: Long)

object BalanceHistory {
    /**
     * The total of your wallets' balances at the end of each day from [from] to [to]. Each wallet keeps
     * its last stated balance until a new one arrives. Null for days before any balance is known.
     */
    fun daily(points: List<BalancePoint>, from: LocalDate, to: LocalDate): List<Long?> {
        if (to.isBefore(from)) return emptyList()
        val sorted = points.sortedBy { it.at }
        val latest = HashMap<Long, Long>()
        var next = 0
        val days = ArrayList<Long?>()
        var day = from
        while (!day.isAfter(to)) {
            while (next < sorted.size && !sorted[next].at.toLocalDate().isAfter(day)) {
                latest[sorted[next].walletId] = sorted[next].balanceMinor
                next++
            }
            days += if (latest.isEmpty()) null else latest.values.sum()
            day = day.plusDays(1)
        }
        return days
    }
}

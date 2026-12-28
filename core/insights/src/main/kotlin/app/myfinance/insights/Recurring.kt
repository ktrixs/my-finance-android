package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

enum class Cadence(val label: String, val days: Int) {
    WEEKLY("Every week", 7),
    MONTHLY("Every month", 30),
    ;

    /** What a payment of [amountMinor] at this rhythm costs in a month: 52 weeks make 12 months. */
    fun monthly(amountMinor: Long): Long = when (this) {
        WEEKLY -> (amountMinor * 52 / 12.0).roundToLong()
        MONTHLY -> amountMinor
    }
}

/** A payment that comes back on a schedule: a subscription, a bill, rent. */
data class RecurringPayment(
    val name: String,
    val matchKey: String,
    val category: Category,
    /** The usual amount (the median of the payments seen). */
    val typicalMinor: Long,
    val cadence: Cadence,
    val lastDate: LocalDate,
    val nextDate: LocalDate,
    val timesSeen: Int,
    /** What it costs in a month at this rhythm. */
    val monthlyMinor: Long,
) {
    /** How many times it comes again from [from] on and before [until]. */
    fun timesDue(from: LocalDate, until: LocalDate): Int =
        generateSequence(nextDate) { it.plusDays(cadence.days.toLong()) }.takeWhile { it.isBefore(until) }.count { !it.isBefore(from) }
}

/**
 * Finds payments made to the same payee at a steady rhythm and for a similar amount: bills,
 * subscriptions, rent, a gym. It needs three payments at least, and the last one must be recent enough
 * that the habit still looks alive. Everyday spending (the weekly shop, rides, meals out), betting and money
 * for people you know are left out even when they are regular: none is a commitment to plan around. A
 * person you pay for something, like your landlord, is found once their payments are filed under it.
 */
object RecurringDetector {
    private const val LOOKBACK_DAYS = 200L
    private const val MIN_PAYMENTS = 3
    private val EVERYDAY = setOf(
        Categories.GROCERIES,
        Categories.EATING_OUT,
        Categories.TRANSPORT,
        Categories.SHOPPING,
        Categories.CASH,
        Categories.FEES,
        Categories.SENT_PEOPLE,
        Categories.GIFTS,
        Categories.BETTING,
    )

    fun detect(all: List<Categorized>, today: LocalDate, currency: String): List<RecurringPayment> {
        val since = today.minusDays(LOOKBACK_DAYS)
        return all.asSequence()
            .filter {
                it.txn.currency == currency && it.txn.direction == Direction.DEBIT && it.matchKey != null &&
                    it.category.type == CategoryType.SPENDING && it.category !in EVERYDAY &&
                    it.txn.template != Template.MOMO_CASH_OUT &&
                    !it.txn.date.isBefore(since) && !it.txn.date.isAfter(today)
            }
            .groupBy { it.matchKey!! }
            .mapNotNull { (key, payments) -> recurring(key, payments, today) }
            .sortedBy { it.nextDate }
    }

    private fun recurring(key: String, payments: List<Categorized>, today: LocalDate): RecurringPayment? {
        // Several payments on one day (topping up twice) count as one visit.
        val visits = payments.groupBy { it.txn.date }.toSortedMap().map { (date, list) -> date to list.sumOf { it.txn.amountMinor } }
        if (visits.size < MIN_PAYMENTS) return null
        val gaps = visits.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.first, b.first).toDouble() }
        val gap = median(gaps)
        val cadence = when {
            gap in 6.0..8.0 -> Cadence.WEEKLY
            gap in 25.0..35.0 -> Cadence.MONTHLY
            else -> return null
        }
        val steadyGaps = gaps.count { abs(it - gap) <= gap * 0.35 }
        if (steadyGaps < gaps.size * 0.6) return null
        val amounts = visits.map { it.second.toDouble() }
        val typical = median(amounts)
        val similar = amounts.count { abs(it - typical) <= typical * 0.35 }
        if (similar < amounts.size * 0.6) return null
        val last = visits.last().first
        // Stop calling it recurring once it is well overdue.
        if (ChronoUnit.DAYS.between(last, today) > gap * 1.6) return null
        var next = last.plusDays(gap.roundToLong())
        while (next.isBefore(today)) next = next.plusDays(gap.roundToLong())
        val latest = payments.maxBy { it.txn.at }
        return RecurringPayment(
            name = Names.display(latest.txn.counterparty?.takeIf { it.isNotBlank() } ?: latest.txn.description),
            matchKey = key,
            category = payments.groupingBy { it.category }.eachCount().maxBy { it.value }.key,
            typicalMinor = typical.roundToLong(),
            cadence = cadence,
            lastDate = last,
            nextDate = next,
            timesSeen = visits.size,
            monthlyMinor = cadence.monthly(typical.roundToLong()),
        )
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}

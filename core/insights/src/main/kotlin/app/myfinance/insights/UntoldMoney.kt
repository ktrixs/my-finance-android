package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.abs

/** Money that left your bank account, or came to it, without an alert that says so. */
data class Untold(
    /** The alerts around it: it moved some time between the two. */
    val after: LocalDateTime,
    val before: LocalDateTime,
    /** What the first of them left on the account, and what the second one started from. */
    val fromMinor: Long,
    val toMinor: Long,
    /** Below 0 when it left. What your MoMo, or you, told of in between isn't in it. */
    val minor: Long,
) {
    /** Told in the month that the bank's balance first showed it in. */
    val month: YearMonth get() = YearMonth.from(before)
}

/**
 * I&M doesn't send an alert for every payment, but every alert says what the account holds after it. Where one alert doesn't
 * lead to the next, money moved that no page could count.
 */
object UntoldMoney {
    /** Less than this is a charge that the bank took without naming it. */
    private const val LEAST = 500L

    /** So much can be left over where alerts are only out of order: the bank's charge on each of them. */
    private const val CHARGES = 100L

    /** Money between I&M and MoMo is on both sides within minutes. */
    private val APART: Duration = Duration.ofMinutes(15)

    /** Alerts that came out of order are straight again after so long. */
    private val STRAIGHT: Duration = Duration.ofDays(2)

    /** An alert can come hours late, so nothing is said to be missing before the day after is over. */
    private const val LATE_DAYS = 2L

    /** From one alert to the next: what the balances say beyond everything that is known. */
    private class Step(val after: LocalDateTime, val before: LocalDateTime, val fromMinor: Long, val toMinor: Long, val minor: Long, val typed: List<Txn>)

    /** All of it, the newest first. */
    fun find(all: List<Categorized>, today: LocalDate): List<Untold> {
        val steps = steps(all).filter { it.minor != 0L }
        val found = ArrayList<Untold>()
        var i = 0
        while (i < steps.size) {
            val straight = straightAgain(steps, i)
            if (straight != null) {
                i = straight + 1
                continue
            }
            val step = steps[i++]
            if (abs(step.minor) >= LEAST && step.before.toLocalDate() <= today.minusDays(LATE_DAYS)) found += Untold(step.after, step.before, step.fromMinor, step.toMinor, step.minor)
        }
        return found.asReversed()
    }

    /**
     * What you had the app count because no alert told of it, and one came after all: the balances have room for only one of
     * the two. By the id of what you had counted.
     */
    fun toldAfterAll(all: List<Categorized>): Set<Long> = steps(all).flatMapTo(HashSet()) { step ->
        var over = step.minor
        // What is counted twice stands in the way of the balance by exactly as much as it is.
        step.typed.filter { t -> (abs(over + t.changeMinor) <= CHARGES && abs(over) >= LEAST).also { if (it) over += t.changeMinor } }.map { it.id }
    }

    /** The last of the steps from the [first] on that together come to nothing: alerts out of order, and nothing missing. */
    private fun straightAgain(steps: List<Step>, first: Int): Int? {
        var sum = steps[first].minor
        var next = first + 1
        while (next < steps.size && Duration.between(steps[first].after, steps[next].before) <= STRAIGHT) {
            sum += steps[next].minor
            if (abs(sum) <= CHARGES) return next
            next++
        }
        return null
    }

    private fun steps(all: List<Categorized>): List<Step> {
        val bank = all.map { it.txn }.filter { it.wallet == Wallet.IM_BANK && it.currency == "RWF" }.sortedWith(compareBy({ it.at }, { it.id }))
        val (alerts, noBalance) = bank.partition { it.template == Template.IMBANK_EMAIL_ALERT && it.balanceAfterMinor != null }
        if (alerts.size < 2) return emptyList()
        val others = (noBalance + toldByMoMo(all, alerts)).sortedBy { it.at }
        // I&M's times have no seconds: the alerts of one minute are one step, whatever order they came in.
        val minutes = joined(alerts.groupBy { it.at }.values)
        var next = others.indexOfFirst { it.at > minutes.first().first().at }.let { if (it < 0) others.size else it }
        return minutes.zipWithNext { earlier, later ->
            val between = ArrayList<Txn>()
            while (next < others.size && others[next].at <= later.first().at) between += others[next++]
            val from = held(earlier)
            val to = before(later)
            val (typed, told) = between.partition { it.source == SourceChannel.MANUAL }
            val (inPart, byMoMo) = told.partition { it.wallet == Wallet.IM_BANK }
            // Money that MoMo says went to I&M left MoMo: it is the other way round here.
            val untold = to - from - typed.sumOf { it.changeMinor } + byMoMo.sumOf { it.ownMinor }
            // An alert that could only be read in part has no balance. Those around it show whether it is one of its own.
            val rest = inPart.fold(untold) { left, t -> if (abs(left - t.changeMinor) < abs(left)) left - t.changeMinor else left }
            Step(earlier.first().at, later.first().at, from, to, rest, typed)
        }
    }

    /**
     * An alert that leaves exactly what the one before it left was in that already, and only came later: I&M sends some of a
     * day at midnight. It belongs to where something is missing, or one payment would be told as two.
     */
    private fun joined(minutes: Collection<List<Txn>>): List<List<Txn>> {
        val steps = ArrayList<List<Txn>>()
        for (minute in minutes) {
            val last = steps.lastOrNull()
            val missing = steps.size > 1 && before(steps.last()) != held(steps[steps.size - 2])
            if (last != null && missing && held(minute) == held(last) && before(minute) != held(minute)) steps[steps.lastIndex] = last + minute else steps += minute
        }
        return steps
    }

    private fun before(sameMinute: List<Txn>): Long = held(sameMinute) - sameMinute.sumOf { it.changeMinor }

    private fun held(sameMinute: List<Txn>): Long = BalanceHistory.newest(sameMinute, { it.balanceAfterMinor!! }, { it.changeMinor }).balanceAfterMinor!!

    private val Txn.changeMinor: Long get() = if (direction == Direction.CREDIT) amountMinor - feeMinor else -(amountMinor + feeMinor)

    /** Without the fee, which MoMo kept. */
    private val Txn.ownMinor: Long get() = if (direction == Direction.CREDIT) amountMinor else -amountMinor

    /** Your own money moving between I&M and MoMo that only MoMo wrote about. */
    private fun toldByMoMo(all: List<Categorized>, alerts: List<Txn>): List<Txn> {
        val byAmount = alerts.groupBy { it.direction to it.amountMinor }
        val quoted = alerts.mapNotNullTo(HashSet()) { it.linkedReference }
        val used = HashSet<Long>()
        return all.filter { it.category.type == CategoryType.TRANSFER && it.txn.currency == "RWF" && OwnTransfers.isMoMoWithBank(it.txn) }
            .map { it.txn }
            .sortedBy { it.at }
            .filter { t ->
                if (t.reference != null && t.reference in quoted) return@filter false
                val otherSide = if (t.direction == Direction.CREDIT) Direction.DEBIT else Direction.CREDIT
                val alert = byAmount[otherSide to t.amountMinor].orEmpty()
                    .filter { it.id !in used && Duration.between(it.at, t.at).abs() <= APART }
                    .minByOrNull { Duration.between(it.at, t.at).abs() }
                alert?.let { used += it.id } == null
            }
    }
}

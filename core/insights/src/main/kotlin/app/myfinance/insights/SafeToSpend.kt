package app.myfinance.insights

import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Something that must come out of the money you have before payday. */
data class SetAside(
    val name: String,
    val amountMinor: Long,
    /** About when, for a monthly payment you already made once: a month after the last time. */
    val about: LocalDate? = null,
)

/** A payment to make every month that nothing has paid in full since the last payday, though it is due before the next one. */
data class Unpaid(
    val payment: PlannedPayment,
    val leftMinor: Long,
    /** When it was paid last, before that payday or in part since. */
    val lastPaid: LocalDate? = null,
    /** A month after you last paid all of it, the day it is usually paid by. Null where nothing tells. */
    val usuallyBy: LocalDate? = null,
)

/**
 * What you can spend each day until your next salary: the money on MoMo and I&M, less what the overdraft
 * owes, less what must come out of it first. That is the payments to make not yet paid since the last
 * payday, the regular bills due before the next one, and what your plan still saves.
 */
data class SafeToSpend(
    val availableMinor: Long,
    /** The day the next salary is expected; the first of next month when no salary was found. */
    val payday: LocalDate,
    /** The payday follows your salary alerts, or is the day you set. */
    val paydayFromSalary: Boolean,
    /** Days to make the money last, today included. */
    val daysLeft: Int,
    val payments: List<SetAside>,
    val bills: List<SetAside>,
    /** What your plan still saves before payday. */
    val savingMinor: Long,
    /** You set the payday yourself. */
    val paydaySetByYou: Boolean = false,
    /** Payments to make that what is on Binance can pay, as it did last time. MoMo and I&M needn't keep anything for them. */
    val fromBinance: List<SetAside> = emptyList(),
    /** The payments to make every month that are still to pay, wherever their money comes from. */
    val unpaid: List<Unpaid> = emptyList(),
) {
    val paymentsMinor: Long get() = payments.sumOf { it.amountMinor }
    val billsMinor: Long get() = bills.sumOf { it.amountMinor }
    val setAsideMinor: Long get() = paymentsMinor + billsMinor + savingMinor

    /** Left to spend until payday; below zero when what must come out is more than there is. */
    val safeMinor: Long get() = availableMinor - setAsideMinor

    /** A day's share, rounded down to 100; 0 when nothing is safe to spend. */
    val perDayMinor: Long get() = if (safeMinor <= 0) 0 else safeMinor / daysLeft / ROUND * ROUND

    val shortMinor: Long get() = (-safeMinor).coerceAtLeast(0)

    private companion object {
        const val ROUND = 100L
    }
}

object SafeToSpendCalculator {
    /**
     * [availableMinor] is MoMo and I&M now, less what the overdraft owes. [all] has Binance in RWF, see
     * [UsdtRates.inRwf]; [recurring] is what MoMo and I&M pay regularly. [monthlySaveMinor] is what your
     * plan saves a month (0 without a plan). Payments to make count as paid by what was linked to them since
     * the last payday; bills that are themselves payments to make aren't counted twice. More saved in the month
     * before that payday than the plan asks for is saving done ahead, so it isn't set aside a second time.
     * [nextPayday] is the day you say the next salary comes; without it the last one's day is taken.
     * [onBinanceMinor] is what is on Binance, in RWF: a payment to make that you last paid from there comes out of
     * that first. It takes savings, so the plan's saving goes by what is left of those.
     */
    fun compute(
        availableMinor: Long,
        all: List<Categorized>,
        planned: PlannedBook,
        recurring: List<RecurringPayment>,
        salary: FoundSalary?,
        monthlySaveMinor: Long,
        today: LocalDate,
        currency: String = "RWF",
        nextPayday: LocalDate? = null,
        onBinanceMinor: Long = 0,
    ): SafeToSpend {
        val setByYou = nextPayday != null && nextPayday.isAfter(today)
        val period = if (setByYou) periodUntil(nextPayday, salary) else period(salary, today)

        val payments = ArrayList<SetAside>()
        val fromBinance = ArrayList<SetAside>()
        val unpaid = ArrayList<Unpaid>()
        var onBinance = onBinanceMinor.coerceAtLeast(0)
        for (p in planned.payments) {
            if (p.currency != currency || p.addedAt.toLocalDate().isAfter(today)) continue
            val paid = planned.paidBy(p).filter { !it.date.isAfter(today) }
            val open = open(p, paid, period) ?: continue
            if (p.monthly) unpaid += open
            val due = SetAside(p.name, open.leftMinor, open.usuallyBy?.takeIf { !it.isBefore(today) })
            val covered = if (paid.lastOrNull()?.wallet == Wallet.BINANCE) minOf(due.amountMinor, onBinance) else 0
            onBinance -= covered
            if (covered > 0) fromBinance += due.copy(amountMinor = covered)
            if (due.amountMinor > covered) payments += due.copy(amountMinor = due.amountMinor - covered)
        }

        val plannedKeys = all.filter { it.txn.id in planned.links }.mapNotNull { it.matchKey }.toSet()
        val bills = recurring.filter { it.matchKey !in plannedKeys }
            .map { SetAside(it.name, it.typicalMinor * it.timesDue(today, period.payday)) }
            .filter { it.amountMinor > 0 }
            .sortedByDescending { it.amountMinor }

        val saved = Analytics.netSaved(all, period.start, today, currency) - fromBinance.sumOf { it.amountMinor }
        val savedBefore = Analytics.netSaved(all, period.start.minusMonths(1), period.start.minusDays(1), currency)
        val ahead = (savedBefore - monthlySaveMinor).coerceAtLeast(0)

        return SafeToSpend(
            availableMinor = availableMinor,
            payday = period.payday,
            paydayFromSalary = salary != null || setByYou,
            daysLeft = ChronoUnit.DAYS.between(today, period.payday).toInt().coerceAtLeast(1),
            payments = payments,
            bills = bills,
            // What went out of the savings needn't be put back before payday, so this never asks for more than the plan.
            savingMinor = (monthlySaveMinor - saved - ahead).coerceIn(0, monthlySaveMinor),
            paydaySetByYou = setByYou,
            fromBinance = fromBinance,
            unpaid = unpaid,
        )
    }

    /** What [p] still takes before the next payday, or null when nothing. [paid] is what paid it so far, oldest first. */
    private fun open(p: PlannedPayment, paid: List<Txn>, period: Period): Unpaid? {
        val lastPaid = paid.lastOrNull()?.date
        if (!p.monthly) return Unpaid(p, PlannedPayments.left(p.amountMinor, paid), lastPaid).takeIf { it.leftMinor > 0 }
        val (before, sincePayday) = paid.partition { it.date.isBefore(period.start) }
        val left = PlannedPayments.left(p.amountMinor, sincePayday)
        if (left == 0L) return null
        // Paid in full before the last payday, it is due again a month later. That can be after the next payday.
        val last = before.lastOrNull()?.date
        val inFull = last != null && sincePayday.isEmpty() &&
            PlannedPayments.left(p.amountMinor, before.filter { it.date.isAfter(last.minusMonths(1)) }) == 0L
        val again = if (inFull) last.plusMonths(1) else null
        if (again != null && !again.isBefore(period.payday)) return null
        return Unpaid(p, left, lastPaid, again)
    }

    /** From the last payday to the next one. */
    data class Period(val start: LocalDate, val payday: LocalDate)

    /** The pay period that ends on [nextPayday]: it starts with your last salary, or a month before without a recent one. */
    private fun periodUntil(nextPayday: LocalDate, salary: FoundSalary?): Period {
        val start = salary?.lastDate?.takeIf { it.isAfter(nextPayday.minusMonths(3)) } ?: nextPayday.minusMonths(1)
        return Period(start, nextPayday)
    }

    /**
     * The pay period today is in: the salary comes back on the same day each month (the last day, in a
     * shorter month). A salary that is late moves payday to next month, so the money is made to last.
     * Without a salary, the period is the calendar month.
     */
    fun period(salary: FoundSalary?, today: LocalDate): Period {
        if (salary == null) {
            val first = today.withDayOfMonth(1)
            return Period(first, first.plusMonths(1))
        }
        val day = salary.lastDate.dayOfMonth
        val on = { month: YearMonth -> month.atDay(minOf(day, month.lengthOfMonth())) }
        var month = YearMonth.from(salary.lastDate).plusMonths(1)
        while (!on(month).isAfter(today)) month = month.plusMonths(1)
        return Period(on(month.minusMonths(1)), on(month))
    }
}

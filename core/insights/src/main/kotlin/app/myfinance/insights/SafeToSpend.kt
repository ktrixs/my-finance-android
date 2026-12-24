package app.myfinance.insights

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Something that must come out of the money you have before payday. */
data class SetAside(val name: String, val amountMinor: Long)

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
     * [availableMinor] is MoMo and I&M now, less what the overdraft owes. [monthlySaveMinor] is what your
     * plan saves a month (0 without a plan). Payments to make count as paid by what was linked to them since
     * the last payday; bills that are themselves payments to make aren't counted twice. More saved in the month
     * before that payday than the plan asks for is saving done ahead, so it isn't set aside a second time.
     * [nextPayday] is the day you say the next salary comes; without it the last one's day is taken.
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
    ): SafeToSpend {
        val setByYou = nextPayday != null && nextPayday.isAfter(today)
        val period = if (setByYou) periodUntil(nextPayday, salary) else period(salary, today)
        val inPeriod = { date: LocalDate -> !date.isBefore(period.start) && !date.isAfter(today) }
        val byTx = all.associateBy { it.txn.id }

        val payments = planned.payments.filter { it.currency == currency && !it.addedAt.toLocalDate().isAfter(today) }.mapNotNull { p ->
            val paid = planned.links.filterValues { it == p.id }.keys.mapNotNull { byTx[it]?.txn }
            val left = if (p.monthly) p.amountMinor - paid.filter { inPeriod(it.date) }.sumOf { it.amountMinor } else p.amountMinor - paid.sumOf { it.amountMinor }
            SetAside(p.name, left).takeIf { left > 0 }
        }

        val plannedKeys = all.filter { it.txn.id in planned.links }.mapNotNull { it.matchKey }.toSet()
        val bills = recurring.filter { it.matchKey !in plannedKeys }.mapNotNull { r ->
            var due = r.nextDate
            var times = 0
            while (due.isBefore(period.payday)) {
                if (!due.isBefore(today)) times++
                due = due.plusDays(r.cadence.days.toLong())
            }
            SetAside(r.name, r.typicalMinor * times).takeIf { times > 0 }
        }.sortedByDescending { it.amountMinor }

        val saved = Analytics.savedBetween(all, period.start, today, currency)
        val savedBefore = Analytics.savedBetween(all, period.start.minusMonths(1), period.start.minusDays(1), currency)
        val ahead = (savedBefore - monthlySaveMinor).coerceAtLeast(0)

        return SafeToSpend(
            availableMinor = availableMinor,
            payday = period.payday,
            paydayFromSalary = salary != null || setByYou,
            daysLeft = ChronoUnit.DAYS.between(today, period.payday).toInt().coerceAtLeast(1),
            payments = payments,
            bills = bills,
            savingMinor = (monthlySaveMinor - saved - ahead).coerceAtLeast(0),
            paydaySetByYou = setByYou,
        )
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

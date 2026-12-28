package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Money that has to last some days, today included: what there was of it before anything was spent today. */
data class DaysMoney(
    /** Below zero when there isn't enough. */
    val minor: Long,
    val days: Int,
) {
    /** A day's share, rounded down to 100; 0 when there is nothing to share out. */
    val perDayMinor: Long get() = if (minor <= 0) 0 else minor / days / ROUND * ROUND

    private companion object {
        const val ROUND = 100L
    }
}

/**
 * What is left to spend today: the one figure every page goes by.
 *
 * A day may cost its share of the money on MoMo and I&M until payday ([byMoney]), or its share of the monthly budget
 * until the month ends ([byBudget]), whichever leaves less. Payments to make and regular ones, such as rent, come on top
 * of that: they are set aside before the days share the rest, so on the day you pay them they take nothing from it.
 */
data class LeftToday(
    val byMoney: DaysMoney?,
    val byBudget: DaysMoney?,
    /** What today cost so far, as Activity adds it up. */
    val spentMinor: Long,
    /** Of [spentMinor], what went to payments to make and to regular ones. */
    val billsMinor: Long,
    /** Where the money until payday comes from; null while no balance is known. */
    val safe: SafeToSpend?,
    /** The budget for the whole month; null without one. */
    val budget: BudgetStatus?,
    /** Regular payments that the budget still has to cover before the month ends. */
    val billsInBudgetMinor: Long,
    /** What a day may cost from tomorrow on, if nothing more is spent today. Null when the next salary comes tomorrow. */
    val fromTomorrowMinor: Long?,
) {
    /** Whether the budget is what leaves less. */
    val goesByBudget: Boolean = byBudget != null && (byMoney == null || byBudget.perDayMinor < byMoney.perDayMinor)

    /** The share of this one day. */
    val shareMinor: Long = (if (goesByBudget) byBudget else byMoney)?.perDayMinor ?: 0

    /** What today took of its share: all that it cost but the bills. */
    val takenMinor: Long = spentMinor - billsMinor

    /** Below zero once today took more than its share. */
    val leftMinor: Long = shareMinor - takenMinor

    /** How much of the day's share is still there, from 1 down to 0. */
    val part: Float = if (shareMinor <= 0) 0f else (leftMinor.toFloat() / shareMinor).coerceIn(0f, 1f)

    /** How much more must come out before payday than there is. */
    val shortMinor: Long get() = safe?.shortMinor ?: 0

    companion object {
        /** The accounts that the money until payday is on. The overdraft pays for MoMo, and comes off it. */
        private val PAID_FROM = setOf(Wallet.MOMO, Wallet.MOMO_ADVANCE, Wallet.IM_BANK)

        /**
         * Null when there is neither a balance ([safe]) nor a [budget] for the month to go by. [all] has Binance in RWF,
         * see [UsdtRates.inRwf], and [regular] is what [RecurringDetector] finds in it.
         */
        fun of(
            all: List<Categorized>,
            planned: PlannedBook,
            regular: List<RecurringPayment>,
            safe: SafeToSpend?,
            budget: BudgetStatus?,
            today: LocalDate,
            currency: String = "RWF",
        ): LeftToday? {
            if (safe == null && budget == null) return null
            val todays = all.filter { it.txn.currency == currency && it.txn.date == today }
            val due = regularToday(all, todays, today, currency)
            var spent = 0L
            var bills = 0L
            var fromAccounts = 0L
            for (c in todays) {
                val cost = Analytics.wentOut(c)
                val bill = if (c.txn.id in planned.links) cost else minOf(due[c.matchKey] ?: 0, (cost - c.txn.feeMinor).coerceAtLeast(0))
                due.computeIfPresent(c.matchKey.orEmpty()) { _, left -> (left - bill).coerceAtLeast(0) }
                spent += cost
                bills += bill
                if (c.txn.wallet in PAID_FROM) fromAccounts += cost - bill
            }
            // A refund can bring back more than the day cost.
            val total = spent.coerceAtLeast(0)
            val ofTheDay = (spent - bills).coerceAtLeast(0)

            val nextMonth = today.withDayOfMonth(1).plusMonths(1)
            val plannedKeys = if (planned.links.isEmpty()) emptySet() else all.filter { it.txn.id in planned.links }.mapNotNull { it.matchKey }.toSet()
            val billsInBudget = regular.filter { it.matchKey !in plannedKeys }.sumOf { it.typicalMinor * it.timesDue(today, nextMonth) }
            val tomorrow = listOfNotNull(
                safe?.let { DaysMoney(it.safeMinor, it.daysLeft - 1) },
                budget?.let { DaysMoney(it.leftMinor - billsInBudget, it.daysLeft) },
            ).filter { it.days > 0 }
            return LeftToday(
                byMoney = safe?.let { DaysMoney(it.safeMinor + fromAccounts.coerceAtLeast(0), it.daysLeft) },
                byBudget = budget?.let { DaysMoney(it.leftMinor + ofTheDay - billsInBudget, it.daysLeft + 1) },
                spentMinor = total,
                billsMinor = total - ofTheDay,
                safe = safe,
                budget = budget,
                billsInBudgetMinor = billsInBudget,
                fromTomorrowMinor = tomorrow.minOfOrNull { it.perDayMinor }.takeUnless { safe?.daysLeft == 1 },
            )
        }

        /**
         * The usual amount of each regular payment that came today, by its key: on time, late, or not much too early. One
         * more to the same payee soon after the last isn't it.
         */
        private fun regularToday(all: List<Categorized>, todays: List<Categorized>, today: LocalDate, currency: String): MutableMap<String, Long> {
            val paid = todays.filter { it.txn.direction == Direction.DEBIT }.mapNotNull { it.matchKey }.toSet()
            return RecurringDetector.detect(all.filter { it.matchKey in paid && it.txn.date.isBefore(today) }, today, currency)
                .filter { it.lastDate.until(today, ChronoUnit.DAYS) >= it.cadence.days * EARLIEST }
                .associateTo(HashMap()) { it.matchKey to it.typicalMinor }
        }

        /** How much of the time between two regular payments has to have passed. */
        private const val EARLIEST = 0.65
    }
}

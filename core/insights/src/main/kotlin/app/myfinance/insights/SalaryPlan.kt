package app.myfinance.insights

import app.myfinance.parser.Direction
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max
import kotlin.math.min

/** Spending that is hard to do without, and spending you choose. A plan trims the second first. */
enum class PlanGroup { ESSENTIAL, FLEXIBLE }

/** One category in a salary plan: what it usually takes in a month, and what the plan gives it. */
data class PlanLine(val category: Category, val group: PlanGroup, val usualMinor: Long, val planMinor: Long)

/** How your usual spending sits with what your salary leaves after saving. */
enum class PlanFit {
    /** It fits as it is. */
    FITS,

    /** It fits once flexible spending is trimmed, by at most half. */
    TRIMMED,

    /** Even with flexible spending halved, essentials have to come down too. */
    TIGHT,

    /** No full month of spending to go on yet: only the total is planned. */
    NO_HISTORY,

    /** Payments to make and saving come to more than the salary: nothing is left to spend. */
    SHORT,
}

data class SalaryPlan(
    val salaryMinor: Long,
    val savePercent: Int,
    /** Put aside first, every month. */
    val saveMinor: Long,
    /** The salary less what is saved and the payments to make: the most the month's spending should come to. */
    val spendMinor: Long,
    /** What you usually spend in a month, every category together. */
    val usualMinor: Long,
    /** Essentials first, then flexible spending, largest first. */
    val lines: List<PlanLine>,
    val fit: PlanFit,
    /** How many full months the usual figures come from. */
    val monthsOfHistory: Int,
    /** Payments to make this month (school fees, a loan), set aside before spending. */
    val paymentsMinor: Long = 0,
) {
    val essentialMinor: Long get() = lines.filter { it.group == PlanGroup.ESSENTIAL }.sumOf { it.planMinor }
    val flexibleMinor: Long get() = lines.filter { it.group == PlanGroup.FLEXIBLE }.sumOf { it.planMinor }
    val plannedMinor: Long get() = lines.sumOf { it.planMinor }

    /** Spending money no line takes: small categories and the unexpected. Never negative. */
    val leftOverMinor: Long get() = (spendMinor - plannedMinor).coerceAtLeast(0)

    /** About what a day can take, over a 30-day month. */
    val perDayMinor: Long get() = spendMinor / 30

    /** How far usual spending is above what the plan allows; 0 when it fits. */
    val overMinor: Long get() = (usualMinor - spendMinor).coerceAtLeast(0)

    /** How far payments to make and saving go past the salary; 0 unless the plan is [PlanFit.SHORT]. */
    val shortMinor: Long get() = (saveMinor + paymentsMinor - salaryMinor).coerceAtLeast(0)
}

/** Your salary in the alerts the app has read. */
data class FoundSalary(
    /** What usually arrives in a month (the middle of the last three months with a salary). */
    val monthlyMinor: Long,
    val lastMinor: Long,
    val lastDate: LocalDate,
    /** Who pays it, as the alert names them. */
    val payer: String?,
)

/**
 * Turns a salary into a month's plan: save a share first, then give each category what it usually
 * takes. When that is more than the salary leaves, flexible spending is trimmed first (by at most
 * half), then essentials, and the plan says so.
 */
object SalaryPlanner {
    const val DEFAULT_SAVE_PERCENT = 20
    const val MAX_SAVE_PERCENT = 50
    private const val MONTHS = 3

    /** Categories smaller than this get no line of their own: the left-over covers them. */
    private const val MIN_LINE_MINOR = 2_000L

    private val ESSENTIALS = setOf(
        Categories.HOME_RENT, Categories.GROCERIES, Categories.TRANSPORT, Categories.UTILITIES,
        Categories.AIRTIME_DATA, Categories.HEALTH, Categories.EDUCATION, Categories.INSURANCE,
        Categories.TAXES_GOV, Categories.FEES,
    )

    fun group(category: Category): PlanGroup = if (category in ESSENTIALS) PlanGroup.ESSENTIAL else PlanGroup.FLEXIBLE

    /**
     * The plan for one month. [paymentsMinor] (school fees, a loan) comes off the salary with the
     * saving; what is left is shared between the categories.
     */
    fun plan(salaryMinor: Long, savePercent: Int, usual: Map<Category, Long>, monthsOfHistory: Int, paymentsMinor: Long = 0): SalaryPlan {
        val salary = salaryMinor.coerceAtLeast(0)
        val percent = savePercent.coerceIn(0, MAX_SAVE_PERCENT)
        val save = roundSave(salary * percent / 100)
        val payments = paymentsMinor.coerceAtLeast(0)
        val spend = (salary - save - payments).coerceAtLeast(0)
        val spending = usual.filter { (category, amount) -> category.type == CategoryType.SPENDING && amount > 0 }
        val usualTotal = spending.values.sum()
        val big = spending.filter { it.value >= MIN_LINE_MINOR }
        if (save + payments >= salary && payments > 0) {
            return SalaryPlan(salary, percent, save, spend, usualTotal, emptyList(), PlanFit.SHORT, monthsOfHistory, payments)
        }
        if (monthsOfHistory == 0 || big.isEmpty()) {
            return SalaryPlan(salary, percent, save, spend, usualTotal, emptyList(), PlanFit.NO_HISTORY, monthsOfHistory, payments)
        }

        val essential = big.filterKeys { group(it) == PlanGroup.ESSENTIAL }.values.sum()
        val flexible = big.filterKeys { group(it) == PlanGroup.FLEXIBLE }.values.sum()
        // What each group keeps, as kept / usual, in whole numbers so no rounding error creeps in.
        val fit: PlanFit
        var essentialKept = essential
        var flexibleKept = flexible
        if (usualTotal <= spend) {
            fit = PlanFit.FITS
        } else {
            val cut = usualTotal - spend
            val fromFlexible = min(cut, flexible / 2)
            val fromEssential = cut - fromFlexible
            flexibleKept = flexible - fromFlexible
            essentialKept = max(0L, essential - fromEssential)
            fit = if (fromEssential > 0) PlanFit.TIGHT else PlanFit.TRIMMED
        }

        fun lines(round: (Long) -> Long) = big.map { (category, amount) ->
            val essentialLine = group(category) == PlanGroup.ESSENTIAL
            val kept = if (essentialLine) essentialKept else flexibleKept
            val of = if (essentialLine) essential else flexible
            PlanLine(category, group(category), amount, round(if (of > 0) amount * kept / of else amount))
        }
        // Round up to give some room when it fits, but never past what there is to spend.
        var planned = if (fit == PlanFit.FITS) lines(::roundUp) else lines(::roundDown)
        if (planned.sumOf { it.planMinor } > spend) planned = lines(::roundDown)
        return SalaryPlan(
            salaryMinor = salary,
            savePercent = percent,
            saveMinor = save,
            spendMinor = spend,
            usualMinor = usualTotal,
            lines = planned.sortedWith(compareBy<PlanLine> { it.group }.thenByDescending { it.planMinor }.thenBy { it.category.name }),
            fit = fit,
            monthsOfHistory = monthsOfHistory,
            paymentsMinor = payments,
        )
    }

    /**
     * What each category usually takes in a month: the average of the last three full months. A first
     * month that started after its 5th day is left out when there are others, since it isn't a full
     * month of spending. Returns the averages and how many months they come from.
     */
    fun usualSpending(all: List<Categorized>, today: LocalDate, currency: String = "RWF"): Pair<Map<Category, Long>, Int> {
        val mine = all.filter { it.txn.currency == currency }
        val first = mine.minOfOrNull { it.txn.date } ?: return emptyMap<Category, Long>() to 0
        val firstMonth = YearMonth.from(first)
        val thisMonth = YearMonth.from(today)
        var months = (1..MONTHS).map { thisMonth.minusMonths(it.toLong()) }.filter { !it.isBefore(firstMonth) }
        if (first.dayOfMonth > 5 && months.size > 1) months = months - firstMonth
        if (months.isEmpty()) return emptyMap<Category, Long>() to 0
        val totals = HashMap<Category, Long>()
        for (month in months) {
            for (line in Analytics.month(mine, month, currency, today).categories) {
                totals[line.category] = (totals[line.category] ?: 0L) + line.amountMinor
            }
        }
        return totals.mapValues { it.value / months.size } to months.size
    }

    /** Your salary from the alerts: credits filed as Salary in the last four months. */
    fun findSalary(all: List<Categorized>, today: LocalDate, currency: String = "RWF"): FoundSalary? {
        val since = today.minusMonths(4)
        val salaries = all.filter {
            it.category == Categories.SALARY && it.txn.direction == Direction.CREDIT && it.txn.currency == currency &&
                it.txn.date.isAfter(since) && !it.txn.date.isAfter(today)
        }
        if (salaries.isEmpty()) return null
        val byMonth = salaries.groupBy { YearMonth.from(it.txn.date) }
            .toSortedMap(compareByDescending { it })
            .values.take(MONTHS)
            .map { list -> list.sumOf { it.txn.amountMinor } }
            .sorted()
        // The middle month; with two, the smaller, so a bonus doesn't set the plan.
        val monthly = byMonth[(byMonth.size - 1) / 2]
        val last = salaries.maxBy { it.txn.at }
        return FoundSalary(monthly, last.txn.amountMinor, last.txn.date, last.txn.counterparty?.takeIf { it.isNotBlank() })
    }

    private fun step(amount: Long): Long = when {
        amount < 10_000 -> 500
        amount < 100_000 -> 1_000
        else -> 5_000
    }

    /** Savings stay close to the share you chose: 20% of 865,000 is 173,000, not 170,000. */
    private fun roundSave(amount: Long): Long {
        if (amount <= 0) return 0
        val s = if (amount < 10_000) 500L else 1_000L
        return amount / s * s
    }

    internal fun roundUp(amount: Long): Long {
        if (amount <= 0) return 0
        val s = step(amount)
        return (amount + s - 1) / s * s
    }

    internal fun roundDown(amount: Long): Long {
        if (amount <= 0) return 0
        val s = step(amount)
        return amount / s * s
    }
}

package app.myfinance.insights

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What comes in and goes out in a usual month, in RWF: the average of the last full months. */
data class UsualFlow(
    /** The full months it comes from, oldest first. */
    val months: List<YearMonth>,
    val incomeMinor: Long,
    /** Everything spent, what was paid from Binance included. */
    val spentMinor: Long,
    /** Of [spentMinor], what was paid from Binance: USDT at your rate. */
    val binanceSpentMinor: Long,
    /** Of [spentMinor], what the app couldn't sort. */
    val unsortedMinor: Long,
    /** Moved into Savings & crypto, less what came back out: a part of what was kept, not on top of it. */
    val savedMinor: Long,
)

/** Savings some years from now, in today's money. */
data class SavingsPoint(
    /** Years from now; whole years, except the last one when the goal is reached partway through a year. */
    val years: Double,
    val savingsMinor: Long,
    /** Without the growth: what you have now and what you added. */
    val putInMinor: Long,
)

/** Where saving [percent] of what comes in leads. */
data class IndependenceEstimate(
    val percent: Int,
    /** Saved each month. */
    val savingMinor: Long,
    /** What that leaves to live on each month, and what the savings have to pay in the end. */
    val livingMinor: Long,
    val goalMinor: Long,
    val haveMinor: Long,
    /** Growth a year after inflation, in percent. */
    val growthPercent: Int,
    /** Years until the savings reach the goal: 0 when they already do, null when they never would. */
    val years: Double?,
) {
    /** True when the goal is within [Independence.MAX_YEARS]. */
    val reached: Boolean get() = years != null && years <= Independence.MAX_YEARS

    val path: List<SavingsPoint> by lazy { Independence.path(haveMinor, savingMinor, goalMinor, growthPercent) }
}

/** What the years are worked out from: what you keep in a usual month, and what you have now. */
data class IndependenceBasis(
    /** Null until there is a full month to go on. */
    val usual: UsualFlow?,
    /** The salary your plan uses; null until you make one. */
    val salaryMinor: Long?,
    /** The share your plan saves, in percent. */
    val planPercent: Int,
    /** Everything you have now, in RWF. */
    val haveMinor: Long,
) {
    /** What comes in each month. A salary that alerts missed still counts, so it is never less than your plan's. */
    val incomeMinor: Long = max(usual?.incomeMinor ?: 0L, salaryMinor ?: 0L)

    /** The income is your plan's salary, because the alerts show less than that. */
    val incomeFromPlan: Boolean get() = salaryMinor != null && salaryMinor > (usual?.incomeMinor ?: 0L)

    /** What comes in less what goes out; below 0 when more goes out. Null without both. */
    val keptMinor: Long? = usual?.takeIf { incomeMinor > 0 && it.spentMinor > 0 }?.let { incomeMinor - it.spentMinor }

    /** The share of what comes in that you keep; null when nothing is left to keep. */
    val keptPercent: Int? = keptMinor?.let { (it * 100.0 / incomeMinor).roundToInt() }?.takeIf { it >= 1 }

    /** The share to start from: what you keep now, else what your plan saves. */
    val startPercent: Int
        get() = keptPercent ?: planPercent.takeIf { salaryMinor != null && it > 0 } ?: SalaryPlanner.DEFAULT_SAVE_PERCENT

    /** The largest share worth asking about: whatever you keep, or [Independence.MAX_SHARE]. */
    val maxPercent: Int get() = max(Independence.MAX_SHARE, keptPercent ?: 0).coerceAtMost(99)

    /**
     * Where saving [percent] leads, with savings growing [growthPercent] a year after inflation. What you save
     * comes out of what you'd spend, so a larger share both fills the savings faster and lowers the goal. At the
     * share you keep now it uses the exact amounts, not the rounded share. Null when no income is known.
     */
    fun estimate(percent: Int, growthPercent: Int): IndependenceEstimate? {
        if (incomeMinor <= 0) return null
        val kept = keptMinor
        val saving = if (percent == keptPercent && kept != null) kept else incomeMinor * percent.coerceIn(0, 100) / 100
        val living = incomeMinor - saving
        val goal = Independence.goal(living)
        val have = haveMinor.coerceAtLeast(0)
        return IndependenceEstimate(percent, saving, living, goal, have, growthPercent, Independence.years(have, saving, goal, growthPercent))
    }
}

/**
 * How long until your savings could pay for your life, by the "4% rule": taking 4% of them out a year, and
 * raising that with prices, lasted at least 30 years in every stretch of US market history William Bengen
 * tested (1994). So the goal is 25 times what you spend in a year. Savings, saving and the goal are all in
 * today's money, which is why growth is counted after inflation. It is arithmetic on guesses, not a forecast.
 */
object Independence {
    /** The share of the savings that can be spent each year. */
    const val DRAW_PERCENT = 4

    /** Growth a year after inflation that calculators like this usually assume. */
    const val DEFAULT_GROWTH_PERCENT = 5
    const val MAX_GROWTH_PERCENT = 10

    const val MAX_SHARE = 80

    /** Beyond this, the exact number of years says nothing. */
    const val MAX_YEARS = 100

    /** The savings that could pay [monthlyMinor] every month: 25 times a year of it. */
    fun goal(monthlyMinor: Long): Long = monthlyMinor * 12 * 100 / DRAW_PERCENT

    /**
     * Years until savings of [haveMinor] reach [goalMinor], adding [monthlySavingMinor] a month. Growth is
     * counted once a year, on what was there at its start. From nothing it is the formula
     * n = ln(1 + r(1 − s) / (4% · s)) / ln(1 + r), for the share s saved and the growth r.
     * 0 when the savings are already there; null when they never would be.
     */
    fun years(haveMinor: Long, monthlySavingMinor: Long, goalMinor: Long, growthPercent: Int): Double? {
        if (haveMinor >= goalMinor) return 0.0
        val have = haveMinor.toDouble()
        val yearly = monthlySavingMinor * 12.0
        val growth = growthPercent / 100.0
        if (growth <= 0.0) return if (yearly > 0) (goalMinor - have) / yearly else null
        val grows = have * growth + yearly
        return if (grows > 0) ln((goalMinor * growth + yearly) / grows) / ln(1 + growth) else null
    }

    /**
     * The savings year by year from today until they reach the goal, the last point being the moment they do.
     * It stops after [MAX_YEARS] when they don't.
     */
    fun path(haveMinor: Long, monthlySavingMinor: Long, goalMinor: Long, growthPercent: Int): List<SavingsPoint> {
        val yearly = monthlySavingMinor * 12.0
        val growth = growthPercent / 100.0
        val years = years(haveMinor, monthlySavingMinor, goalMinor, growthPercent)
        val reached = years != null && years <= MAX_YEARS
        val end = if (reached) years!! else MAX_YEARS.toDouble()

        fun at(t: Double): SavingsPoint {
            val factor = (1 + growth).pow(t)
            val added = if (growth > 0) yearly * (factor - 1) / growth else yearly * t
            return SavingsPoint(t, (haveMinor * factor + added).roundToLong(), (haveMinor + yearly * t).roundToLong())
        }
        val whole = (0 until ceil(end).toInt()).map { at(it.toDouble()) }
        return whole + at(end).let { if (reached) it.copy(savingsMinor = max(goalMinor, haveMinor)) else it }
    }

    /**
     * What comes in and goes out in a usual month: the average of the last three full months, the same ones
     * the salary plan goes by. Money moved to your own accounts, to savings or to Binance is neither; what you
     * then pay from Binance is spending, at [rate]. Null until there is a full month.
     */
    fun usualFlow(all: List<Categorized>, today: LocalDate, rate: UsdtRate? = null): UsualFlow? {
        val rwf = all.filter { it.txn.currency == RWF }
        val first = rwf.minOfOrNull { it.txn.date } ?: return null
        val months = SalaryPlanner.usualMonths(first, today).sorted()
        if (months.isEmpty()) return null
        var income = 0L
        var spent = 0L
        var binance = 0L
        var unsorted = 0L
        var saved = 0L
        for (month in months) {
            val summary = Analytics.month(rwf, month, RWF, today)
            income += summary.incomeMinor
            spent += summary.spentMinor
            unsorted += summary.unsortedMinor
            saved += Analytics.savedIn(rwf, month, RWF)
            if (rate != null) {
                val usdt = Analytics.month(all, month, BinanceBook.CURRENCY, today)
                income += BinanceBook.toRwf(usdt.incomeMinor, rate)
                binance += BinanceBook.toRwf(usdt.spentMinor, rate)
            }
        }
        val count = months.size
        return UsualFlow(
            months = months,
            incomeMinor = income / count,
            spentMinor = (spent + binance) / count,
            binanceSpentMinor = binance / count,
            unsortedMinor = unsorted / count,
            savedMinor = saved / count,
        )
    }

    private const val RWF = "RWF"
}

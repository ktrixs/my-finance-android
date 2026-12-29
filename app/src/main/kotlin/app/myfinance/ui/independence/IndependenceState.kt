package app.myfinance.ui.independence

import app.myfinance.data.IndependenceInputs
import app.myfinance.data.Money
import app.myfinance.insights.Independence
import app.myfinance.insights.IndependenceBasis
import app.myfinance.insights.IndependenceEstimate
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** One line of "If you saved": a share of what comes in, and how long it takes. */
data class ShareYears(
    val percent: Int,
    val years: Double?,
    /** The share you keep now. */
    val isNow: Boolean,
)

data class IndependenceUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val inputs: IndependenceInputs? = null,
    /** At the share on the slider; null when no income is known. */
    val estimate: IndependenceEstimate? = null,
    /** At the share you keep now and the same growth; null when nothing is kept. */
    val now: IndependenceEstimate? = null,
    /** At a share a little larger than now, for the hint; null when nothing is kept. */
    val more: IndependenceEstimate? = null,
    val shares: List<ShareYears> = emptyList(),
) {
    /** The slider is at the share you keep now. */
    val atNow: Boolean get() = estimate != null && estimate.percent == now?.percent

    /** Payments to make leave less than this share for now. */
    val paymentsInTheWay: Boolean get() = estimate != null && inputs != null && inputs.paymentsMinor > estimate.livingMinor
}

object IndependenceStateBuilder {
    private val SHARES = listOf(10, 20, 30, 40, 50)

    /** How much larger a share the hint tries, in percent of what comes in. */
    private const val MORE = 5

    /** [percent] and [growthPercent] are what the sliders were moved to; null until they are. */
    fun build(inputs: IndependenceInputs, percent: Int?, growthPercent: Int?, today: LocalDate): IndependenceUiState {
        val basis = inputs.basis
        val growth = growthPercent ?: inputs.growthPercent
        val kept = basis.keptPercent
        return IndependenceUiState(
            loading = false,
            today = today,
            inputs = inputs,
            estimate = basis.estimate((percent ?: basis.startPercent).coerceIn(1, basis.maxPercent), growth),
            now = kept?.let { basis.estimate(it, growth) },
            more = kept?.let { it + MORE }?.takeIf { it <= basis.maxPercent }?.let { basis.estimate(it, growth) },
            shares = (SHARES + listOfNotNull(kept)).distinct().sorted().mapNotNull { share ->
                basis.estimate(share, growth)?.let { ShareYears(share, it.years, share == kept) }
            },
        )
    }
}

/** The words of "Live off your savings". Amounts go through [money], which hides them when asked. */
object IndependenceText {
    /** The years as shown: whole ones, because the growth is a guess anyway. */
    private fun whole(years: Double): Int = years.roundToInt()

    private fun tooLong(years: Double?) = years == null || years > Independence.MAX_YEARS

    /** "About 28 years", "Under a year", "More than 100 years", "You're there". */
    fun headline(years: Double?): String = when {
        years == null || tooLong(years) -> "More than ${Independence.MAX_YEARS} years"
        years <= 0.0 -> "You're there"
        years < 1.0 -> "Under a year"
        whole(years) == 1 -> "About a year"
        else -> "About ${whole(years)} years"
    }

    /** "28 years", for a list. */
    fun short(years: Double?): String = when {
        years == null || tooLong(years) -> "${Independence.MAX_YEARS}+ years"
        years <= 0.0 -> "Now"
        years < 1.0 -> "Under a year"
        whole(years) == 1 -> "1 year"
        else -> "${whole(years)} years"
    }

    /** The calendar year it is in [years] years. */
    fun yearIn(today: LocalDate, years: Double): Int = today.plusMonths((years * 12).toLong()).year

    /** What the headline is about: "If you keep saving 26%", "If you saved 40%". */
    fun label(percent: Int, basis: IndependenceBasis): String = when {
        percent == basis.keptPercent -> "If you keep saving $percent%"
        basis.keptPercent == null && basis.salaryMinor != null && percent == basis.planPercent -> "If you saved $percent%, as in your plan"
        else -> "If you saved $percent%"
    }

    /** What the headline means: when, what the savings would pay, and the growth that takes. */
    fun meaning(estimate: IndependenceEstimate, atNow: Boolean, today: LocalDate, money: (Long) -> String): String {
        val living = "the ${money(Money.rough(estimate.livingMinor, CURRENCY))} a month " + if (atNow) "you live on now" else "you'd live on"
        val years = estimate.years
        return when {
            years == null || tooLong(years) -> "It would take more than a lifetime to save enough to pay $living."
            years <= 0.0 -> "Your savings could already pay $living."
            else ->
                "Around ${yearIn(today, years)} your savings could pay $living, " +
                    if (estimate.growthPercent > 0) "if they grow ${estimate.growthPercent}% a year after inflation." else "even if they don't grow at all."
        }
    }

    /** How much sooner (below 0) or later than at the share you keep now, in shown years; null when it can't be said. */
    fun yearsLater(estimate: IndependenceEstimate, now: IndependenceEstimate?): Int? {
        val there = estimate.years ?: return null
        val nowThere = now?.years ?: return null
        if (tooLong(there) || tooLong(nowThere)) return null
        return whole(there) - whole(nowThere)
    }

    /** "9 years sooner than now", "4 years later than now". */
    fun versusNow(estimate: IndependenceEstimate, now: IndependenceEstimate): String {
        val later = yearsLater(estimate, now)
        return when {
            later == null && tooLong(now.years) && !tooLong(estimate.years) -> "Now it's more than ${Independence.MAX_YEARS} years"
            later == null || later == 0 -> "About the same as now"
            later < 0 -> "${count(-later)} sooner than now"
            else -> "${count(later)} later than now"
        }
    }

    /** At the share you keep now, what saving a little more would do: "Saving 29% instead: 3 years sooner". */
    fun savingMore(more: IndependenceEstimate?, now: IndependenceEstimate): String {
        val sooner = more?.let { yearsLater(it, now) }?.let { -it } ?: 0
        return if (more != null && sooner > 0) "Saving ${more.percent}% instead: ${count(sooner)} sooner" else "What you keep now"
    }

    /** Why it doesn't start from what you keep now, and what it starts from instead; null when it does. */
    fun notKeeping(basis: IndependenceBasis): String? {
        val kept = basis.keptMinor
        val why = when {
            basis.keptPercent != null -> return null
            kept == null -> "There isn't a full month of money in and out to go on yet"
            kept < 0 -> "In an average month more goes out than comes in"
            else -> "In an average month almost everything that comes in goes out again"
        }
        val start = basis.startPercent
        return "$why, so this starts from " + if (basis.salaryMinor != null && start == basis.planPercent) "your plan's $start%." else "$start%, a common goal."
    }

    /** "September to November", or "November" when it is one month. */
    fun months(months: List<YearMonth>): String {
        if (months.isEmpty()) return ""
        val name = { m: YearMonth -> m.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) }
        return if (months.size == 1) name(months.first()) else "${name(months.first())} to ${name(months.last())}"
    }

    /** What your payments to make do to this; null without any. */
    fun payments(inputs: IndependenceInputs, money: (Long) -> String): String? {
        if (inputs.payments.isEmpty()) return null
        val names = inputs.payments.joinToString(", ") { it.name }
        val all = money(inputs.paymentsMinor)
        val seen = inputs.paymentsSeenMinor
        return when {
            inputs.basis.usual == null -> null
            seen * 10 >= inputs.paymentsMinor * 9 ->
                "What goes out includes your payments to make ($names, $all a month) as if they went on for good. " +
                    "When one ends, saving that money gets you there sooner."
            seen > 0 ->
                "Your payments to make ($names) come to $all a month, and these months show only ${money(Money.rough(seen, CURRENCY))} of that. " +
                    "Once you pay them all, less is left than this."
            else -> "Your payments to make ($names, $all a month) don't show in these months yet. Once you pay them, less is left than this."
        }
    }

    /** How much of the goal you have: "0.9%", "12%". */
    fun progress(haveMinor: Long, goalMinor: Long): String {
        if (goalMinor <= 0 || haveMinor <= 0) return "0%"
        val percent = haveMinor * 100.0 / goalMinor
        return when {
            percent < 0.1 -> "under 0.1%"
            percent < 10 -> "%.1f".format(Locale.US, percent).removeSuffix(".0") + "%"
            else -> "${percent.toInt()}%"
        }
    }

    private fun count(years: Int) = if (years == 1) "1 year" else "$years years"

    private const val CURRENCY = "RWF"
}

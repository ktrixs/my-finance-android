package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

data class CategoryTotal(
    val category: Category,
    val amountMinor: Long,
    val count: Int,
    /** Its share of the month's total. The shares of a month add up to 100. */
    val percent: Int,
    val previousMinor: Long,
)

/** A payee (shop, biller or person) and what went to it. */
data class PlaceTotal(
    val name: String,
    val matchKey: String?,
    val category: Category,
    /** What it cost you, less what came back: below 0 when a betting company gave back more than it got. */
    val amountMinor: Long,
    /** How many times you paid it. A payment that came back whole is none. */
    val count: Int,
    /** What came back, already taken off [amountMinor]. */
    val backMinor: Long = 0,
    /** Its MoMoPay code, when another in the same list has the same name. */
    val code: String? = null,
)

data class FeeLine(val label: String, val amountMinor: Long)

data class MonthFlow(val month: YearMonth, val incomeMinor: Long, val spentMinor: Long) {
    val netMinor: Long get() = incomeMinor - spentMinor
}

/** What a category costs more in a month than in the one before by the same day, or less. */
data class CategoryChange(val category: Category, val nowMinor: Long, val beforeMinor: Long) {
    val minor: Long get() = nowMinor - beforeMinor
}

data class MonthSummary(
    val month: YearMonth,
    val currency: String,
    val isCurrent: Boolean,
    /** Days counted so far: today's day for this month, every day for a past one. */
    val daysElapsed: Int,
    /** Spending, fees included, what came back taken off. */
    val spentMinor: Long,
    val incomeMinor: Long,
    /** Spending categories, largest first; fees are their own row. */
    val categories: List<CategoryTotal>,
    val incomeCategories: List<CategoryTotal>,
    /** Spending per day, index 0 being the 1st. They add up to [spentMinor], so a day that betting gave something back can be below 0. */
    val dailySpent: List<Long>,
    val previousDailySpent: List<Long>,
    val places: List<PlaceTotal>,
    val fees: List<FeeLine>,
    val feesMinor: Long,
    /** The previous month's spending up to the same day (all of it, for a past month). */
    val previousSpentSameDayMinor: Long,
    val previousSpentMinor: Long,
    val previousIncomeMinor: Long,
    /** Spending the app couldn't sort, and how many payees it went to. */
    val unsortedMinor: Long,
    val unsortedPayees: Int,
    val overdraftUses: Int,
    /** What the overdraft cost: the fee for each use, and interest. */
    val overdraftFeesMinor: Long,
    val transactionCount: Int,
    /** Of [spentMinor], what was paid from Binance. */
    val fromBinanceMinor: Long = 0,
    /** Why it is more or less than [previousSpentSameDayMinor]: every category's part in the difference, the largest first. */
    val changes: List<CategoryChange> = emptyList(),
    /** What went out per day, as the lists of payments add it up. */
    val dailyOut: List<Long> = dailySpent,
) {
    val netMinor: Long get() = incomeMinor - spentMinor

    /** What betting gave back of what was put in this month: it is in [dailyOut], and taken off [spentMinor]. */
    val betBackMinor: Long get() = dailyOut.sum() - spentMinor
    val daysInMonth: Int get() = month.lengthOfMonth()
}

/** Money in and out per category, payee and day. Transfers between your own accounts count as neither. */
object Analytics {
    /** What one transaction adds to spending and income. Fees always count as spending. */
    internal data class Effect(val spent: Long, val income: Long, val fee: Long)

    /** What [c] adds to spending, its fee included; below 0 only when betting gave something back. */
    fun spent(c: Categorized): Long = effect(c).let { it.spent + it.fee }

    /**
     * What [c] adds to what a list says went out: what it cost and any fee. What betting gave back counts as money in
     * there, so that the sums over a list agree with its rows; only a month's figures take it off what was put in.
     */
    fun wentOut(c: Categorized): Long = when {
        c.category != Categories.BETTING -> spent(c)
        c.txn.direction == Direction.DEBIT -> c.txn.amountMinor + c.txn.feeMinor
        else -> c.txn.feeMinor
    }

    /** What [c] adds to what a list says came in, all of what betting gave back included. */
    fun cameIn(c: Categorized): Long = when {
        c.category != Categories.BETTING -> earned(c)
        c.txn.direction == Direction.CREDIT -> c.txn.amountMinor
        else -> 0
    }

    /** What [c] adds to income. */
    fun earned(c: Categorized): Long = effect(c).income

    /**
     * Whether what a list writes at [c] is in the sums over it. Your own money moving, savings and loans aren't, nor a
     * payment that came back whole, nor what came back: that is taken off the payment. Its fee is, whatever it is.
     */
    fun counts(c: Categorized): Boolean = (c.category.type == CategoryType.SPENDING || c.category.type == CategoryType.INCOME) && c.countsMinor > 0

    internal fun effect(c: Categorized): Effect {
        val t = c.txn
        val debit = t.direction == Direction.DEBIT
        return when {
            c.category == Categories.BETTING -> Effect(spent = (if (debit) t.amountMinor else -t.amountMinor) + c.wonMinor, income = c.wonMinor, fee = t.feeMinor)
            c.category.type == CategoryType.SPENDING && debit -> Effect(spent = c.countsMinor, income = 0, fee = t.feeMinor)
            // What came back is taken off what was paid; only what there is no payment for came in.
            c.category.type == CategoryType.SPENDING -> Effect(spent = 0, income = c.countsMinor, fee = t.feeMinor)
            c.category.type == CategoryType.INCOME -> Effect(spent = 0, income = if (debit) -t.amountMinor else c.countsMinor, fee = t.feeMinor)
            else -> Effect(spent = 0, income = 0, fee = t.feeMinor)
        }
    }

    /** Currencies with any transaction, RWF first. */
    fun currencies(all: List<Categorized>): List<String> =
        all.map { it.txn.currency }.distinct().sortedWith(compareBy({ it != "RWF" }, { it }))

    /** Each category's amount and count, largest first, with its share and what it was the month before. */
    private fun totals(byCategory: Map<Category, Pair<Long, Int>>, previous: Map<Category, Long>): List<CategoryTotal> {
        val listed = byCategory.entries.filter { it.value.first != 0L }.sortedByDescending { it.value.first }
        val percents = wholePercents(listed.map { it.value.first })
        return listed.mapIndexed { i, (category, total) ->
            CategoryTotal(category, total.first, total.second, percents[i], previousMinor = previous[category] ?: 0L)
        }
    }

    /** [people] puts together what went to one person under more than one spelling of their name. */
    fun month(all: List<Categorized>, month: YearMonth, currency: String, today: LocalDate, people: SamePeople = SamePeople.NONE): MonthSummary {
        val mine = all.filter { it.txn.currency == currency }
        val current = mine.filter { it.txn.isIn(month) }
        val previousMonth = month.minusMonths(1)
        val previous = mine.filter { it.txn.isIn(previousMonth) }
        val thisMonth = YearMonth.from(today)
        val isCurrent = month == thisMonth
        val daysElapsed = when {
            isCurrent -> today.dayOfMonth
            month.isAfter(thisMonth) -> 0
            else -> month.lengthOfMonth()
        }

        val byCategory = spendingByCategory(current)
        val previousByCategory = spendingByCategory(previous)
        val spent = byCategory.values.sumOf { it.first }
        val categories = totals(byCategory, previousByCategory.mapValues { it.value.first })

        val incomeByCategory = incomeByCategory(current)
        val income = incomeByCategory.values.sumOf { it.first }
        val incomeCategories = totals(incomeByCategory, incomeByCategory(previous).mapValues { it.value.first })

        val daily = daily(current, month, ::spent)
        val previousDaily = daily(previous, previousMonth, ::spent)
        val sameDay = if (isCurrent) previousDaily.take(minOf(today.dayOfMonth, previousDaily.size)).sum() else previousDaily.sum()
        val byThen = if (isCurrent) spendingByCategory(previous.filter { it.txn.date.dayOfMonth <= today.dayOfMonth }) else previousByCategory

        val fees = feeLines(current)
        val unsorted = current.filter { it.source == CategorySource.UNSORTED && it.txn.direction == Direction.DEBIT && it.countsMinor > 0 }
        val overdraftUses = current.count { it.txn.template == Template.MOMO_ADVANCE_USED }
        val overdraftFees = current.filter { it.txn.wallet == Wallet.MOMO_ADVANCE }.sumOf { it.txn.feeMinor }

        return MonthSummary(
            month = month,
            currency = currency,
            isCurrent = isCurrent,
            daysElapsed = daysElapsed,
            spentMinor = spent,
            incomeMinor = income,
            categories = categories,
            incomeCategories = incomeCategories,
            dailySpent = daily,
            previousDailySpent = previousDaily,
            // Not a betting company that gave back all it got, or more: nothing was spent there.
            places = places(current, people).filter { it.amountMinor > 0 },
            fees = fees,
            feesMinor = fees.sumOf { it.amountMinor },
            previousSpentSameDayMinor = sameDay,
            previousSpentMinor = previousByCategory.values.sumOf { it.first },
            previousIncomeMinor = previous.sumOf { effect(it).income },
            unsortedMinor = unsorted.sumOf { it.countsMinor },
            unsortedPayees = unsorted.map { it.matchKey ?: "#${it.txn.id}" }.distinct().size,
            overdraftUses = overdraftUses,
            overdraftFeesMinor = overdraftFees,
            transactionCount = current.size,
            fromBinanceMinor = current.filter { it.txn.wallet == Wallet.BINANCE }.sumOf(::spent),
            changes = changes(byCategory, byThen),
            dailyOut = daily(current, month, ::wentOut),
        )
    }

    private fun changes(now: Map<Category, Pair<Long, Int>>, before: Map<Category, Pair<Long, Int>>): List<CategoryChange> =
        (now.keys + before.keys)
            .map { CategoryChange(it, now[it]?.first ?: 0, before[it]?.first ?: 0) }
            .filter { it.minor != 0L }
            .sortedByDescending { abs(it.minor) }

    /** Spending per category (fees folded into "Fees & charges") with how many transactions made it. */
    private fun spendingByCategory(list: List<Categorized>): Map<Category, Pair<Long, Int>> {
        val totals = LinkedHashMap<Category, Pair<Long, Int>>()
        fun add(category: Category, amount: Long) {
            val (sum, count) = totals[category] ?: (0L to 0)
            totals[category] = (sum + amount) to (count + 1)
        }
        for (c in list) {
            val e = effect(c)
            if (c.category.type == CategoryType.SPENDING) add(c.category, e.spent)
            if (e.fee != 0L) add(Categories.FEES, e.fee)
        }
        return totals
    }

    /**
     * Income per category with how many transactions made it. What was won at betting is under Betting, and money back
     * that the app knows no payment for under what you filed it.
     */
    private fun incomeByCategory(list: List<Categorized>): Map<Category, Pair<Long, Int>> =
        list.filter { if (it.category.type == CategoryType.INCOME) it.backMinor < it.txn.amountMinor else earned(it) != 0L }
            .groupBy { it.category }
            // A bet that took from the winnings isn't one more time money came in.
            .mapValues { (_, group) -> group.sumOf(::earned) to group.count { it.wonMinor >= 0 } }

    private fun daily(list: List<Categorized>, month: YearMonth, what: (Categorized) -> Long): List<Long> {
        val days = LongArray(month.lengthOfMonth())
        for (c in list) days[c.txn.date.dayOfMonth - 1] += what(c)
        return days.toList()
    }

    /** Payees money was spent at, largest first. Cash-outs and fees are left out: they are not places. */
    fun places(list: List<Categorized>, people: SamePeople = SamePeople.NONE): List<PlaceTotal> = list
        .filter {
            it.category.type == CategoryType.SPENDING && (it.txn.direction == Direction.DEBIT || it.category == Categories.BETTING) &&
                it.matchKey != null && it.category != Categories.FEES && it.txn.template != Template.MOMO_CASH_OUT
        }
        .groupBy { people.of(it.matchKey!!) }
        .map { (key, group) ->
            val (paid, payouts) = group.partition { it.txn.direction == Direction.DEBIT }
            val backMinor = payouts.sumOf { it.txn.amountMinor } + paid.sumOf { it.backMinor }
            PlaceTotal(
                name = Names.payee((group.lastOrNull { it.matchKey == key } ?: group.last()).txn),
                matchKey = key,
                category = group.groupingBy { it.category }.eachCount().maxByOrNull { it.value }!!.key,
                amountMinor = paid.sumOf { it.txn.amountMinor } - backMinor,
                count = paid.count { it.countsMinor > 0 },
                backMinor = backMinor,
            )
        }
        .sortedWith(compareByDescending<PlaceTotal> { it.amountMinor }.thenByDescending { it.count })
        .let { places ->
            val codes = ShopNames.codesOfNamesakes(places.associate { it.matchKey!! to it.name })
            if (codes.isEmpty()) places else places.map { it.copy(code = codes[it.matchKey]) }
        }

    private fun feeLines(list: List<Categorized>): List<FeeLine> {
        val lines = LinkedHashMap<String, Long>()
        fun add(label: String, amount: Long) {
            if (amount != 0L) lines[label] = (lines[label] ?: 0L) + amount
        }
        for (c in list) {
            val t = c.txn
            add(feeLabel(t), t.feeMinor)
            if (c.category == Categories.FEES) add(if (t.wallet == Wallet.IM_BANK) "Bank charges" else "Other fees", effect(c).spent)
        }
        return lines.map { FeeLine(it.key, it.value) }.filter { it.amountMinor > 0 }.sortedByDescending { it.amountMinor }
    }

    private fun feeLabel(t: Txn): String = when {
        t.template == Template.MOMO_P2P_SENT || t.template == Template.MOMO_BANK_TRANSFER -> "Sending money"
        t.template == Template.MOMO_CASH_OUT -> "Cash-outs"
        t.template == Template.MOMO_ADVANCE_USED -> "Overdraft access"
        t.template == Template.MOMO_ADVANCE_REPAID -> "Overdraft interest"
        t.template == Template.MOMO_MERCHANT_PAYMENT || t.template == Template.MOMO_BILL_PAYMENT ||
            t.template == Template.MOMO_REQUEST_TO_PAY -> "Payments"
        t.wallet == Wallet.BINANCE -> "Fees on Binance"
        t.wallet == Wallet.IM_BANK || t.source == SourceChannel.EMAIL -> "Bank charges"
        else -> "Other fees"
    }

    /** Income and spending for each of the [count] months ending with [end]. */
    fun cashFlow(all: List<Categorized>, end: YearMonth, count: Int, currency: String): List<MonthFlow> {
        val mine = all.filter { it.txn.currency == currency }
        val byMonth = mine.groupBy { YearMonth.from(it.txn.date) }
        return (count - 1 downTo 0).map { back ->
            val month = end.minusMonths(back.toLong())
            val list = byMonth[month].orEmpty()
            val effects = list.map(::effect)
            MonthFlow(month, effects.sumOf { it.income }, effects.sumOf { it.spent + it.fee })
        }
    }

    /** What was saved in [month]; see [savedBetween]. */
    fun savedIn(all: List<Categorized>, month: YearMonth, currency: String): Long =
        savedBetween(all, month.atDay(1), month.atEndOfMonth(), currency)

    /**
     * What was saved from [from] to [to], both included: what went into Savings & crypto, less what came back out of
     * it and what was spent from Binance; never below 0. Income that lands on Binance is saved as well. What moves
     * between Binance and other wallets of yours was saved before and still is.
     */
    fun savedBetween(all: List<Categorized>, from: LocalDate, to: LocalDate, currency: String): Long =
        netSaved(all, from, to, currency).coerceAtLeast(0)

    /** As [savedBetween], but below 0 when more came out of the savings than went in. */
    internal fun netSaved(all: List<Categorized>, from: LocalDate, to: LocalDate, currency: String): Long = all
        .filter { it.txn.currency == currency && !it.txn.date.isBefore(from) && !it.txn.date.isAfter(to) }
        .sumOf(::saved)

    private fun saved(c: Categorized): Long = when {
        c.txn.wallet == Wallet.BINANCE -> effect(c).let { it.income - it.spent - it.fee }
        c.category != Categories.SAVINGS -> 0
        c.txn.direction == Direction.DEBIT -> c.txn.amountMinor
        else -> -c.txn.amountMinor
    }

    /** What [category] came to in [month], of what is spent or of what comes in. */
    fun total(all: List<Categorized>, category: Category, month: YearMonth, currency: String): Long {
        val list = all.filter { it.txn.currency == currency && it.txn.isIn(month) }
        return ((if (category.type == CategoryType.SPENDING) spendingByCategory(list) else incomeByCategory(list))[category]?.first) ?: 0L
    }

    /** One category's spending for each of the [count] months ending with [end]. */
    fun categoryByMonth(
        all: List<Categorized>,
        categoryKey: String,
        end: YearMonth,
        count: Int,
        currency: String,
    ): List<Pair<YearMonth, Long>> {
        val mine = all.filter { it.txn.currency == currency }
        return (count - 1 downTo 0).map { back ->
            val month = end.minusMonths(back.toLong())
            val list = mine.filter { it.txn.isIn(month) }
            month to (spendingByCategory(list)[Categories.byKey(categoryKey)]?.first ?: 0L)
        }
    }

    /**
     * What each of the [months] full months before [month] cost, the oldest first, for one category or, with a null key,
     * everything. Months before your first transaction are not among them.
     */
    fun monthsBefore(all: List<Categorized>, categoryKey: String?, month: YearMonth, months: Int, currency: String): List<Pair<YearMonth, Long>> {
        val mine = all.filter { it.txn.currency == currency }
        val first = YearMonth.from(mine.minOfOrNull { it.txn.date } ?: return emptyList())
        return (months downTo 1).map { month.minusMonths(it.toLong()) }.filter { !it.isBefore(first) }.map { m ->
            val byCategory = spendingByCategory(mine.filter { it.txn.isIn(m) })
            m to if (categoryKey == null) byCategory.values.sumOf { it.first } else byCategory[Categories.byKey(categoryKey)]?.first ?: 0L
        }
    }

    /** What an average one of [months] cost; null without any. */
    fun average(months: List<Pair<YearMonth, Long>>): Long? = if (months.isEmpty()) null else months.sumOf { it.second } / months.size

    /** What the middle one of [months] cost, which one very large payment doesn't change; of an even number the lower of the two. */
    fun usual(months: List<Pair<YearMonth, Long>>): Long? = months.map { it.second }.sorted().let { it.getOrNull((it.size - 1) / 2) }

    /** The [average] of [monthsBefore]. */
    fun averageMonthly(all: List<Categorized>, categoryKey: String?, month: YearMonth, months: Int, currency: String): Long? =
        average(monthsBefore(all, categoryKey, month, months, currency))
}

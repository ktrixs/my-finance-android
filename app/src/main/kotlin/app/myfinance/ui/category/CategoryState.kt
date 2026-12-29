package app.myfinance.ui.category

import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.insights.Analytics
import app.myfinance.insights.Betting
import app.myfinance.insights.BettingTotal
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.PlaceTotal
import app.myfinance.parser.Direction
import app.myfinance.ui.TxText
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.components.DayGroup
import app.myfinance.ui.components.asks
import app.myfinance.ui.components.groupByDay
import app.myfinance.ui.components.toItem
import java.time.LocalDate
import java.time.YearMonth

/** What the page of Betting shows on top: it runs both ways, so it says what went in, what came back and what that came to. */
data class BettingUi(
    val month: BettingTotal,
    val monthBefore: BettingTotal,
    /** Six months ending with the chosen one: money in is what came back, money out what was put in. */
    val flows: List<MonthFlow>,
    /** All the app knows of, and the day of the first. */
    val ever: BettingTotal,
    val since: LocalDate,
)

data class CategoryUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val category: Category? = null,
    val month: YearMonth = YearMonth.now(),
    val currentMonth: YearMonth = YearMonth.now(),
    val currency: String = "RWF",
    val totalMinor: Long = 0,
    /** All of the month before. */
    val previousMinor: Long = 0,
    /**
     * The month before by the same day, which is what Insights holds a month that isn't over against. All of it once the
     * month is over.
     */
    val previousByThenMinor: Long = 0,
    /** How many payments made it. One that came back whole is none. */
    val count: Int = 0,
    /** What came back of the month's payments, already taken off [totalMinor]. */
    val backMinor: Long = 0,
    /** What came back that the app knows no payment for: that is money in. [onlyCameIn] when it is all there is, and so the total. */
    val cameInMinor: Long = 0,
    val onlyCameIn: Boolean = false,
    /** The six months ending with the chosen one. */
    val history: List<Pair<YearMonth, Long>> = emptyList(),
    /** The last three full months of these, or fewer where the app doesn't know as many. The [averageMinor] is theirs. */
    val averageOf: List<YearMonth> = emptyList(),
    val averageMinor: Long? = null,
    /** Budgets are kept in RWF for spending categories. */
    val canBudget: Boolean = false,
    /** Null also in the months before you set one. */
    val budget: BudgetStatus? = null,
    /** Of [totalMinor], what went to payments to make: the budget leaves it out. */
    val plannedMinor: Long = 0,
    /** What a month usually costs, and a budget that fits it. */
    val usualMinor: Long? = null,
    val suggestedBudgetMinor: Long? = null,
    /** Every payment is with one of them, and they add up to [totalMinor]. */
    val places: List<PlaceTotal> = emptyList(),
    val days: List<DayGroup> = emptyList(),
    /** Only for Betting, once there is any. */
    val betting: BettingUi? = null,
    /** None of this is yours yet, the budget neither. */
    val example: Boolean = false,
)

object CategoryStateBuilder {
    /** Those that were [justFiled] somewhere else are still listed: the line that takes it back is under them. */
    fun build(
        ledger: Ledger, budgets: List<Budget>, key: String, month: YearMonth, currency: String, today: LocalDate, justFiled: Set<Long> = emptySet(),
    ): CategoryUiState {
        val category = Categories.byKey(key) ?: return CategoryUiState(loading = false, today = today, month = month, currency = currency)
        val all = ledger.countedIn(currency)
        val current = YearMonth.from(today)
        val summary = Analytics.month(all, month, currency, today)
        val total = (summary.categories + summary.incomeCategories).firstOrNull { it.category.key == key }
        val inMonth = ledger.rows.filter { row -> row.countedIn(currency).txn.let { it.currency == currency && it.isIn(month) } }
        val isFees = key == Categories.FEES.key
        fun belongs(row: LedgerRow) = row.categorized.category.key == key || (isFees && row.feeMinor > 0)
        val rows = inMonth.filter { belongs(it) }
        val spending = category.type == CategoryType.SPENDING
        val budget = (ledger.example?.budgets ?: budgets).firstOrNull { it.categoryKey == key && it.currency == currency && it.countsIn(month) }
        val full = if (spending) Analytics.monthsBefore(all, key, minOf(month.plusMonths(1), current), 3, currency) else emptyList()
        val status = budget?.let { BudgetMath.status(it, ledger.budgetMonth(month, currency, today, summary)) }
        val usual = if (spending && month == current && currency == LedgerRow.RWF) BudgetsStateBuilder.usual(ledger, key, current) else null
        val paid = rows.map { it.countedIn(currency) }.filter { it.category.key == key && it.txn.direction == Direction.DEBIT }
        val listed = if (justFiled.isEmpty()) rows else inMonth.filter { belongs(it) || it.id in justFiled }
        val asks = ledger.asks(listed, today)
        val cameIn = if (spending && category != Categories.BETTING) rows.sumOf { Analytics.earned(it.countedIn(currency)) } else 0
        val onlyCameIn = cameIn > 0 && summary.categories.none { it.category.key == key }
        val previous = Analytics.total(all, category, month.minusMonths(1), currency)
        return CategoryUiState(
            loading = false,
            today = today,
            category = category,
            month = month,
            currentMonth = current,
            currency = currency,
            totalMinor = total?.amountMinor ?: 0L,
            previousMinor = previous,
            // Insights has no line for what comes in: there the month before is all of it.
            previousByThenMinor = if (spending) summary.changes.firstOrNull { it.category.key == key }?.beforeMinor ?: 0L else previous,
            // Of the fees, and of what came in, each line is one.
            count = if (spending && !isFees && !onlyCameIn) paid.count { it.countsMinor > 0 } else rows.count { Analytics.counts(it.countedIn(currency)) || it.feeMinor > 0 },
            backMinor = paid.sumOf { it.backMinor },
            cameInMinor = cameIn,
            onlyCameIn = onlyCameIn,
            history = if (spending) Analytics.monthsBefore(all, key, month.plusMonths(1), 6, currency) else emptyList(),
            averageOf = full.map { it.first },
            averageMinor = Analytics.average(full),
            canBudget = spending && currency == "RWF",
            budget = status,
            plannedMinor = status?.let { ((total?.amountMinor ?: 0L) - it.spentMinor).coerceAtLeast(0) } ?: 0L,
            usualMinor = usual,
            suggestedBudgetMinor = BudgetMath.suggestFor(category, usual),
            places = if (spending && !isFees) places(ledger, rows.map { it.countedIn(currency) }, category) else emptyList(),
            betting = if (category == Categories.BETTING) betting(all, month, currency) else null,
            example = ledger.example != null,
            days = groupByDay(
                listed,
                today,
                dayTotal = { day ->
                    // What was just filed somewhere else is still listed, but no longer counts here. Nor does what came in.
                    day.filter { belongs(it) }.sumOf { r ->
                        val c = r.countedIn(currency)
                        when {
                            isFees && c.category.key != key -> c.txn.feeMinor
                            c.txn.direction == Direction.DEBIT -> c.countsMinor + if (isFees) c.txn.feeMinor else 0
                            else -> 0
                        }
                    }
                },
            ) { row ->
                val item = row.toItem()
                // In "Fees & charges", a payment that carried a fee is listed by its fee. Everywhere else its fee isn't counted.
                if (isFees && row.categorized.category.key != key) {
                    item.copy(
                        title = (if (TxText.isInterest(row)) "Interest · " else "Fee · ") + TxText.title(row.entity),
                        subtitle = TxText.filedAndWhere(row),
                        signedMinor = -row.feeMinor,
                        rwfMinor = row.inRwf.txn.takeIf { it.currency != row.entity.currency }?.feeMinor,
                        category = Categories.FEES,
                        counts = true,
                        fee = null,
                    )
                } else {
                    item.copy(ask = asks[row.id], fee = item.fee.takeIf { isFees })
                }
            },
        )
    }

    /**
     * Who the month's payments went to, and last what went to no one by name, so that they add up to the month. Not those
     * that gave everything back, unless they are betting companies: these run both ways.
     */
    private fun places(ledger: Ledger, month: List<Categorized>, category: Category): List<PlaceTotal> {
        val named = Analytics.places(month, ledger.people).filter { it.amountMinor > 0 || category == Categories.BETTING }.ifEmpty { return emptyList() }
        val paid = month.filter { it.txn.direction == Direction.DEBIT && it.countsMinor > 0 }
        val rest = paid.sumOf { it.countsMinor } - named.sumOf { if (category == Categories.BETTING) it.amountMinor + it.backMinor else it.amountMinor }
        return if (rest <= 0) named else named + PlaceTotal("Without a name", null, category, rest, paid.size - named.sumOf { it.count })
    }

    private fun betting(all: List<Categorized>, month: YearMonth, currency: String): BettingUi? {
        val mine = all.filter { it.category == Categories.BETTING && it.txn.currency == currency }
        fun inMonth(m: YearMonth) = Betting.total(mine.filter { it.txn.isIn(m) })
        return BettingUi(
            month = inMonth(month),
            monthBefore = inMonth(month.minusMonths(1)),
            flows = (5L downTo 0).map { back ->
                val m = month.minusMonths(back)
                inMonth(m).let { MonthFlow(m, incomeMinor = it.cameBackMinor, spentMinor = it.putInMinor) }
            },
            ever = Betting.total(mine),
            since = mine.minOfOrNull { it.txn.date } ?: return null,
        )
    }
}

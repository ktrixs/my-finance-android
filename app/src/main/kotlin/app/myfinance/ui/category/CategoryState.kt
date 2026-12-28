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
    val count: Int = 0,
    /** The six months ending with the chosen one. */
    val history: List<Pair<YearMonth, Long>> = emptyList(),
    /** Average over the three full months before this one. */
    val averageMinor: Long? = null,
    /** Budgets are kept in RWF for spending categories. */
    val canBudget: Boolean = false,
    val budget: BudgetStatus? = null,
    val suggestedBudgetMinor: Long? = null,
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
        val budget = (ledger.example?.budgets ?: budgets).firstOrNull { it.categoryKey == key && it.currency == currency }
        val average = if (spending) Analytics.averageMonthly(all, key, current, 3, currency) else null
        val listed = if (justFiled.isEmpty()) rows else inMonth.filter { belongs(it) || it.id in justFiled }
        val asks = ledger.asks(listed, today)
        return CategoryUiState(
            loading = false,
            today = today,
            category = category,
            month = month,
            currentMonth = current,
            currency = currency,
            totalMinor = total?.amountMinor ?: 0L,
            previousMinor = total?.previousMinor ?: 0L,
            count = rows.size,
            history = if (spending) Analytics.categoryByMonth(all, key, month, 6, currency) else emptyList(),
            averageMinor = average,
            canBudget = spending && currency == "RWF",
            budget = budget?.let { BudgetMath.status(it, ledger.budgetMonth(month, currency, today, summary)) },
            suggestedBudgetMinor = BudgetMath.suggestFor(category, average),
            places = if (spending && !isFees) Analytics.places(rows.map { it.countedIn(currency) }, ledger.people) else emptyList(),
            betting = if (category == Categories.BETTING) betting(all, month, currency) else null,
            example = ledger.example != null,
            days = groupByDay(
                listed,
                today,
                dayTotal = { day ->
                    // What was just filed somewhere else is still listed, but no longer counts here.
                    day.filter { belongs(it) }.sumOf { r ->
                        val t = r.countedIn(currency).txn
                        when {
                            isFees && r.categorized.category.key != key -> t.feeMinor
                            t.direction == Direction.DEBIT -> t.amountMinor
                            // What betting gave back is money in, as in the other lists.
                            category == Categories.BETTING -> 0
                            else -> -t.amountMinor
                        }
                    }
                },
            ) { row ->
                // In "Fees & charges", a payment that carried a fee is listed by its fee.
                if (isFees && row.categorized.category.key != key) {
                    row.toItem(today = null).copy(
                        title = (if (TxText.isInterest(row)) "Interest · " else "Fee · ") + TxText.title(row.entity),
                        signedMinor = -row.feeMinor,
                        category = Categories.FEES,
                    )
                } else {
                    row.toItem().copy(ask = asks[row.id])
                }
            },
        )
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

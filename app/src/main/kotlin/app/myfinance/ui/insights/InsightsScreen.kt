package app.myfinance.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.IndependenceRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.Categories
import app.myfinance.insights.Hue
import app.myfinance.insights.InsightKind
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CashFlowChart
import app.myfinance.ui.components.CategoryRankRow
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.DailyBars
import app.myfinance.ui.components.DeltaChip
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.InsightRow
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.MiniStat
import app.myfinance.ui.components.MonthSwitcher
import app.myfinance.ui.components.PaceChart
import app.myfinance.ui.components.PlaceRow
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.monthShort
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class InsightsViewModel @Inject constructor(
    analytics: AnalyticsRepository,
    settings: SettingsRepository,
    independence: IndependenceRepository,
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())
    private val currency = MutableStateFlow("RWF")

    val state: StateFlow<InsightsUiState> = combine(
        analytics.ledger.filterNotNull(),
        analytics.budgets,
        month,
        currency,
        combine(settings.settings.map { it.hideAmounts }.distinctUntilChanged(), independence.inputs, ::Pair),
    ) { book, budgets, m, c, (hide, inputs) -> InsightsStateBuilder.build(book, budgets, m, c, LocalDate.now(), hide, inputs) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightsUiState())

    fun setMonth(value: YearMonth) {
        month.value = value
    }

    fun setCurrency(value: String) {
        currency.value = value
    }
}

/** Where the Insights screen leads. */
data class InsightsActions(
    val onMonth: (YearMonth) -> Unit = {},
    val onCurrency: (String) -> Unit = {},
    val onOpenCategory: (key: String, month: YearMonth, currency: String) -> Unit = { _, _, _ -> },
    val onOpenSort: () -> Unit = {},
    val onOpenBudgets: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
    val onOpenIndependence: () -> Unit = {},
)

@Composable
fun InsightsScreen(
    onOpenCategory: (String, YearMonth, String) -> Unit,
    onOpenSort: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenIndependence: () -> Unit,
    viewModel: InsightsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    InsightsContent(
        state,
        InsightsActions(viewModel::setMonth, viewModel::setCurrency, onOpenCategory, onOpenSort, onOpenBudgets, onOpenLoans, onOpenIndependence),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsContent(state: InsightsUiState, actions: InsightsActions = InsightsActions()) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val colors = AppTheme.colors
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Insights", scrollBehavior = scroll) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = rememberTabListState(Tab.INSIGHTS),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item("switcher") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonthSwitcher(state.month, state.currentMonth, actions.onMonth, Modifier.weight(1f))
                    if (state.currencies.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(end = 8.dp)) {
                            state.currencies.forEach { c -> ChoicePill(c, c == state.currency, onClick = { actions.onCurrency(c) }) }
                        }
                    }
                }
            }
            val summary = state.summary
            if (!state.loading && (summary == null || summary.transactionCount == 0)) {
                item("empty") {
                    EmptyState(
                        AppIcons.Insights,
                        "Nothing in ${state.month.format(MONTH)}",
                        "Pick another month, or come back once a few alerts have arrived.",
                    )
                }
            }
            if (summary == null || summary.transactionCount == 0) return@ArrivingList
            val currency = summary.currency
            val monthName = summary.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

            item("summary") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Text(
                        if (summary.isCurrent) "Spent in $monthName so far" else "Spent in $monthName",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RollingAmount(summary.spentMinor, currency)
                    state.comparison?.let {
                        Spacer(Modifier.height(8.dp))
                        DeltaChip(it.percent, it.text, upIsGood = false)
                    }
                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = colors.grid)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MiniStat("Money in", summary.incomeMinor, currency, Modifier.weight(1f), showCurrency = false)
                        MiniStat("Left over", summary.netMinor, currency, Modifier.weight(1f), signed = true, showCurrency = false)
                        MiniStat("Fees", summary.feesMinor, currency, Modifier.weight(1f), showCurrency = false)
                    }
                }
            }

            item("pace") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    SectionHeader("Spending pace", subtitle = "Added up day by day, against ${monthShort(summary.month.minusMonths(1))}")
                    Spacer(Modifier.height(14.dp))
                    val payments = state.paymentsSpentMinor
                    PaceChart(
                        daily = summary.dailySpent,
                        previousDaily = summary.previousDailySpent,
                        daysElapsed = summary.daysElapsed,
                        currency = currency,
                        // The line counts payments to make already paid, so it compares like with like; it is
                        // named on the chart, so the legend leaves it out then.
                        budgetMinor = state.overallBudget?.limitMinor?.plus(payments),
                        budgetLabel = if (payments > 0) "Budget + payments" else "Budget",
                    )
                    Spacer(Modifier.height(10.dp))
                    LegendRow(
                        buildList {
                            add(colors.chart to monthShort(summary.month))
                            add(colors.chartMuted to monthShort(summary.month.minusMonths(1)))
                            if (state.overallBudget != null && payments == 0L) add(MaterialTheme.colorScheme.onSurfaceVariant to "Budget")
                        },
                    )
                    if (payments > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Includes ${moneyText(payments, currency)} of payments to make, which your budget leaves out.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (summary.categories.isNotEmpty()) {
                item("categories") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader(
                            "Where it went",
                            Modifier.padding(horizontal = 20.dp),
                            subtitle = "${summary.categories.size} categories · tap one for details",
                        )
                        Spacer(Modifier.height(4.dp))
                        val max = summary.categories.maxOf { it.amountMinor }
                        summary.categories.forEach { total ->
                            CategoryRankRow(total, max, currency, onClick = { actions.onOpenCategory(total.category.key, summary.month, currency) })
                        }
                    }
                }
            }

            if (state.insights.isNotEmpty()) {
                item("stand-out") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader("What stands out", Modifier.padding(horizontal = 20.dp))
                        Spacer(Modifier.height(2.dp))
                        state.insights.forEach { insight ->
                            InsightRow(insight, onClick = {
                                val key = insight.categoryKey
                                when {
                                    insight.kind == InsightKind.UNSORTED -> actions.onOpenSort()
                                    insight.kind == InsightKind.BUDGET && key == null -> actions.onOpenBudgets()
                                    key != null -> actions.onOpenCategory(key, summary.month, currency)
                                }
                            })
                        }
                    }
                }
            }

            if (summary.places.isNotEmpty()) {
                item("places") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader("Top payees", Modifier.padding(horizontal = 20.dp), subtitle = "Shops, billers and people you paid most")
                        Spacer(Modifier.height(4.dp))
                        summary.places.take(5).forEach { place ->
                            PlaceRow(place, currency, onClick = { actions.onOpenCategory(place.category.key, summary.month, currency) })
                        }
                    }
                }
            }

            item("daily") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    SectionHeader("Day by day", subtitle = "Tap a day to see what it cost")
                    Spacer(Modifier.height(12.dp))
                    DailyBars(summary.dailySpent, summary.daysElapsed, currency)
                }
            }

            if (state.flows.any { it.incomeMinor > 0 || it.spentMinor > 0 }) {
                item("flow") { CashFlowCard(state, Modifier.padding(horizontal = ScreenPadding)) }
            }

            state.independence?.let { independence ->
                item("independence") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), onClick = actions.onOpenIndependence) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HueAvatar(AppIcons.Savings, Hue.AQUA, size = 44.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Until you could live off your savings",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(independence.headline, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    independence.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                AppIcons.ChevronRight,
                                contentDescription = "See how",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            state.loans?.let { loans ->
                item("loans") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp), onClick = actions.onOpenLoans) {
                        SectionHeader(
                            "Loans",
                            Modifier.padding(horizontal = 20.dp),
                            subtitle = "Not counted as spending or income",
                            action = "See all",
                            onAction = actions.onOpenLoans,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (loans.lentMinor > 0) AmountLine("You lent", loans.lentMinor, currency)
                        if (loans.paidYouBackMinor > 0) AmountLine("Paid back to you", loans.paidYouBackMinor, currency)
                        if (loans.borrowedMinor > 0) AmountLine("You borrowed", loans.borrowedMinor, currency)
                        if (loans.youPaidBackMinor > 0) AmountLine("You paid back", loans.youPaidBackMinor, currency)
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = colors.grid)
                        if (loans.owedToYouNowMinor > 0 || loans.youOweNowMinor == 0L) {
                            AmountLine("Owed to you now", loans.owedToYouNowMinor, currency, strong = true)
                        }
                        if (loans.youOweNowMinor > 0) AmountLine("You owe now", loans.youOweNowMinor, currency, strong = true)
                    }
                }
            }

            if (state.recurring.isNotEmpty()) {
                item("recurring") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader(
                            "Regular payments",
                            Modifier.padding(horizontal = 20.dp),
                            subtitle = "About ${roughMoneyText(state.recurringMonthlyMinor, currency)} a month",
                        )
                        Spacer(Modifier.height(4.dp))
                        state.recurring.forEach { RecurringRow(it, state.today, currency) }
                    }
                }
            }

            if (summary.fees.isNotEmpty()) {
                item("fees") {
                    AppCard(
                        Modifier.padding(horizontal = ScreenPadding),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        onClick = { actions.onOpenCategory(Categories.FEES.key, summary.month, currency) },
                    ) {
                        SectionHeader("Fees and charges", Modifier.padding(horizontal = 20.dp), subtitle = "What MoMo and the bank kept")
                        Spacer(Modifier.height(4.dp))
                        summary.fees.forEach { line -> AmountLine(line.label, line.amountMinor, currency) }
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = colors.grid)
                        AmountLine("Total", summary.feesMinor, currency, strong = true)
                    }
                }
            }

            if (summary.incomeCategories.isNotEmpty()) {
                item("income") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader("Where money came from", Modifier.padding(horizontal = 20.dp))
                        Spacer(Modifier.height(4.dp))
                        val max = summary.incomeCategories.maxOf { it.amountMinor }
                        summary.incomeCategories.forEach { total ->
                            CategoryRankRow(total, max, currency, onClick = null, barColor = colors.chartIncome)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmountLine(label: String, minor: Long, currency: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        AmountText(minor, currency, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f)
    }
}

/** Six months of money in and out, with the chosen month's figures under the chart. */
@Composable
private fun CashFlowCard(state: InsightsUiState, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    var selected by remember(state.flows) { mutableIntStateOf(state.flows.lastIndex) }
    val flow = state.flows.getOrNull(selected) ?: return
    AppCard(modifier) {
        SectionHeader("Money in and out", subtitle = "The last six months")
        Spacer(Modifier.height(14.dp))
        CashFlowChart(state.flows, state.currency, selected, onSelect = { selected = it })
        Spacer(Modifier.height(10.dp))
        LegendRow(listOf(colors.chartIncome to "Money in", colors.chartSpending to "Money out"), line = false)
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = colors.grid)
        Spacer(Modifier.height(12.dp))
        Text(flow.month.format(MONTH), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("In", flow.incomeMinor, state.currency, Modifier.weight(1f), showCurrency = false)
            MiniStat("Out", flow.spentMinor, state.currency, Modifier.weight(1f), showCurrency = false)
            MiniStat("Left over", flow.netMinor, state.currency, Modifier.weight(1f), signed = true, showCurrency = false)
        }
    }
}

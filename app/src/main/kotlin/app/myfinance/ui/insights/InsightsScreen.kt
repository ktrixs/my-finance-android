package app.myfinance.ui.insights

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.IndependenceRepository
import app.myfinance.insights.Categories
import app.myfinance.insights.CategoryTotal
import app.myfinance.insights.Hue
import app.myfinance.insights.InsightKind
import app.myfinance.insights.MonthSummary
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountLine
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryMap
import app.myfinance.ui.components.CategoryRankRow
import app.myfinance.ui.components.ChangeLine
import app.myfinance.ui.components.DailyBars
import app.myfinance.ui.components.FlowsCard
import app.myfinance.ui.components.FromBinanceNote
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.InsightRow
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.MonthArrows
import app.myfinance.ui.components.MonthTitle
import app.myfinance.ui.components.NextSentence
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PlaceRow
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SlidingChoice
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.getsSmaller
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberLabels
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.OpenLand
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class InsightsViewModel @Inject constructor(
    analytics: AnalyticsRepository,
    independence: IndependenceRepository,
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())
    private val currency = MutableStateFlow("RWF")

    val state: StateFlow<InsightsUiState> = combine(
        analytics.ledger.filterNotNull(),
        analytics.budgets,
        month,
        currency,
        independence.inputs,
    ) { book, budgets, m, c, inputs -> InsightsStateBuilder.build(book, budgets, m, c, LocalDate.now(), inputs) }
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
    val onOpenPayee: (key: String, month: YearMonth, currency: String) -> Unit = { _, _, _ -> },
    val onOpenSort: () -> Unit = {},
    val onOpenBudgets: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
    val onOpenIndependence: () -> Unit = {},
)

@Composable
fun InsightsScreen(
    onOpenCategory: (String, YearMonth, String) -> Unit,
    onOpenPayee: (String, YearMonth, String) -> Unit,
    onOpenSort: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenIndependence: () -> Unit,
    viewModel: InsightsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    InsightsContent(
        state,
        InsightsActions(viewModel::setMonth, viewModel::setCurrency, onOpenCategory, onOpenPayee, onOpenSort, onOpenBudgets, onOpenLoans, onOpenIndependence),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsContent(state: InsightsUiState, actions: InsightsActions = InsightsActions()) {
    val list = rememberTabListState(Tab.INSIGHTS)
    val scroll = rememberBarOver(list)
    val colors = AppTheme.colors
    val scope = rememberCoroutineScope()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TabTopBar(scroll, list, actions = { MonthArrows(state.month, state.currentMonth, actions.onMonth) }) {
                MonthTitle(state.month, state.currentMonth, Modifier.getsSmaller(scroll))
            }
        },
        containerColor = colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp),
            gap = 0.dp,
        ) {
            val summary = state.summary
            val nothing = !state.loading && (summary == null || summary.transactionCount == 0)
            item("summary") {
                val above = padding.calculateTopPadding()
                if (nothing) NothingPart(state, above, actions.onCurrency) else SpentPart(state, above, actions.onCurrency)
            }
            if (nothing || summary == null) return@ArrivingList
            val currency = summary.currency
            val open = { total: CategoryTotal -> actions.onOpenCategory(total.category.key, summary.month, currency) }

            item("about") { AboutSpent(state, summary, Modifier.arrives()) }

            if (summary.categories.isNotEmpty()) {
                item("map") {
                    CategoryMap(
                        summary.categories,
                        currency,
                        onOpen = open,
                        onOthers = {
                            scope.launch {
                                val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "map" }?.index ?: return@launch
                                list.animateScrollToItem(at + 1)
                            }
                        },
                        Modifier.padding(horizontal = ScreenPadding - 2.dp).padding(top = 18.dp),
                    )
                }
            }

            if (summary.categories.isNotEmpty()) {
                item("categories") {
                    PagePart("Where it went", subtitle = if (summary.categories.size == 1) "One category" else "All ${summary.categories.size} categories") {
                        val max = summary.categories.maxOf { it.amountMinor }
                        summary.categories.forEach { total -> CategoryRankRow(total, max, currency, onClick = { open(total) }) }
                    }
                }
            }

            if (state.insights.isNotEmpty()) {
                item("stand-out") {
                    PagePart("What stands out") {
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
                    PagePart("Paid most", subtitle = "Shops, billers and people") {
                        summary.places.take(5).forEach { place ->
                            PlaceRow(place, currency, onClick = place.matchKey?.let { key -> { actions.onOpenPayee(key, summary.month, currency) } })
                        }
                    }
                }
            }

            item("daily") {
                PagePart("Day by day", subtitle = "Tap a day to see what it cost") {
                    Spacer(Modifier.height(4.dp))
                    DailyBars(summary.dailySpent, summary.daysElapsed, currency, Modifier.padding(horizontal = PageEdge))
                }
            }

            if (state.flows.any { it.incomeMinor > 0 || it.spentMinor > 0 }) {
                item("flow") { FlowsCard("Money in and out", state.flows, currency, inShort = "In", outShort = "Out") }
            }

            state.independence?.let { independence ->
                item("independence") { IndependenceCard(independence, actions.onOpenIndependence, Modifier.padding(horizontal = ScreenPadding).padding(top = 22.dp)) }
            }

            state.loans?.let { loans ->
                item("loans") {
                    PagePart("Loans", subtitle = "Not counted as spending or income", action = "See all", onAction = actions.onOpenLoans) {
                        if (loans.lentMinor > 0) AmountLine("You lent", loans.lentMinor, currency)
                        if (loans.paidYouBackMinor > 0) AmountLine("Paid back to you", loans.paidYouBackMinor, currency)
                        if (loans.borrowedMinor > 0) AmountLine("You borrowed", loans.borrowedMinor, currency)
                        if (loans.youPaidBackMinor > 0) AmountLine("You paid back", loans.youPaidBackMinor, currency)
                        RowLine()
                        if (loans.owedToYouNowMinor > 0 || loans.youOweNowMinor == 0L) {
                            AmountLine("Owed to you now", loans.owedToYouNowMinor, currency, strong = true)
                        }
                        if (loans.youOweNowMinor > 0) AmountLine("You owe now", loans.youOweNowMinor, currency, strong = true)
                    }
                }
            }

            if (state.recurring.isNotEmpty()) {
                item("recurring") {
                    PagePart("Regular payments", subtitle = "About ${roughMoneyText(state.recurringMonthlyMinor, currency)} a month") {
                        state.recurring.forEach { RecurringRow(it, state.today, currency, onClick = { actions.onOpenPayee(it.matchKey, summary.month, currency) }) }
                    }
                }
            }

            if (summary.fees.isNotEmpty()) {
                item("fees") {
                    PagePart(
                        "Fees and charges",
                        subtitle = "What MoMo, the bank and Binance kept",
                        action = "See all",
                        onAction = { actions.onOpenCategory(Categories.FEES.key, summary.month, currency) },
                    ) {
                        summary.fees.forEach { line -> AmountLine(line.label, line.amountMinor, currency) }
                        RowLine()
                        AmountLine("Total", summary.feesMinor, currency, strong = true)
                    }
                }
            }

            if (summary.incomeCategories.isNotEmpty()) {
                item("income") {
                    PagePart("Where money came from") {
                        val max = summary.incomeCategories.maxOf { it.amountMinor }
                        summary.incomeCategories.forEach { total ->
                            // Betting has a page of its own, with what went in next to what came back.
                            CategoryRankRow(total, max, currency, onClick = if (total.category == Categories.BETTING) ({ open(total) }) else null)
                        }
                    }
                }
            }
        }
    }
}

/**
 * What the month cost so far, on the sky over its hill and that of the month before. A finger along them takes the figure
 * back to any of its days.
 */
@Composable
private fun SpentPart(state: InsightsUiState, above: Dp, onCurrency: (String) -> Unit) {
    val summary = state.summary
    var read by remember(summary) { mutableStateOf<Int?>(null) }
    val payments = state.paymentsSpentMinor
    val months = rememberMonths(
        summary,
        // It counts payments to make that are already paid, so that it compares like with like.
        budgetMinor = state.overallBudget?.limitMinor?.plus(payments),
        budgetName = if (payments > 0) "Budget + payments" else "Budget",
    ) { read = it }
    val colors = AppTheme.colors
    val labels = rememberLabels()
    LandPart(
        above,
        MonthHills.HIGH,
        scenery = { density, size, top -> MonthHills(density, size, top, months, colors, labels) },
        hills = if (months.now.known) with(months.now) { Modifier.readsDays(spentUntil(months, state.currency)) } else Modifier,
    ) {
        CurrencyChoice(state, onCurrency)
        Column(Modifier.padding(horizontal = PageEdge)) {
            val day = read
            Text(
                when {
                    summary == null -> ""
                    day != null -> "Spent by ${Format.dayMonth(summary.month.atDay(day))}"
                    summary.isCurrent -> "Spent so far"
                    else -> "Spent"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            RollingAmount(day?.let(months.soFar::getOrNull) ?: summary?.spentMinor, state.currency, style = MaterialTheme.typography.displayLarge, quick = day != null)
            val then = day?.let { months.before.getOrNull(it) ?: months.before.lastOrNull() }
            val comparison = state.comparison
            if (day != null && then != null) {
                Text("${moneyText(then, state.currency)} by then in ${monthName(state.month.minusMonths(1))}", style = MaterialTheme.typography.bodyLarge)
            } else if (comparison != null) {
                ChangeLine(comparison.percent, comparison.change, comparison.against, upIsGood = false)
            }
        }
    }
}

/** What the hills say to someone who can't see them. */
@Composable
private fun spentUntil(months: Months, currency: String): String = buildString {
    append("Spending added up day by day: ${moneyText(months.soFar.last(), currency)} so far.")
    if (months.before.size > 1) append(" The month before had ${moneyText(months.before[minOf(months.soFar.lastIndex, months.before.lastIndex)], currency)} by the same day.")
}

/** A month without anything in it. */
@Composable
private fun NothingPart(state: InsightsUiState, above: Dp, onCurrency: (String) -> Unit) {
    val colors = AppTheme.colors
    LandPart(above, OpenLand.HIGH, scenery = { density, size, top -> OpenLand(density, size, top, colors) }) {
        CurrencyChoice(state, onCurrency)
        Column(Modifier.padding(horizontal = PageEdge)) {
            Text("Nothing in ${state.month.format(MONTH)}", style = MaterialTheme.typography.headlineSmall)
            Text("Pick another month, or come back once a few alerts have arrived.", Modifier.padding(top = 4.dp, end = OpenLand.BESIDE - PageEdge), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun CurrencyChoice(state: InsightsUiState, onCurrency: (String) -> Unit) {
    if (state.currencies.size < 2) return
    SlidingChoice(
        state.currencies,
        state.currencies.indexOf(state.currency),
        onChoose = { onCurrency(state.currencies[it]) },
        modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 14.dp).width(168.dp),
    )
}

/** Which hill is which month's, and what else there is to say about what was spent. */
@Composable
private fun AboutSpent(state: InsightsUiState, summary: MonthSummary, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    Column(modifier.padding(horizontal = PageEdge).padding(top = 4.dp)) {
        LegendRow(listOf(Key(colors.land.nearPrint, monthName(summary.month)), Key(colors.land.farPrint, monthName(summary.month.minusMonths(1)))), line = false)
        if (summary.incomeMinor > 0) Text(leftOver(summary), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge)
        FromBinanceNote(summary)
        if (state.paymentsSpentMinor > 0) {
            Text(
                "Includes ${moneyText(state.paymentsSpentMinor, summary.currency)} of payments to make, which your budget leaves out.",
                Modifier.padding(top = NextSentence),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}

private fun monthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

/** "865,000 RWF came in, so 223,017 RWF is left over", or by how much more went out. */
@Composable
private fun leftOver(summary: MonthSummary): String {
    val cameIn = "${moneyText(summary.incomeMinor, summary.currency)} came in"
    val net = moneyText(abs(summary.netMinor), summary.currency)
    return if (summary.netMinor >= 0) "$cameIn, so $net is left over." else "$cameIn, $net less than went out."
}

/** The way into "Live off your savings", with its answer. */
@Composable
private fun IndependenceCard(independence: IndependenceUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.PiggyBank, Hue.AQUA, size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Until you could live off your savings", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
                Text(independence.headline, style = MaterialTheme.typography.headlineSmall)
                Text(independence.note, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
            }
            Icon(AppIcons.CaretRight, contentDescription = "See how", tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
        }
    }
}

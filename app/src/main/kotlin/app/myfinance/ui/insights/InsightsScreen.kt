package app.myfinance.ui.insights

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.IndependenceRepository
import app.myfinance.example.FirstDay
import app.myfinance.insights.MonthSummary
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.ChangeLine
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.MonthArrows
import app.myfinance.ui.components.MonthTitle
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SlidingChoice
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.getsSmaller
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberLabels
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.OpenLand
import app.myfinance.ui.motion.Sinks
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class InsightsViewModel @Inject constructor(
    analytics: AnalyticsRepository,
    firstDay: FirstDay,
    independence: IndependenceRepository,
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())
    private val currency = MutableStateFlow("RWF")

    val state: StateFlow<InsightsUiState> = combine(
        firstDay.ledger,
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
    /** To what moved on I&M without an alert. */
    val onOpenUntold: () -> Unit = {},
)

@Composable
fun InsightsScreen(
    onOpenCategory: (String, YearMonth, String) -> Unit,
    onOpenPayee: (String, YearMonth, String) -> Unit,
    onOpenSort: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenIndependence: () -> Unit,
    onOpenUntold: () -> Unit,
    viewModel: InsightsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    InsightsContent(
        state,
        InsightsActions(viewModel::setMonth, viewModel::setCurrency, onOpenCategory, onOpenPayee, onOpenSort, onOpenBudgets, onOpenLoans, onOpenIndependence, onOpenUntold),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsContent(state: InsightsUiState, actions: InsightsActions = InsightsActions(), unfolded: List<Folded> = emptyList()) {
    val list = rememberTabListState(Tab.INSIGHTS)
    val scroll = rememberBarOver(list)
    // They stay open with another month: whoever looks at the fees goes on to those of the month before.
    val open = rememberSaveable { mutableStateOf(unfolded) }
    val page = remember(state, actions, list) { state.summary?.let { MonthPage(state, it, actions, list, open) } }
    var picking by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            // The mark takes the arrows' place: with both there is no room for the month's name, and a tap on that leads to the others.
            TabTopBar(scroll, list, actions = { if (state.example) ExamplePill() else MonthArrows(state.month, state.currentMonth, actions.onMonth) }) {
                MonthButton(state, Modifier.getsSmaller(scroll), onClick = { picking = true })
            }
        },
        containerColor = AppTheme.colors.page,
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
            if (nothing || summary == null || page == null) return@ArrivingList
            val difference = state.difference
            item(Folded.REASONS) {
                // Another month has bars of its own, on a scale of its own.
                if (difference != null) key(summary.month, summary.currency) { DifferencePart(page, difference) } else KeyToTheHills(summary)
            }
            if (state.insights.isNotEmpty()) item("stand-out") { StandsOut(page) }
            if (summary.categories.isNotEmpty()) item(Folded.CATEGORIES) { WhereItWent(page) }
            if (summary.places.isNotEmpty()) item("places") { PaidMost(page) }
            item(Folded.SIX_MONTHS) { InAndOut(page) }
            item("more") { PartTitle("More about ${monthName(state.month)}", Modifier.arrives().padding(bottom = 6.dp)) }
            lines(page)
            state.independence?.let { independence ->
                item("independence") { IndependenceCard(independence, actions.onOpenIndependence, Modifier.padding(horizontal = ScreenPadding).padding(top = 22.dp)) }
            }
        }
    }
    // Left open and come back to, it waits for the months it lists.
    if (picking && state.months.isNotEmpty()) {
        MonthsSheet(
            state.months, state.month, state.currentMonth, state.currency,
            onPick = {
                picking = false
                actions.onMonth(it)
            },
            onDismiss = { picking = false },
        )
    }
}

/** The month as the page's title. Where there are others, a tap on it lists them. */
@Composable
private fun MonthButton(state: InsightsUiState, modifier: Modifier, onClick: () -> Unit) {
    if (state.months.size < 2) return MonthTitle(state.month, state.currentMonth, modifier)
    val press = remember { MutableInteractionSource() }
    Row(
        modifier.indication(press, Sinks).clickable(press, indication = null, onClickLabel = "Choose a month", role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonthTitle(state.month, state.currentMonth, Modifier.weight(1f, fill = false))
        Icon(AppIcons.CaretDown, contentDescription = null, modifier = Modifier.padding(start = 8.dp, top = 3.dp).size(20.dp))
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

/** The way back from a month seen in USDT, to which "Paid from Binance" leads. All that was spent is in the first currency. */
@Composable
private fun CurrencyChoice(state: InsightsUiState, onCurrency: (String) -> Unit) {
    if (state.currency == state.currencies.first()) return
    SlidingChoice(
        state.currencies,
        state.currencies.indexOf(state.currency),
        onChoose = { onCurrency(state.currencies[it]) },
        modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 14.dp).width(168.dp),
    )
}

/** Which hill is which month's, for a month that isn't held against the one before. */
@Composable
private fun KeyToTheHills(summary: MonthSummary) {
    if (summary.previousDailySpent.none { it > 0 }) return
    val colors = AppTheme.colors
    LegendRow(
        listOf(Key(colors.land.months.nearPrint, monthName(summary.month)), Key(colors.land.months.farPrint, monthName(summary.month.minusMonths(1)))),
        Modifier.arrives().padding(horizontal = PageEdge).padding(top = 4.dp),
        line = false,
    )
}

internal fun monthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

package app.myfinance.ui.category

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.example.FirstDay
import app.myfinance.insights.BudgetState
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.Hue
import app.myfinance.insights.Rhythm
import app.myfinance.ui.budgets.BudgetEditorSheet
import app.myfinance.ui.budgets.BudgetStateLabel
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.BudgetBar
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.MonthBars
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PageLead
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PlaceRow
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.moneyNumber
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.components.transactionDays
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.sort.Sorter
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CategoryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val analytics: AnalyticsRepository,
    firstDay: FirstDay,
    sorter: Sorter,
) : ViewModel() {
    private val key: String = checkNotNull(savedState.get<String>("key"))
    private val month: YearMonth = savedState.get<String>("month")?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.now()
    private val currency: String = savedState.get<String>("currency") ?: "RWF"

    val state: StateFlow<CategoryUiState> = combine(
        firstDay.ledger, analytics.budgets, sorter.filed { it.from.key == key },
    ) { book, budgets, justFiled ->
        CategoryStateBuilder.build(book, budgets, key, month, currency, LocalDate.now(), justFiled)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoryUiState())

    fun setBudget(limitMinor: Long) {
        viewModelScope.launch { analytics.setBudget(key, limitMinor) }
    }

    fun removeBudget() {
        viewModelScope.launch { analytics.removeBudget(key) }
    }
}

@Composable
fun CategoryScreen(
    onBack: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onOpenPayee: (key: String, month: YearMonth, currency: String) -> Unit,
    viewModel: CategoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CategoryContent(
        state, onBack, onOpenTransaction, viewModel::setBudget, viewModel::removeBudget,
        onOpenPayee = { onOpenPayee(it, state.month, state.currency) },
    )
}

@Composable
fun CategoryContent(
    state: CategoryUiState,
    onBack: () -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    onSetBudget: (Long) -> Unit = {},
    onRemoveBudget: () -> Unit = {},
    /** Opens the page of a shop or person, given the key of its payments. */
    onOpenPayee: (String) -> Unit = {},
) {
    val list = rememberLazyListState()
    var editing by remember { mutableStateOf(false) }
    var allPlaces by rememberSaveable { mutableStateOf(false) }
    val category = state.category
    Scaffold(
        topBar = {
            AppTopBar(category?.name ?: "", onBack = onBack, over = list, subtitle = state.month.format(MONTH), actions = { if (state.example) ExamplePill(Modifier.padding(start = 8.dp)) })
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            if (category == null) return@ArrivingList
            val betting = state.betting
            if (betting != null) bettingParts(betting, state) else item("month") { MonthPart(category, state) }
            // One of your own isn't set from an example, nor from a month that is over: it would say nothing about that one.
            val edit = { editing = true }.takeIf { !state.example && state.month == state.currentMonth }
            if (state.canBudget && (edit != null || state.budget != null)) item("budget") { BudgetPart(category, state, edit) }
            if (state.places.isNotEmpty()) {
                item("places") {
                    val more = state.places.size > PLACES && !allPlaces
                    PagePart(
                        if (betting != null) "Company by company" else "Where you paid",
                        Modifier.animateContentSize(),
                        action = "All ${state.places.size}".takeIf { more },
                        onAction = { allPlaces = true },
                    ) {
                        state.places.take(if (more) PLACES else Int.MAX_VALUE).forEach { place ->
                            PlaceRow(place, state.currency, onClick = place.matchKey?.let { key -> { onOpenPayee(key) } })
                        }
                    }
                }
            }
            if (!state.loading && state.days.isEmpty()) {
                item("empty") {
                    EmptyState(AppIcons.Receipt, "Nothing in ${state.month.format(MONTH)}", "Nothing went to ${category.name} this month.")
                }
            }
            transactionDays(state.days, state.currency, onOpenTransaction)
        }
    }

    if (editing && category != null) {
        BudgetEditorSheet(
            category = category,
            currentMinor = state.budget?.limitMinor,
            suggestedMinor = state.suggestedBudgetMinor,
            usualMinor = state.usualMinor,
            onSave = {
                onSetBudget(it)
                editing = false
            },
            onRemove = if (state.budget != null) ({
                onRemoveBudget()
                editing = false
            }) else null,
            onDismiss = { editing = false },
        )
    }
}

/** So many of the places you paid at are there before you ask for all. */
private const val PLACES = 5

/** What the month came to, next to the one before it and the months around it. */
@Composable
private fun MonthPart(category: Category, state: CategoryUiState) {
    PageLead(
        categoryIcon(category),
        category.hue,
        title = if (state.month == state.currentMonth) "This month so far" else state.month.format(MONTH),
        figure = { RollingAmount(state.totalMinor, state.currency, style = MaterialTheme.typography.displayLarge) },
    ) {
        val muted = AppTheme.colors.muted
        Text(comparisonText(state), style = MaterialTheme.typography.bodyLarge, color = muted)
        val back = listOfNotNull(
            state.backMinor.takeIf { it > 0 }?.let { "${moneyText(it, state.currency)} of what you paid came back and is taken off." },
            state.cameInMinor.takeIf { it > 0 }?.let {
                (if (state.onlyCameIn) "It came back" else "Another ${moneyText(it, state.currency)} came back") + " from payments the app doesn't know, so it counts as money in."
            },
        )
        if (back.isNotEmpty()) Text(back.joinToString(" "), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
        if (state.history.size > 1 && state.history.any { it.second > 0 }) {
            Spacer(Modifier.height(22.dp))
            MonthBars(state.history, state.currency)
        }
        val average = state.averageMinor?.takeIf { it > 0 }
        val months = averageOf(state.averageOf)
        if (average != null && months != null) {
            Spacer(Modifier.height(12.dp))
            Text("On average ${moneyText(average, state.currency)} a month $months.", style = MaterialTheme.typography.bodyMedium, color = muted)
        }
    }
}

/** "from September to November", "in October and November". One month alone has no average. */
private fun averageOf(months: List<YearMonth>): String? {
    fun name(month: YearMonth) = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    return when (months.size) {
        0, 1 -> null
        2 -> "in ${name(months.first())} and ${name(months.last())}"
        else -> "from ${name(months.first())} to ${name(months.last())}"
    }
}

/** The month's limit for it and how much of that is left, or the offer to set one. */
@Composable
private fun BudgetPart(category: Category, state: CategoryUiState, onEdit: (() -> Unit)?) {
    val colors = AppTheme.colors
    val budget = state.budget
    if (budget == null) {
        NoticeCard(
            "Set a budget for ${category.name}",
            state.suggestedBudgetMinor?.let { "About ${roughMoneyText(it, "RWF")} a month would suit your spending." }
                ?: "Get a warning before you spend too much here.",
            action = "Set a budget",
            onAction = onEdit ?: {},
            modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 12.dp),
            icon = AppIcons.ChartPie,
            hue = Hue.YELLOW,
        )
        return
    }
    PagePart("Monthly budget", Modifier.padding(bottom = 8.dp), action = onEdit?.let { "Change" }, onAction = onEdit ?: {}) {
        Column(Modifier.padding(horizontal = PageEdge)) {
            val over = budget.state == BudgetState.OVER
            Text(
                if (over) "${moneyText(-budget.leftMinor, "RWF")} over" else "${moneyText(budget.leftMinor, "RWF")} left",
                style = MaterialTheme.typography.headlineMedium,
                color = if (over) colors.bad else colors.ink,
            )
            Spacer(Modifier.height(8.dp))
            val days = state.month.lengthOfMonth()
            BudgetBar(budget.used, budget.state, today = if (budget.daysLeft > 0) 1 - budget.daysLeft / days.toFloat() else null)
            Spacer(Modifier.height(8.dp))
            Row {
                Text("${moneyNumber(budget.spentMinor)} spent", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("of ${moneyNumber(budget.limitMinor)}", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BudgetStateLabel(budget.state)
                if (budget.daysLeft > 0) {
                    Text(", ${budget.daysLeft} days to go", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
            }
            if (state.plannedMinor > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "The budget leaves out ${moneyText(state.plannedMinor, "RWF")} that went to payments to make.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        }
    }
}

/**
 * "2 payments · 160,000 RWF less than October's 200,000 RWF": the amounts that Insights has on its line for this category,
 * so that the two pages say the same. A month that isn't over is told what the one before had come to by the same day,
 * which is what Insights holds it against, and what it came to in the end. A month without any is only told the one before.
 */
@Composable
private fun comparisonText(state: CategoryUiState): String {
    val one = if (state.category == Categories.FEES) "charge" else "payment"
    val count = when (state.count) {
        0 -> "No ${one}s"
        1 -> "1 $one"
        else -> "${state.count} ${one}s"
    }
    if (state.previousMinor <= 0 || state.onlyCameIn) return count
    val before = state.month.minusMonths(1)
    val name = before.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val previous = moneyText(state.previousMinor, state.currency)
    val byThen = if (state.previousByThenMinor > 0) moneyText(state.previousByThenMinor, state.currency) else "nothing"
    val apart = moneyText(abs(state.totalMinor - state.previousMinor), state.currency)
    // The dot stays with what stands before it when the line is full.
    return "$count\u00A0· " + when {
        state.month == state.currentMonth && state.previousByThenMinor != state.previousMinor && state.today.dayOfMonth < before.lengthOfMonth() ->
            "$name: $byThen by the ${Rhythm.ordinal(state.today.dayOfMonth)}, $previous in all"
        state.month == state.currentMonth -> "$previous in all of $name"
        state.totalMinor <= 0 -> "$previous in $name"
        state.totalMinor == state.previousMinor -> "as much as in $name"
        else -> "$apart ${if (state.totalMinor < state.previousMinor) "less" else "more"} than $name's $previous"
    }
}

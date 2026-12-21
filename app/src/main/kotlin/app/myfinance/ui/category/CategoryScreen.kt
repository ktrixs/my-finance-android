package app.myfinance.ui.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.insights.BudgetState
import app.myfinance.insights.Hue
import app.myfinance.ui.budgets.BudgetEditorSheet
import app.myfinance.ui.budgets.BudgetStateLabel
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.DayHeader
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.Meter
import app.myfinance.ui.components.MonthBars
import app.myfinance.ui.components.PlaceRow
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CategoryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val analytics: AnalyticsRepository,
) : ViewModel() {
    private val key: String = checkNotNull(savedState.get<String>("key"))
    private val month: YearMonth = savedState.get<String>("month")?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.now()
    private val currency: String = savedState.get<String>("currency") ?: "RWF"

    val state: StateFlow<CategoryUiState> = combine(analytics.ledger.filterNotNull(), analytics.budgets) { book, budgets ->
        CategoryStateBuilder.build(book, budgets, key, month, currency, LocalDate.now())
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
fun CategoryScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: CategoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CategoryContent(state, onBack, onOpenTransaction, viewModel::setBudget, viewModel::removeBudget)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryContent(
    state: CategoryUiState,
    onBack: () -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    onSetBudget: (Long) -> Unit = {},
    onRemoveBudget: () -> Unit = {},
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    var editing by remember { mutableStateOf(false) }
    val category = state.category
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar(category?.name ?: "", onBack = onBack, scrollBehavior = scroll, subtitle = state.month.format(MONTH)) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            if (category == null) return@LazyColumn
            item("header") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryAvatar(category, size = 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                if (state.month == state.currentMonth) "This month so far" else state.month.format(MONTH),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            AmountText(state.totalMinor, state.currency, style = MaterialTheme.typography.headlineLarge, currencyScale = 0.55f)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(comparisonText(state), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.history.any { it.second > 0 }) {
                        Spacer(Modifier.height(18.dp))
                        MonthBars(state.history, state.currency)
                    }
                    state.averageMinor?.takeIf { it > 0 }?.let { average ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "On average ${moneyText(average, state.currency)} a month over the last three months.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (state.canBudget) {
                item("budget") {
                    val budget = state.budget
                    AppCard(Modifier.padding(horizontal = ScreenPadding), onClick = { editing = true }) {
                        if (budget == null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                HueAvatar(AppIcons.PieChart, Hue.YELLOW, size = 40.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Set a budget for ${category.name}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        state.suggestedBudgetMinor?.let { "About ${roughMoneyText(it, "RWF")} a month would suit your spending." }
                                            ?: "Get a warning before you spend too much here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                FilledTonalButton(onClick = { editing = true }) { Text("Set") }
                            }
                        } else {
                            SectionHeader("Monthly budget", action = "Edit", onAction = { editing = true })
                            Spacer(Modifier.height(10.dp))
                            Meter(budget.used, budget.state)
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${moneyText(budget.spentMinor, "RWF")} of ${moneyText(budget.limitMinor, "RWF")}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                BudgetStateLabel(budget.state)
                            }
                            Text(
                                when {
                                    budget.state == BudgetState.OVER -> "${moneyText(-budget.leftMinor, "RWF")} over"
                                    budget.daysLeft > 0 -> "${moneyText(budget.leftMinor, "RWF")} left · ${budget.daysLeft} days to go"
                                    else -> "${moneyText(budget.leftMinor, "RWF")} left"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (state.places.isNotEmpty()) {
                item("places") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader("Where you paid", Modifier.padding(horizontal = 20.dp))
                        Spacer(Modifier.height(4.dp))
                        state.places.take(5).forEach { PlaceRow(it, state.currency) }
                    }
                }
            }
            if (!state.loading && state.days.isEmpty()) {
                item("empty") {
                    EmptyState(AppIcons.ReceiptLong, "Nothing in ${state.month.format(MONTH)}", "Nothing went to ${category.name} this month.")
                }
            }
            state.days.forEach { day ->
                item("h-${day.date}") { DayHeader(day.title, day.spentMinor, state.currency) }
                item("d-${day.date}") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 6.dp)) {
                        day.items.forEach { item -> TransactionRow(item, onClick = { onOpenTransaction(item.id) }) }
                    }
                }
            }
        }
    }

    if (editing && category != null) {
        BudgetEditorSheet(
            category = category,
            currentMinor = state.budget?.limitMinor,
            suggestedMinor = state.suggestedBudgetMinor,
            averageMinor = state.averageMinor,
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

@Composable
private fun comparisonText(state: CategoryUiState): String {
    val count = if (state.count == 1) "1 payment" else "${state.count} payments"
    val previousName = state.month.minusMonths(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    if (state.previousMinor <= 0) return count
    val previous = moneyText(state.previousMinor, state.currency)
    if (state.month == state.currentMonth) return "$count · $previous in all of $previousName"
    val percent = ((state.totalMinor - state.previousMinor) * 100.0 / state.previousMinor).roundToInt()
    return when {
        kotlin.math.abs(percent) < 3 -> "$count · about the same as $previousName"
        percent > 0 -> "$count · $percent% more than $previousName"
        else -> "$count · ${-percent}% less than $previousName"
    }
}

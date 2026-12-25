package app.myfinance.ui.sort

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.Hue
import app.myfinance.parser.Direction
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.partOfCard
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** A payee the app could not put in a category, with what went to it. */
data class UnsortedPayee(
    val matchKey: String,
    val label: String,
    val count: Int,
    val totalMinor: Long,
    val currency: String,
    val lastDate: LocalDate,
)

data class SortUiState(val loading: Boolean = true, val payees: List<UnsortedPayee> = emptyList())

object SortStateBuilder {
    fun build(ledger: Ledger): SortUiState {
        val payees = ledger.rows
            .filter { it.categorized.source == CategorySource.UNSORTED && it.entity.direction == Direction.DEBIT && it.categorized.matchKey != null }
            .groupBy { it.categorized.matchKey!! }
            .map { (key, rows) ->
                val latest = rows.first()
                val currency = latest.inRwf.txn.currency
                UnsortedPayee(
                    matchKey = key,
                    label = TxText.title(latest.entity),
                    count = rows.size,
                    // One paid from both MoMo and Binance adds up in RWF.
                    totalMinor = rows.map { it.inRwf.txn }.filter { it.currency == currency }.sumOf { it.amountMinor },
                    currency = currency,
                    lastDate = latest.categorized.txn.date,
                )
            }
            .sortedWith(compareBy<UnsortedPayee> { it.currency != "RWF" }.thenByDescending { it.totalMinor })
        return SortUiState(loading = false, payees = payees)
    }
}

@HiltViewModel
class SortViewModel @Inject constructor(private val analytics: AnalyticsRepository) : ViewModel() {
    val state: StateFlow<SortUiState> = analytics.ledger.filterNotNull().map(SortStateBuilder::build)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SortUiState())

    fun sort(payee: UnsortedPayee, category: Category) {
        viewModelScope.launch { analytics.addRule(payee.matchKey, payee.label, category.key) }
    }

    fun undo(payee: UnsortedPayee) {
        viewModelScope.launch { analytics.removeRule(payee.matchKey) }
    }
}

@Composable
fun SortScreen(onBack: () -> Unit, viewModel: SortViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SortContent(state, onBack, viewModel::sort, viewModel::undo)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortContent(
    state: SortUiState,
    onBack: () -> Unit = {},
    onSort: (UnsortedPayee, Category) -> Unit = { _, _ -> },
    onUndo: (UnsortedPayee) -> Unit = {},
) {
    val list = rememberLazyListState()
    val scroll = rememberBarOver(list)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<UnsortedPayee?>(null) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Sort your spending", onBack = onBack, scrollBehavior = scroll) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            if (!state.loading && state.payees.isEmpty()) {
                item("done") {
                    EmptyState(
                        AppIcons.CheckCircle,
                        "Everything is sorted",
                        "Every payment has a category. A payee the app doesn't know yet shows up here.",
                    )
                }
                return@ArrivingList
            }
            if (state.payees.isNotEmpty()) {
                item("intro") {
                    Text(
                        "The app couldn't tell what these payees are. Pick a category once for each and all their payments, " +
                            "past and future, follow it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.arrives().padding(start = ScreenPadding + 4.dp, end = ScreenPadding + 4.dp, bottom = CardGap),
                    )
                }
                // Rows of their own, so one that has been sorted leaves and the others close up behind it.
                itemsIndexed(state.payees, key = { _, payee -> payee.matchKey + payee.currency }) { i, payee ->
                    Column(
                        Modifier.animateItem().arrives().padding(horizontal = ScreenPadding)
                            .partOfCard(first = i == 0, last = i == state.payees.lastIndex),
                    ) {
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp, end = 20.dp), color = AppTheme.colors.grid)
                        PayeeRow(payee, onClick = { picking = payee })
                    }
                }
            }
        }
    }

    picking?.let { payee ->
        CategoryPickerSheet(
            current = null,
            direction = Direction.DEBIT,
            payee = payee.label,
            title = "What is ${payee.label}?",
            forceEveryTime = true,
            onPick = { category, _ ->
                picking = null
                onSort(payee, category)
                scope.launch {
                    val result = snackbar.showSnackbar("${payee.label} is now ${category.name}", actionLabel = "Undo", withDismissAction = true)
                    if (result == SnackbarResult.ActionPerformed) onUndo(payee)
                }
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun PayeeRow(payee: UnsortedPayee, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(AppIcons.Storefront, Hue.GRAY, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(payee.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${if (payee.count == 1) "1 payment" else "${payee.count} payments"} · last ${Format.dayMonth(payee.lastDate)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        AmountText(payee.totalMinor, payee.currency, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f)
    }
}

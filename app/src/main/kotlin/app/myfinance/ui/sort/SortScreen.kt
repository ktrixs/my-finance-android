package app.myfinance.ui.sort

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.insights.Category
import app.myfinance.insights.Hue
import app.myfinance.insights.ShopNames
import app.myfinance.parser.Direction
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.PaymentRow
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.SortPills
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.asks
import app.myfinance.ui.components.toItem
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.Figures
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A payee the app could not put in a category, with what went to it. */
data class UnsortedPayee(
    val matchKey: String,
    val label: String,
    val count: Int,
    val totalMinor: Long,
    val currency: String,
    val lastDate: LocalDate,
    /** What it was most likely for, the likeliest first. */
    val likely: List<Category> = emptyList(),
    /** Its MoMoPay code, when another one here has the same name. */
    val code: String? = null,
)

data class SortUiState(
    val loading: Boolean = true,
    val payees: List<UnsortedPayee> = emptyList(),
    /** Payments that name nobody, such as one your bank sent no alert for. Each is sorted by itself. */
    val nameless: List<TxItem> = emptyList(),
)

object SortStateBuilder {
    /** Payments that name nobody and were [justFiled] are still here: the line that takes it back is under them. */
    fun build(ledger: Ledger, today: LocalDate, justFiled: Set<Long> = emptySet()): SortUiState {
        val payees = ledger.unsorted
            .mapNotNull { (key, rows) ->
                if (key == null) return@mapNotNull null
                val latest = rows.first()
                val currency = latest.inRwf.txn.currency
                UnsortedPayee(
                    matchKey = key,
                    label = TxText.title(latest.entity),
                    count = rows.size,
                    // One paid from both MoMo and Binance adds up in RWF.
                    totalMinor = rows.map { it.inRwf }.filter { it.txn.currency == currency }.sumOf { it.countsMinor },
                    currency = currency,
                    lastDate = latest.categorized.txn.date,
                    likely = ledger.likely.of(latest.inRwf),
                )
            }
            .sortedWith(compareBy<UnsortedPayee> { it.currency != "RWF" }.thenByDescending { it.totalMinor })
        val codes = ShopNames.codesOfNamesakes(payees.associate { it.matchKey to it.label })
        val nameless = ledger.rows.filter { it.categorized.matchKey == null && (it.unsorted || it.id in justFiled) }
        val asks = ledger.asks(nameless, today)
        return SortUiState(
            loading = false,
            payees = payees.map { it.copy(code = codes[it.matchKey]) },
            nameless = nameless.map { it.toItem(today).copy(ask = asks[it.id]) },
        )
    }
}

@HiltViewModel
class SortViewModel @Inject constructor(private val analytics: AnalyticsRepository, sorter: Sorter) : ViewModel() {
    val state: StateFlow<SortUiState> = combine(analytics.ledger.filterNotNull(), sorter.filed { it.unsorted }) { ledger, justFiled ->
        SortStateBuilder.build(ledger, LocalDate.now(), justFiled)
    }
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
fun SortScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: SortViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SortContent(state, onBack, viewModel::sort, viewModel::undo, onOpenTransaction)
}

@Composable
fun SortContent(
    state: SortUiState,
    onBack: () -> Unit = {},
    onSort: (UnsortedPayee, Category) -> Unit = { _, _ -> },
    onUndo: (UnsortedPayee) -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
) {
    val list = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<UnsortedPayee?>(null) }
    val sort = { payee: UnsortedPayee, category: Category ->
        onSort(payee, category)
        scope.launch {
            // The one before has had its time once the next is sorted.
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("${payee.label} is now ${category.name}", actionLabel = "Undo", withDismissAction = true)
            if (result == SnackbarResult.ActionPerformed) onUndo(payee)
        }
    }
    Scaffold(
        topBar = { AppTopBar("Sort your spending", onBack = onBack, over = list) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            if (!state.loading && state.payees.isEmpty() && state.nameless.isEmpty()) {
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
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.arrives().padding(horizontal = PageEdge).padding(bottom = 12.dp),
                    )
                }
                // Rows of their own, so one that has been sorted leaves and the others close up behind it.
                items(state.payees, key = { payee -> payee.matchKey + payee.currency }) { payee ->
                    Column(Modifier.animateItem().arrives()) {
                        PayeeRow(payee, onClick = { picking = payee })
                        SortPills(payee.likely, onPick = { sort(payee, it) }, onMore = { picking = payee })
                    }
                }
            }
            if (state.nameless.isNotEmpty()) {
                item("nameless") { PartTitle("Payments without a name", Modifier.arrives().padding(bottom = 4.dp), subtitle = "Only you can say what they were for.") }
                items(state.nameless, key = { it.id }) { item ->
                    PaymentRow(item, onClick = { onOpenTransaction(item.id) }, Modifier.animateItem().arrives())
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
            likely = payee.likely,
            onPick = { category, _ ->
                picking = null
                sort(payee, category)
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun PayeeRow(payee: UnsortedPayee, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = PageEdge, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(AppIcons.Storefront, Hue.GRAY)
        Spacer(Modifier.width(14.dp))
        WordsAndEnd(end = { AmountText(payee.totalMinor, payee.currency, style = Figures.row, tabular = true, currencyScale = 0.72f) }) {
            RowName(payee.label)
            Text(
                listOfNotNull(
                    payee.code?.let { "Code $it" },
                    if (payee.count == 1) "1 payment" else "${payee.count} payments",
                    "last ${Format.dayMonth(payee.lastDate)}",
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

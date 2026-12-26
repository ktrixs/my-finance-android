package app.myfinance.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.parser.Wallet
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.transactionDays
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class ActivityViewModel @Inject constructor(analytics: AnalyticsRepository, ledger: LedgerRepository) : ViewModel() {
    private val _query = MutableStateFlow("")

    /** What is typed in the search box, as typed. The list follows it a moment later. */
    val query: StateFlow<String> = _query.asStateFlow()
    private val wallet = MutableStateFlow(WalletFilter.ALL)
    private val flow = MutableStateFlow(FlowFilter.ALL)

    val state: StateFlow<ActivityUiState> = combine(
        analytics.ledger.filterNotNull(),
        ledger.wallets,
        _query.debounce(150),
        wallet,
        flow,
    ) { book, wallets, q, w, f -> ActivityStateBuilder.build(book, wallets, q, w, f, LocalDate.now()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityUiState())

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setWallet(value: WalletFilter) {
        wallet.value = value
    }

    fun setFlow(value: FlowFilter) {
        flow.value = value
    }

    /** All of one account, or of every account: whatever was searched for before is out of the way. */
    fun showAllOf(account: Wallet?) {
        wallet.value = WalletFilter.of(account)
        flow.value = FlowFilter.ALL
        setQuery("")
    }
}

@Composable
fun ActivityScreen(onOpenTransaction: (Long) -> Unit, onAddBinance: () -> Unit, viewModel: ActivityViewModel = hiltViewModel()) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    val query by viewModel.query.collectAsStateWithLifecycle()
    ActivityContent(
        state = state,
        query = query,
        onQuery = viewModel::setQuery,
        onWallet = viewModel::setWallet,
        onFlow = viewModel::setFlow,
        onOpenTransaction = onOpenTransaction,
        onAddBinance = onAddBinance,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityContent(
    state: ActivityUiState,
    query: String,
    onQuery: (String) -> Unit = {},
    onWallet: (WalletFilter) -> Unit = {},
    onFlow: (FlowFilter) -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    onAddBinance: () -> Unit = {},
) {
    val list = rememberTabListState(Tab.ACTIVITY)
    val scroll = rememberBarOver(list)
    // Another account or another kind of money, chosen on Home, is another list: it starts at its top.
    val chosen = state.wallet to state.flow
    var listed by remember { mutableStateOf(chosen) }
    LaunchedEffect(chosen) {
        if (chosen != listed && list.firstVisibleItemIndex >= FILTERS) list.scrollToItem(0)
        listed = chosen
    }
    // The button is wide at the top and on the way back up, and makes room while you read down the list.
    val wide by remember { derivedStateOf { list.firstVisibleItemIndex == 0 || list.lastScrolledBackward } }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Activity", scrollBehavior = scroll) },
        floatingActionButton = {
            if (state.binanceShown) {
                ExtendedFloatingActionButton(
                    onClick = onAddBinance,
                    icon = { Icon(AppIcons.CurrencyExchange, contentDescription = null) },
                    text = { Text("Binance") },
                    expanded = wide,
                    modifier = Modifier.padding(bottom = LocalBarRoom.current).opensNext(28.dp),
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 96.dp),
            gap = 0.dp,
        ) {
            item("search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = { Text("Search payees, notes, amounts", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                    // Only when there is something to clear: an empty place for it would cut the hint short.
                    trailingIcon = if (query.isEmpty()) null else ({
                        IconButton(onClick = { onQuery("") }) { Icon(AppIcons.Close, contentDescription = "Clear search") }
                    }),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = AppTheme.colors.card,
                        focusedContainerColor = AppTheme.colors.card,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 4.dp),
                )
            }
            item("flow") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(FlowFilter.entries) { f -> ChoicePill(f.label, f == state.flow, onClick = { onFlow(f) }) }
                }
            }
            if (state.walletFilters.size > 1) {
                item("wallets") {
                    LazyRow(
                        contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.walletFilters) { w -> ChoicePill(w.label, w == state.wallet, onClick = { onWallet(w) }, company = w.types?.first()?.let(Company::of)) }
                    }
                }
            }
            if (state.searching && state.count > 0) {
                item("totals") {
                    val parts = buildList {
                        add(if (state.count == 1) "1 transaction" else "${state.count} transactions")
                        if (state.outMinor > 0) add("out ${moneyText(state.outMinor, "RWF")}")
                        if (state.inMinor > 0) add("in ${moneyText(state.inMinor, "RWF")}")
                    }
                    Text(
                        parts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = ScreenPadding + 4.dp, vertical = 4.dp),
                    )
                }
            }
            if (!state.loading && state.days.isEmpty()) {
                item("empty") {
                    if (state.searching) {
                        EmptyState(AppIcons.Search, "No matches", "Try another word, or clear the filters.")
                    } else {
                        EmptyState(AppIcons.ReceiptLong, "Nothing here yet", "Your MoMo SMS and bank alerts show up here as they arrive.")
                    }
                }
            }
            transactionDays(state.days, "RWF", onOpenTransaction)
        }
    }
}

/** The search field and the two rows of filters, at the top of the list. As long as one of them is in sight, the list stays where it is. */
private const val FILTERS = 3

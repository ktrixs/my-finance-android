package app.myfinance.ui.activity

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.LedgerRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.example.FirstDay
import app.myfinance.ingest.AccountsCheck
import app.myfinance.ingest.AccountsNews
import app.myfinance.insights.Hue
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CheckWords
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.canCheck
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberLabels
import app.myfinance.ui.components.transactionDays
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.rememberSunRise
import app.myfinance.ui.motion.PullDown
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.motion.pullsDown
import app.myfinance.ui.motion.rememberPullDown
import app.myfinance.ui.motion.under
import app.myfinance.ui.payee.PayeeLink
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.sort.Sorter
import app.myfinance.ui.system.rememberNotifyAccess
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
@HiltViewModel
class ActivityViewModel @Inject constructor(
    firstDay: FirstDay,
    ledger: LedgerRepository,
    private val sorter: Sorter,
    private val settings: SettingsRepository,
    private val accounts: AccountsCheck,
) : ViewModel() {
    /** What there is to say about [check]. */
    val news: StateFlow<AccountsNews?> = accounts.news

    /** Asks every account for what is new there. */
    fun check() = accounts.ask()

    private val _query = MutableStateFlow("")

    /** What is typed in the search box, as typed. The list follows it a moment later. */
    val query: StateFlow<String> = _query.asStateFlow()
    private val wallet = MutableStateFlow(WalletFilter.ALL)
    private val flow = MutableStateFlow(FlowFilter.ALL)

    val state: StateFlow<ActivityUiState> = combine(
        firstDay.ledger,
        ledger.wallets,
        _query.debounce(150),
        combine(wallet, flow, ::Pair),
        sorter.filed { it.unsorted },
    ) { book, wallets, q, (w, f), justFiled -> ActivityStateBuilder.build(book, wallets, q, w, f, LocalDate.now(), justFiled) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityUiState())

    /** Whether you are to be asked in a notification what a payment was for. */
    val asks: StateFlow<Boolean> = settings.settings.map { it.askWhatFor }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun dontAsk() {
        viewModelScope.launch { settings.setAskWhatFor(false) }
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setWallet(value: WalletFilter) {
        wallet.value = value
    }

    fun setFlow(value: FlowFilter) {
        // Another list, as good as another page.
        sorter.turnPage()
        flow.value = value
    }

    /** All of one account, or of every account: whatever was searched for before is out of the way. */
    fun showAllOf(account: Wallet?) {
        wallet.value = WalletFilter.of(account)
        flow.value = FlowFilter.ALL
        setQuery("")
    }

    /** Everything that has no category yet. */
    fun showToSort() {
        showAllOf(null)
        flow.value = FlowFilter.TO_SORT
    }
}

@Composable
fun ActivityScreen(
    onOpenTransaction: (Long) -> Unit,
    onOpenPayee: (String) -> Unit,
    onAddBinance: () -> Unit,
    viewModel: ActivityViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val asks by viewModel.asks.collectAsStateWithLifecycle()
    val news by viewModel.news.collectAsStateWithLifecycle()
    val notify = rememberNotifyAccess {}
    ActivityContent(
        state = state,
        query = query,
        onQuery = viewModel::setQuery,
        onWallet = viewModel::setWallet,
        onFlow = viewModel::setFlow,
        onOpenTransaction = onOpenTransaction,
        onOpenPayee = onOpenPayee,
        onAddBinance = onAddBinance,
        onLetAsk = if (asks && !notify.can) ({ notify.ask() }) else null,
        onDontAsk = viewModel::dontAsk,
        onCheck = viewModel::check,
        news = news,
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
    onOpenPayee: (String) -> Unit = {},
    onAddBinance: () -> Unit = {},
    /** Lets the app ask in a notification what a payment was for; null once it may, or when it isn't to. */
    onLetAsk: (() -> Unit)? = null,
    onDontAsk: () -> Unit = {},
    /** Asks every account for what is new there, and what there is to say about that. */
    onCheck: () -> Unit = {},
    news: AccountsNews? = null,
) {
    val list = rememberTabListState(Tab.ACTIVITY)
    val pull = rememberPullDown(list, busy = news != null, onLetGo = onCheck)
    val scroll = rememberBarOver(list)
    val scope = rememberCoroutineScope()
    // Another account or another kind of money, chosen on Home, is another list: it starts at its top.
    val chosen = state.wallet to state.flow
    var listed by remember { mutableStateOf(chosen) }
    LaunchedEffect(chosen) {
        if (chosen != listed && list.firstVisibleItemIndex > 0) list.scrollToItem(0)
        listed = chosen
    }
    Scaffold(
        modifier = Modifier.pullsDown(pull).nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TabTopBar("Activity", scroll, list, actions = {
                if (state.example) ExamplePill()
                if (state.binanceShown) CircleIconButton(AppIcons.Plus, "Add a Binance entry", onAddBinance)
            })
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp).under(pull),
            gap = 0.dp,
        ) {
            item("days") {
                LastDaysPart(
                    state,
                    above = padding.calculateTopPadding(),
                    pull,
                    news,
                    onCheck,
                    onDay = { day ->
                        val before = state.days.indexOfFirst { it.date == day.date }
                        if (before >= 0) scope.launch {
                            val first = list.layoutInfo.totalItemsCount - state.days.sumOf { it.items.size + 1 }
                            list.animateScrollToItem(first + state.days.take(before).sumOf { it.items.size + 1 })
                        }
                    },
                ) {
                    SearchField(query, onQuery)
                    Filters(state, onFlow, onWallet)
                }
            }
            items(state.names, key = { "name-" + it.payee }) { NameRow(it, onClick = { onOpenPayee(it.payee) }, Modifier.animateItem()) }
            if (state.searching && state.count > 0) {
                item("totals") {
                    val parts = if (state.flow == FlowFilter.TO_SORT && state.toSort == 0) listOf("Everything is sorted") else buildList {
                        add(if (state.count == 1) "1 transaction" else "${state.count} transactions")
                        if (state.outMinor > 0) add("out ${moneyText(state.outMinor, "RWF")}")
                        if (state.inMinor > 0) add("in ${moneyText(state.inMinor, "RWF")}")
                    }
                    // The rows add up to it, once it is known which of them are in it.
                    val grey = state.someUncounted && parts.size > 1
                    Text(
                        parts.joinToString(" · ") + if (grey) ". What is grey isn't counted." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.muted,
                        modifier = Modifier.padding(horizontal = PageEdge).padding(top = 10.dp),
                    )
                }
            }
            if (state.flow == FlowFilter.TO_SORT && state.toSort > 0 && onLetAsk != null) {
                item("ask") {
                    NoticeCard(
                        "Be asked as soon as you pay",
                        "In a notification with the likeliest categories, so that sorting a payment takes one tap. Android has to allow that first.",
                        action = "Allow notifications",
                        onAction = onLetAsk,
                        modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 14.dp).animateItem(),
                        icon = AppIcons.BellRinging,
                        hue = Hue.YELLOW,
                        refusal = "No thanks",
                        onRefuse = onDontAsk,
                    )
                }
            }
            if (!state.loading && state.days.isEmpty()) {
                item("empty") {
                    if (state.flow == FlowFilter.TO_SORT && query.isBlank()) {
                        EmptyState(AppIcons.CheckCircle, "Everything is sorted", "A payment to someone the app doesn't know yet waits here until you say what it was for.")
                    } else if (state.searching) {
                        EmptyState(AppIcons.Search, "No matches", "Try another word, or clear the filters.")
                    } else {
                        EmptyState(AppIcons.Receipt, "Nothing here yet", "Your MoMo SMS and bank alerts show up here as they arrive.")
                    }
                }
            }
            transactionDays(state.days, "RWF", onOpenTransaction)
        }
    }
}

/**
 * What to look for, on the sky over the last two weeks as peaks. A tap on one of them goes to its day in the list. As on
 * Home, a finger that draws the page down brings the sun up, and has every account asked for what is new.
 */
@Composable
private fun LastDaysPart(
    state: ActivityUiState,
    above: Dp,
    pull: PullDown,
    news: AccountsNews?,
    onCheck: () -> Unit,
    onDay: (DaySum) -> Unit,
    looksFor: @Composable () -> Unit,
) {
    val peaks = rememberDayPeaks(state.lastDays)
    val colors = AppTheme.colors
    val labels = rememberLabels()
    val what = when (state.flow) {
        FlowFilter.IN -> "Came in over"
        FlowFilter.MOVES -> "Moved in"
        else -> "Out in"
    } + " the last ${ActivityStateBuilder.LAST_DAYS} days"
    val sum = state.lastDays.sumOf { it.minor }
    val rise = rememberSunRise(pull, goesOn = news is AccountsNews.Asking)
    LandPart(
        above,
        PeaksLand.HIGH,
        scenery = { density, size, top -> PeaksLand(density, size, top, peaks, colors, labels, rise) },
        hills = if (state.lastDays.isEmpty()) Modifier else with(peaks) { Modifier.goesTo("$what, ${moneyText(sum, "RWF")}, day by day", onDay) },
        pull = pull,
        between = { CheckWords(pull, news) },
    ) {
        looksFor()
        Row(Modifier.fillMaxWidth().padding(horizontal = PageEdge).padding(top = 4.dp).canCheck(onCheck), verticalAlignment = Alignment.CenterVertically) {
            Text(
                peaks.read?.let { Format.dayHeader(it.date, state.lastDays.last().date) } ?: what,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (state.lastDays.isNotEmpty()) RollingAmount(peaks.read?.minor ?: sum, "RWF", style = Figures.row, showCurrency = false, atEnd = true, quick = peaks.read != null)
        }
    }
}

/** A shop or a person that is looked for by name. */
@Composable
private fun NameRow(link: PayeeLink, onClick: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().opensNext().clickable(onClick = onClick).padding(horizontal = PageEdge, vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Initials(link.name, link.category.hue)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        RowName(link.name)
        Text(moneyWords(link.inShort), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
    }
    Spacer(Modifier.width(10.dp))
    Icon(AppIcons.CaretRight, contentDescription = null, tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) = AppTextField(
    value = query,
    onValueChange = onQuery,
    hint = "Search payees, notes, amounts",
    leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
    // Only when there is something to clear: an empty place for it would cut the hint short.
    trailingIcon = if (query.isEmpty()) null else ({
        IconButton(onClick = { onQuery("") }) { Icon(AppIcons.Close, contentDescription = "Clear search") }
    }),
    singleLine = true,
    shape = CircleShape,
    modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding).padding(top = 4.dp),
)

/** Which way the money went and which account it was on, in one row. Without any of them chosen everything is listed; another tap lets go of one. */
@Composable
private fun Filters(state: ActivityUiState, onFlow: (FlowFilter) -> Unit, onWallet: (WalletFilter) -> Unit) {
    val row = rememberLazyListState()
    val wallets = state.walletFilters - WalletFilter.ALL
    val sorting = state.flow == FlowFilter.TO_SORT
    // Only while there is something to sort, or until you let go of it.
    val asks = state.toSort > 0 || sorting
    // One that was chosen on another page may be further along the row than can be seen.
    val chosen = wallets.indexOf(state.wallet)
    LaunchedEffect(chosen) {
        val at = (if (asks) 1 else 0) + WAYS.size + chosen
        if (chosen >= 0 && row.layoutInfo.visibleItemsInfo.none { it.index == at && it.offset + it.size <= row.layoutInfo.viewportEndOffset }) row.animateScrollToItem(at)
    }
    LazyRow(
        state = row,
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (asks) {
            item("to-sort") {
                val name = if (state.toSort > 0) "${FlowFilter.TO_SORT.label}: ${state.toSort}" else FlowFilter.TO_SORT.label
                ChoicePill(name, sorting, onClick = { onFlow(FlowFilter.TO_SORT) }, Modifier.animateItem(), onClear = { onFlow(FlowFilter.ALL) })
            }
        }
        items(WAYS) { flow -> ChoicePill(flow.label, flow == state.flow, onClick = { onFlow(flow) }, onClear = { onFlow(FlowFilter.ALL) }) }
        items(wallets) { w -> ChoicePill(w.label, w == state.wallet, onClick = { onWallet(w) }, company = w.types?.first()?.let(Company::of), onClear = { onWallet(WalletFilter.ALL) }) }
        item { ChoicePill(FlowFilter.MOVES.label, state.flow == FlowFilter.MOVES, onClick = { onFlow(FlowFilter.MOVES) }, onClear = { onFlow(FlowFilter.ALL) }) }
    }
}

private val WAYS = listOf(FlowFilter.OUT, FlowFilter.IN)

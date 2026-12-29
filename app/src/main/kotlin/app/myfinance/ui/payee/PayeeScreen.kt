package app.myfinance.ui.payee

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.example.FirstDay
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction
import app.myfinance.ui.Format
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.BOX_EDGE
import app.myfinance.ui.components.BOX_MARK
import app.myfinance.ui.components.BoxLine
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.LocalSorting
import app.myfinance.ui.components.LogoTile
import app.myfinance.ui.components.MonthBars
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PageLead
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.RankBar
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.SortHere
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.sort.Sorter
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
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
class PayeeViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val analytics: AnalyticsRepository,
    firstDay: FirstDay,
    private val sorter: Sorter,
) : ViewModel() {
    private val payee: String = checkNotNull(savedState.get<String>("key"))
    private val asked: YearMonth? = savedState.get<String>("month")?.let(::monthOf)
    private val currency: String = savedState.get<String>("currency") ?: LedgerRow.RWF

    val state: StateFlow<PayeeUiState> = combine(
        firstDay.ledger, savedState.getStateFlow<String?>(PICKED, null), sorter.filed { true },
    ) { ledger, picked, justFiled ->
        PayeeStateBuilder.build(ledger, payee, LocalDate.now(), asked, picked?.let(::monthOf), currency, justFiled)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PayeeUiState())

    fun pick(month: YearMonth) {
        savedState[PICKED] = month.toString()
    }

    /** Files everything there under [category], now and from now on. */
    fun file(category: Category) {
        state.value.filedBy?.let { sorter.file(it, category) }
    }

    fun settle(loan: LoanSum, amountMinor: Long) {
        viewModelScope.launch { analytics.settleLoan(loan.key, loan.name, loan.currency, amountMinor) }
    }

    fun undoSettlement(id: Long) {
        viewModelScope.launch { analytics.removeSettlement(id) }
    }

    private companion object {
        const val PICKED = "picked"

        fun monthOf(text: String): YearMonth? = runCatching { YearMonth.parse(text) }.getOrNull()
    }
}

/** What can be done on the page of a shop or a person. */
@Stable
class PayeeActions(
    val onBack: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    /** Pays whoever got the payment of this id again. */
    val onPayAgain: (Long) -> Unit = {},
    /** Pays back what you owe on the loan of this key. */
    val onPayBack: (String) -> Unit = {},
    val onMonth: (YearMonth) -> Unit = {},
    val onFile: (Category) -> Unit = {},
    val onSettle: (LoanSum, Long) -> Unit = { _, _ -> },
    val onUndoSettlement: (Long) -> Unit = {},
)

@Composable
fun PayeeScreen(
    onBack: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onPayAgain: (Long) -> Unit,
    onPayBack: (String) -> Unit,
    viewModel: PayeeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = remember(viewModel) {
        PayeeActions(
            onBack, onOpenTransaction, onPayAgain, onPayBack, viewModel::pick, viewModel::file, viewModel::settle, viewModel::undoSettlement,
        )
    }
    PayeeContent(state, actions)
}

/** Everything with one shop or person: what it came to this month and in the months before, how often, and every payment. */
@Composable
fun PayeeContent(state: PayeeUiState, actions: PayeeActions = PayeeActions()) {
    val list = rememberLazyListState()
    var settling by remember { mutableStateOf<LoanSum?>(null) }
    var filing by remember { mutableStateOf(false) }
    Scaffold(
        topBar = { AppTopBar(state.name, onBack = actions.onBack, over = list, subtitle = state.known, actions = { if (state.example) ExamplePill(Modifier.padding(start = 8.dp)) }) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            if (state.loading) return@ArrivingList
            if (state.nothing) {
                item("empty") { EmptyState(AppIcons.Receipt, "Nothing here any more", "What was here is no longer in your lists.") }
                return@ArrivingList
            }
            val loan = state.loan
            item("lead") { if (loan != null) LoanLead(loan, state.today) else MonthLead(state, actions.onMonth) }
            item("next") { WhatNext(state, actions, onSettle = { settling = loan }, onFile = { filing = true }, Modifier.animateItem()) }
            state.asks?.let { asks -> item("asks") { AsksPart(asks, state.entries.size, Modifier.animateItem()) } }
            // What is lent comes first, and what else went to them after it.
            if (loan != null && state.months.isNotEmpty()) item("months") { MonthPart(state, actions.onMonth) }
            item("all") {
                PartTitle(if (state.person) "Everything between you" else "Every payment", Modifier.arrives().padding(bottom = 6.dp), subtitle = inAll(state))
            }
            items(state.entries, key = { it.txnId ?: "settled-${it.settlementId}" }) { entry ->
                EntryRow(entry, actions.onOpenTransaction, actions.onUndoSettlement, Modifier.animateItem().arrives())
            }
        }
    }

    if (filing) {
        CategoryPickerSheet(
            current = state.category,
            direction = if (state.paysYou) Direction.CREDIT else Direction.DEBIT,
            payee = state.name,
            forceEveryTime = true,
            onPick = { category, _ ->
                filing = false
                actions.onFile(category)
            },
            onDismiss = { filing = false },
        )
    }
    settling?.let { loan ->
        SettleDialog(
            loan,
            onDismiss = { settling = null },
            onSettle = { amount ->
                settling = null
                actions.onSettle(loan, amount)
            },
        )
    }
}

/** What one of you owes the other, and how much of it is back. */
@Composable
private fun LoanLead(loan: LoanSum, today: LocalDate) = PageLead(
    AppIcons.Handshake,
    Categories.LOANS.hue,
    title = when {
        loan.balanceMinor > 0 -> "Owes you"
        loan.balanceMinor < 0 -> "You owe"
        else -> "All paid back"
    },
    figure = { RollingAmount(if (loan.balanceMinor == 0L) loan.lentMinor else abs(loan.balanceMinor), loan.currency, style = MaterialTheme.typography.displayLarge) },
) {
    val since = "Since ${Format.dayHeader(loan.since, today).let { if (it == "Today" || it == "Yesterday") it.lowercase() else it }}"
    val lent = moneyText(loan.lentMinor, loan.currency)
    val back = moneyText(loan.backMinor, loan.currency)
    Text(
        when {
            loan.balanceMinor == 0L -> "$since you ${if (loan.youLent) "lent" else "borrowed"} this, and all of it is back."
            loan.backMinor == 0L -> "$since. Nothing is back yet."
            loan.youLent -> "$since. $back of $lent is back."
            else -> "$since. You paid back $back of $lent."
        },
        style = MaterialTheme.typography.bodyLarge,
        color = AppTheme.colors.muted,
    )
    RankBar(loan.backMinor.toFloat() / loan.lentMinor.coerceAtLeast(1), Modifier.padding(top = 16.dp, bottom = 4.dp), height = 14.dp, track = true)
}

/** What a month there came to, next to the months around it. */
@Composable
private fun MonthLead(state: PayeeUiState, onMonth: (YearMonth) -> Unit) = PageLead(
    when {
        state.person -> AppIcons.Person
        state.shop && state.category != Categories.BETTING -> AppIcons.Storefront
        else -> categoryIcon(state.category)
    },
    state.category.hue,
    title = monthTitle(state),
    figure = { MonthFigure(state) },
) { AboutMonth(state, onMonth) }

/** The same under a loan, which comes first. */
@Composable
private fun MonthPart(state: PayeeUiState, onMonth: (YearMonth) -> Unit) = PagePart(monthTitle(state)) {
    Column(Modifier.padding(horizontal = PageEdge)) {
        MonthFigure(state)
        AboutMonth(state, onMonth)
    }
}

@Composable
private fun MonthFigure(state: PayeeUiState) {
    // A betting company can give back more than it got.
    val ahead = state.shown.minor < 0
    RollingAmount(abs(state.shown.minor), state.currency, style = MaterialTheme.typography.displayLarge, signed = ahead)
}

@Composable
private fun AboutMonth(state: PayeeUiState, onMonth: (YearMonth) -> Unit) {
    Text(
        monthWords(state),
        style = MaterialTheme.typography.bodyLarge,
        color = AppTheme.colors.muted,
        // There is less to say of the months before this one, but the bars stay where they are.
        minLines = if (state.months.isNotEmpty() && state.usualMinor != null) 2 else 1,
    )
    if (state.months.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        MonthBars(
            state.months,
            state.currency,
            height = 118.dp,
            chosen = state.months.indexOfFirst { it.first == state.month },
            onPick = { onMonth(state.months[it].first) },
        )
    }
}

/** "In December so far", "Sent in November", "Paid to you in December 2025", "In all". */
private fun monthTitle(state: PayeeUiState): String {
    val what = when {
        state.shown.minor < 0 -> "Ahead"
        state.paysYou -> if (state.person) "Sent to you" else "Paid to you"
        state.person -> "Sent"
        else -> null
    }
    val month = state.month
    val name = month?.month?.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val whenever = when {
        month == null -> "in all"
        month == YearMonth.from(state.today) -> "in $name so far"
        month.year == state.today.year -> "in $name"
        else -> "in $name ${month.year}"
    }
    return listOfNotNull(what, whenever).joinToString(" ").replaceFirstChar { it.uppercase() }
}

/**
 * "3 payments, every Saturday. Usually about 15,600 RWF. 2,000 RWF came back and is taken off.", and "You sent them
 * 5,000 RWF." of who pays you.
 */
@Composable
private fun monthWords(state: PayeeUiState): String {
    val shown = state.shown
    // How it is now says nothing about a month from before.
    val now = state.month == null || state.month == YearMonth.from(state.today)
    val allBack = shown.times == 0 && shown.backMinor > 0
    val payments = when {
        allBack && state.category != Categories.BETTING -> "All you ${if (state.person) "sent" else "paid"} came back"
        shown.times == 0 -> if (state.paysYou) "Nothing came" else "Nothing paid"
        shown.times == 1 -> "1 payment"
        else -> "${shown.times} payments"
    }
    val usual = state.usualMinor?.takeIf { now && shown.times > 0 }
    return listOfNotNull(
        listOfNotNull(payments, state.rhythm.takeIf { now && shown.times > 0 }).joinToString(", "),
        usual?.let { if (state.sameEachTime) "Always ${moneyText(it, state.currency)}" else "Usually about ${roughMoneyText(it, state.currency)}" },
        shown.backMinor.takeIf { it > 0 }?.let { "${moneyText(it, state.currency)} came back" + if (allBack) "" else " and is taken off" },
        when {
            shown.wentOutMinor > 0 -> "You ${if (state.person) "sent" else "paid"} them ${moneyText(shown.wentOutMinor, state.currency)}"
            shown.cameInMinor == 0L -> null
            else -> "They sent you ${moneyText(shown.cameInMinor, state.currency)}"
        },
    ).joinToString(" ") { "$it." }
}

/** "25 since July, 382,900 RWF in all", and between people "12 since July. You sent 85,000 RWF, they sent 60,000 RWF." */
@Composable
private fun inAll(state: PayeeUiState): String {
    val since = "${state.entries.size} ${PayeeStateBuilder.since(state.since ?: state.today, state.today)}"
    return when {
        state.person && state.outMinor > 0 && state.inMinor > 0 ->
            "$since. You sent ${moneyText(state.outMinor, state.currency)}, they sent ${moneyText(state.inMinor, state.currency)}."
        state.person -> maxOf(state.outMinor, state.inMinor).takeIf { it > 0 }?.let { "$since, ${moneyText(it, state.currency)} in all" } ?: since
        state.ever.minor > 0 -> "$since, ${moneyText(state.ever.minor, state.currency)} in all"
        else -> since
    }
}

/** Pay there again, say that a loan is back, or file everything there under something. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatNext(state: PayeeUiState, actions: PayeeActions, onSettle: () -> Unit, onFile: () -> Unit, modifier: Modifier = Modifier) {
    val loan = state.loan?.takeIf { it.balanceMinor != 0L }
    FlowRow(modifier.arrives().padding(horizontal = ScreenPadding).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val again = state.payAgain
        val paidLast = state.payAgainId
        if (loan != null && loan.balanceMinor < 0 && loan.currency == LedgerRow.RWF) {
            SmallButton("Pay back", { actions.onPayBack(loan.key) }, icon = AppIcons.PaperPlane, strong = true)
        } else if (again != null && paidLast != null) {
            SmallButton(if (state.person) "Send money" else again, { actions.onPayAgain(paidLast) }, icon = AppIcons.PaperPlane, strong = true)
        }
        if (loan != null) SmallButton("Paid back in cash", onSettle, icon = AppIcons.Banknote)
        // While it is asked about below, that is where to say it.
        if (state.filedBy != null && state.asks == null) SmallButton(filedAs(state), onFile, icon = AppIcons.Tag)
    }
}

private fun filedAs(state: PayeeUiState): String = when {
    state.always && state.category.type == CategoryType.LOAN -> "Always a loan"
    state.always -> "Always ${state.category.name}"
    state.guess -> "${state.category.name}, a guess"
    else -> state.category.name
}

/** What everything there was for, asked once for all of it, and what came of the answer. */
@Composable
private fun AsksPart(item: TxItem, payments: Int, modifier: Modifier = Modifier) {
    val sorting = LocalSorting.current
    val filed = sorting.filed(item.id)?.takeIf { !it.takenBack }
    val category = filed?.category ?: item.category
    AppCard(modifier.padding(horizontal = ScreenPadding).padding(top = 12.dp).fillMaxWidth(), contentPadding = PaddingValues(BOX_EDGE)) {
        BoxLine(
            if (filed != null) category.name else "What was it for?",
            when {
                filed != null -> null
                payments > 1 -> "One answer goes for all $payments, and for the next ones"
                else -> "Your answer goes for the next ones too"
            },
            mark = { CategoryAvatar(category, size = BOX_MARK) },
        )
        SortHere(item, Modifier.padding(top = 6.dp), onMore = { sorting.onMore(item) })
    }
}

@Composable
private fun EntryRow(entry: PayeeEntry, onOpen: (Long) -> Unit, onUndo: (Long) -> Unit, modifier: Modifier = Modifier) {
    val muted = AppTheme.colors.muted
    val moneyIn = entry.txnId != null && entry.signedMinor > 0
    Row(
        modifier.fillMaxWidth()
            .then(if (entry.txnId != null) Modifier.opensNext().clickable { onOpen(entry.txnId) } else Modifier)
            .padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WordsAndEnd(
            end = {
                AmountText(
                    entry.signedMinor,
                    entry.currency,
                    style = Figures.row,
                    color = if (entry.cancelled) muted else if (moneyIn) AppTheme.colors.moneyIn else Color.Unspecified,
                    signed = entry.txnId != null,
                    showCurrency = entry.currency != LedgerRow.RWF,
                )
                entry.rwfMinor?.let { Text("≈ ${moneyText(it, LedgerRow.RWF)}", style = MaterialTheme.typography.bodySmall, color = muted) }
                entry.settlementId?.let { SmallButton("Undo", { onUndo(it) }) }
            },
        ) {
            RowName(entry.title)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val logo = entry.account?.let(Company::of)
                if (logo != null) {
                    LogoTile(logo, Modifier.semantics { entry.accountName?.let { contentDescription = it } }, size = 15.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    moneyWords(listOfNotNull(entry.accountName.takeIf { logo == null }, entry.under).joinToString(" · ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }
    }
}

/** Money that came back in cash, or that you let go. */
@Composable
private fun SettleDialog(loan: LoanSum, onDismiss: () -> Unit, onSettle: (Long) -> Unit) {
    val open = abs(loan.balanceMinor)
    var text by remember { mutableStateOf(Money.number(open, loan.currency).replace(",", "")) }
    val amount = settles(text, loan)
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settle with ${loan.name}") },
        text = {
            Column {
                Text(
                    if (loan.balanceMinor > 0) {
                        "For money ${loan.name} paid back in cash, or a loan you're letting go. It won't count as income or spending."
                    } else {
                        "For money you paid back in cash. It won't count as spending."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.muted,
                )
                Spacer(Modifier.height(12.dp))
                AppTextField(
                    value = text,
                    onValueChange = { text = it.take(16) },
                    label = { Text("Amount, ${loan.currency}") },
                    supportingText = { Text("Open: ${moneyText(open, loan.currency)}") },
                    isError = text.isNotBlank() && amount == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { SmallButton("Settle", onClick = { amount?.let(onSettle) }, strong = true, enabled = amount != null) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

/** How much of [loan] the typed [text] settles; null as long as it is no amount, or more than is open. */
internal fun settles(text: String, loan: LoanSum): Long? =
    Money.parseInput(text)?.let { runCatching { Money.toMinor(it, loan.currency) }.getOrNull() }?.takeIf { it in 1..abs(loan.balanceMinor) }

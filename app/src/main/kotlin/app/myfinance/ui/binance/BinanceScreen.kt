package app.myfinance.ui.binance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.BinanceRepository
import app.myfinance.data.BinanceState
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.db.isP2pOrder
import app.myfinance.ingest.binance.BinanceConnection
import app.myfinance.ingest.binance.BinanceScheduler
import app.myfinance.ingest.binance.CardEmails
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Hue
import app.myfinance.insights.RateSource
import app.myfinance.insights.UsdtBuy
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.NoteButton
import app.myfinance.ui.components.NoteHead
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.Pattern
import app.myfinance.ui.components.PictureButton
import app.myfinance.ui.components.PrintedNote
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.linesOf
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.nameLines
import app.myfinance.ui.components.quietInk
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.components.roomBeside
import app.myfinance.ui.components.toItem
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One line of the Binance history: something you recorded, or a balance you read in the Binance app. */
@Immutable
sealed interface BinanceLine {
    val sortKey: Long

    data class Entry(val item: TxItem, override val sortKey: Long, val rwfMinor: Long?) : BinanceLine

    data class Check(val id: Long, val usdtMinor: Long, val time: String, override val sortKey: Long) : BinanceLine
}

data class BinanceUiState(
    val loading: Boolean = true,
    val usdtMinor: Long = 0,
    /** The balance in RWF at the rate; null without one. */
    val rwfMinor: Long? = null,
    /** "1 USDT = 1,459.85 RWF". */
    val rateText: String? = null,
    /** "From your buy on 19 Dec" or "You typed it today". */
    val rateSource: String? = null,
    val rate: BigDecimal? = null,
    /** "You checked it today 22:10 · 2 entries since" or "Adds up the 5 entries you recorded". */
    val freshness: String = "",
    val hasAnything: Boolean = false,
    /** Payments filed under Savings & crypto with no USDT recorded for them. */
    val waiting: List<TxItem> = emptyList(),
    /** What moved this month, by what it counts as. */
    val month: List<MoveLine> = emptyList(),
    val cards: CardEmailsUi = CardEmailsUi(),
    val history: List<BinanceLine> = emptyList(),
    /** Binance is connected with a read-only key, so it updates itself. */
    val connected: Boolean = false,
    /** A sync is running now. */
    val syncing: Boolean = false,
    /** "Funding 280.12 · Spot 8.80": what the last sync read, wallet by wallet. */
    val walletsLine: String? = null,
    /** Why the last sync failed, until one works. */
    val syncError: String? = null,
    /** "The last sync read 12 P2P orders: 11 went with a MoMo or I&M payment." */
    val syncInfo: String? = null,
    /** What else the last sync couldn't read, and why. */
    val movesError: String? = null,
    /** P2P buys read from Binance with no payment found for them. */
    val unmatched: List<TxItem> = emptyList(),
)

object BinanceUi {
    fun build(state: BinanceState, today: LocalDate, syncing: Boolean = false): BinanceUiState {
        val rate = state.rate
        val balance = state.balance
        val link = state.link
        val freshness = when {
            balance.check != null -> {
                val since = balance.entriesSince
                val check = balance.check!!
                (if (check.synced) "Synced with Binance " else "You checked it ") + HomeStateBuilder.asOfLocal(check.at, today) +
                    if (since == 0) "" else " · $since ${if (since == 1) "entry" else "entries"} since"
            }
            link != null && link.lastSyncAt == null && link.error == null -> "Reading your Binance…"
            balance.entriesSince > 0 -> "Adds up the ${balance.entriesSince} ${if (balance.entriesSince == 1) "entry" else "entries"} you recorded"
            else -> "Update it with what the Binance app shows"
        }
        val rateSource = rate?.let {
            val base = when (it.source) {
                RateSource.YOUR_BUY -> "From your buy"
                RateSource.P2P -> "From your P2P order"
                RateSource.TYPED -> "You set it"
            }
            it.at?.let { at -> "$base ${dayWords(at.toLocalDate(), today)}" } ?: base
        }
        val buysByUsdtTx = state.buys.associateBy { it.usdtTxId }
        val entries = state.entries.map { row ->
            val item = row.toItem(today, within = Wallet.BINANCE)
            val buy = buysByUsdtTx[row.id]
            BinanceLine.Entry(
                item = when {
                    buy != null -> item.copy(subtitle = "Paid ${Money.format(buy.rwfMinor, "RWF")} from ${walletWord(buy.paidFrom)}")
                    row.entity.isP2pOrder -> p2pItem(row, today)
                    else -> item
                },
                sortKey = row.entity.occurredAt,
                rwfMinor = rate?.let { BinanceBook.toRwf(row.entity.amountMinor, it) },
            )
        }
        val syncInfo = link?.orders?.takeIf { it > 0 }?.let { orders ->
            val matched = link.matched ?: 0
            "The last sync read $orders P2P ${if (orders == 1) "order" else "orders"}: " +
                when (matched) {
                    orders -> if (orders == 1) "it went with a MoMo or I&M payment." else "all went with a MoMo or I&M payment."
                    0 -> "none went with a MoMo or I&M payment."
                    else -> "$matched went with a MoMo or I&M payment."
                }
        }
        val checks = state.checks.map { check ->
            BinanceLine.Check(
                id = check.id,
                usdtMinor = check.balanceMinor,
                time = HomeStateBuilder.asOfLocal(check.at, today).replaceFirstChar { it.uppercase() },
                sortKey = check.at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            )
        }
        return BinanceUiState(
            loading = false,
            usdtMinor = balance.usdtMinor,
            rwfMinor = state.rwfMinor,
            rateText = rate?.let { "1 USDT = " + rateNumber(it.rwfPerUsdt) + " RWF" },
            rateSource = rateSource,
            rate = rate?.rwfPerUsdt,
            freshness = freshness,
            hasAnything = state.entries.isNotEmpty() || state.checks.isNotEmpty(),
            waiting = state.waiting.map { it.toItem(today) },
            month = BinanceMonth.lines(state, YearMonth.from(today)),
            cards = CardEmailsUi.of(state, today),
            history = (entries + checks).sortedByDescending { it.sortKey },
            connected = link != null,
            syncing = syncing && link != null,
            walletsLine = link?.wallets?.takeIf { it.isNotEmpty() }?.entries?.take(4)
                ?.joinToString(" · ") { (name, minor) -> "$name ${Money.number(minor.roundToCents(), BinanceBook.CURRENCY)}" },
            syncError = link?.error,
            syncInfo = syncInfo,
            movesError = link?.movesError,
            unmatched = state.unmatched.map { p2pItem(it, today) },
        )
    }

    /** A P2P order read from Binance shows what it cost: "Paid 87,600 RWF, 1,460 RWF per USDT". */
    private fun p2pItem(row: LedgerRow, today: LocalDate): TxItem =
        row.toItem(today).let { item -> row.entity.description?.let { item.copy(subtitle = it) } ?: item }

    /** USDT to the cent, for the wallet list: 280.123456 shows as 280.12. */
    private fun Long.roundToCents(): Long = Math.round(this / 10_000.0) * 10_000

    /** "today", "yesterday" or "on 19 Dec". */
    fun dayWords(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> "on " + Format.dayMonth(day).unbroken()
    }

    fun walletWord(type: Wallet) = when (type) {
        Wallet.IM_BANK -> "I&M"
        else -> "MoMo"
    }

    /** "1,459.85", or "1,460" for a whole number. */
    fun rateNumber(rate: BigDecimal): String {
        val scaled = rate.setScale(2, RoundingMode.HALF_UP)
        val whole = scaled.stripTrailingZeros().scale() <= 0
        return java.text.DecimalFormat(if (whole) "#,##0" else "#,##0.00", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(scaled)
    }
}

@HiltViewModel
class BinanceViewModel @Inject constructor(
    private val binance: BinanceRepository,
    private val connection: BinanceConnection,
    private val cardEmails: CardEmails,
    scheduler: BinanceScheduler,
) : ViewModel() {
    val state: StateFlow<BinanceUiState> = combine(binance.state.filterNotNull(), scheduler.syncing) { b, syncing ->
        BinanceUi.build(b, LocalDate.now(), syncing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BinanceUiState())

    fun syncNow() = connection.syncNow()

    fun readCardEmails(on: Boolean) {
        viewModelScope.launch { cardEmails.turn(on) }
    }

    /** Saves what the Binance app shows now. Returns an error to show, or null. */
    fun checkBalance(text: String): String? {
        val amount = text.replace(",", "").trim().toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
            ?: return "Type the USDT the Binance app shows, such as 350.25."
        viewModelScope.launch { binance.checkBalance(amount) }
        return null
    }

    /** Saves the rate you typed. Returns an error to show, or null. */
    fun setRate(text: String): String? {
        val rate = Money.parseInput(text) ?: return "Type what 1 USDT costs in RWF, such as 1,460."
        if (rate < BigDecimal(100) || rate > BigDecimal(100_000)) return "That looks off: 1 USDT is usually between 1,000 and 2,000 RWF."
        viewModelScope.launch { binance.setRate(rate) }
        return null
    }

    fun removeCheck(id: Long) {
        viewModelScope.launch { binance.removeCheck(id) }
    }

    fun undoBuy(buy: UsdtBuy) {
        viewModelScope.launch { binance.undoBuy(buy) }
    }
}

/** What the Binance screen can open. */
data class BinanceActions(
    val onBack: () -> Unit = {},
    val onBuy: (paymentId: Long?) -> Unit = {},
    val onAdd: (EntryType?) -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onConnect: () -> Unit = {},
    /** Pick the MoMo or I&M payment for a P2P buy read from Binance. */
    val onPickPayment: (usdtTxId: Long) -> Unit = {},
    val onConnectGmail: () -> Unit = {},
)

@Composable
fun BinanceScreen(actions: BinanceActions, viewModel: BinanceViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editBalance by remember { mutableStateOf(false) }
    var editRate by remember { mutableStateOf(false) }
    var removeCheck by remember { mutableStateOf<Long?>(null) }
    BinanceContent(
        state,
        actions,
        onUpdateBalance = { editBalance = true },
        onEditRate = { editRate = true },
        onCheckClick = { removeCheck = it },
        onSyncNow = viewModel::syncNow,
        onCardEmails = viewModel::readCardEmails,
    )
    if (editBalance) {
        NumberDialog(
            title = "Update your balance",
            fields = { value, onValue, error -> BalanceFields(value, onValue, error) },
            confirm = "Save",
            onDismiss = { editBalance = false },
            onSave = { text -> viewModel.checkBalance(text).also { if (it == null) editBalance = false } },
        )
    }
    if (editRate) {
        NumberDialog(
            title = "USDT rate",
            fields = { value, onValue, error -> RateFields(value, onValue, error, state.rateSource) },
            confirm = "Save",
            initial = state.rate?.let { BinanceUi.rateNumber(it).replace(",", "") }.orEmpty(),
            onDismiss = { editRate = false },
            onSave = { text -> viewModel.setRate(text).also { if (it == null) editRate = false } },
        )
    }
    removeCheck?.let { id ->
        AppDialog(
            onDismissRequest = { removeCheck = null },
            title = { Text("Remove this balance check?") },
            text = { Text("The balance goes back to the check before it, plus what you recorded since.") },
            confirmButton = {
                SmallButton("Remove", onClick = {
                    viewModel.removeCheck(id)
                    removeCheck = null
                }, strong = true)
            },
            dismissButton = { SmallButton("Keep", onClick = { removeCheck = null }) },
        )
    }
}

@Composable
fun BinanceContent(
    state: BinanceUiState,
    actions: BinanceActions,
    onUpdateBalance: () -> Unit = {},
    onEditRate: () -> Unit = {},
    onCheckClick: (Long) -> Unit = {},
    onSyncNow: () -> Unit = {},
    onCardEmails: (Boolean) -> Unit = {},
) {
    val list = rememberLazyListState()
    val noteGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    Scaffold(
        topBar = {
            // The note says what the page is about, until it is scrolled away.
            AppTopBar(
                title = if (noteGone) "Binance" else "",
                subtitle = state.usdtMinor.takeIf { noteGone }?.let { moneyText(it, BinanceBook.CURRENCY) },
                onBack = actions.onBack,
                over = list,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item("hero") {
                BalanceNote(state, if (state.connected) onSyncNow else onUpdateBalance, Modifier.padding(horizontal = ScreenPadding))
            }
            state.syncError?.let { error ->
                item("sync-error") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding).fillMaxWidth()) {
                        StatusLine(false, error)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallButton("Try again", onSyncNow, enabled = !state.syncing, strong = true)
                            SmallButton("Change key", actions.onConnect)
                        }
                    }
                }
            }
            item("actions") {
                QuickActions(
                    listOf(
                        QuickAction(AppIcons.PiggyBank, "Bought USDT", Hue.AQUA) { actions.onBuy(null) },
                        QuickAction(AppIcons.CreditCard, "Spent", Hue.ORANGE) { actions.onAdd(EntryType.SPENT) },
                        QuickAction(AppIcons.ArrowOut, "Sold", Hue.BLUE) { actions.onAdd(EntryType.MOVED_OUT) },
                        QuickAction(AppIcons.Dots, "More", Hue.GRAY) { actions.onAdd(null) },
                    ),
                    Modifier.padding(horizontal = 8.dp).padding(top = 6.dp),
                )
            }
            if (!state.connected) {
                item("connect") { ConnectCard(actions.onConnect, Modifier.padding(horizontal = ScreenPadding)) }
            }
            // An offer near the top until it is taken; afterwards it stands with the other things to look up.
            if (!state.loading && !state.cards.on) {
                item("card-emails") { CardEmailsCard(state.cards, onCardEmails, actions.onConnectGmail, Modifier.padding(horizontal = ScreenPadding)) }
            }
            if (state.unmatched.isNotEmpty()) {
                item("unmatched") {
                    PagePart(
                        "Which payment paid for these?",
                        subtitle = "P2P buys from Binance with no MoMo or I&M payment of that amount near them. Tap one to pick it.",
                    ) {
                        state.unmatched.forEach { item -> TransactionRow(item, onClick = { actions.onPickPayment(item.id) }) }
                    }
                }
            }
            if (state.waiting.isNotEmpty()) {
                item("waiting") {
                    PagePart("Did these buy USDT?", subtitle = "Filed under Savings & crypto, with no USDT recorded. Tap one to add what you got.") {
                        state.waiting.forEach { item -> TransactionRow(item, onClick = { actions.onBuy(item.id) }) }
                    }
                }
            }
            if (state.month.isNotEmpty()) {
                item("month") { BinanceMonthPart(state.month) }
            }
            item("rate") { RateCard(state, onEditRate, Modifier.padding(horizontal = ScreenPadding)) }
            if (state.cards.on) {
                item("card-emails") { CardEmailsCard(state.cards, onCardEmails, actions.onConnectGmail, Modifier.padding(horizontal = ScreenPadding)) }
            }
            item("history") {
                PagePart(
                    "History",
                    subtitle = state.syncInfo
                        ?: if (state.connected) "What Binance told the app, and what you recorded" else "What you recorded, and the balances you checked",
                ) {
                    state.movesError?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = PageEdge).padding(bottom = 8.dp),
                        )
                    }
                    if (state.history.isEmpty()) {
                        Text(
                            "Nothing yet. Start with your balance: tap Update balance and type the USDT the Binance app shows.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = PageEdge),
                        )
                    }
                    state.history.forEach { line ->
                        when (line) {
                            is BinanceLine.Entry -> TransactionRow(line.item, onClick = { actions.onOpenTransaction(line.item.id) })
                            is BinanceLine.Check -> CheckRow(line, onClick = { onCheckClick(line.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun amountOrDots(minor: Long, currency: String): String =
    if (LocalHideAmounts.current) "•••" else Money.format(minor, currency)

/** Offers to let Binance update itself, for a wallet still typed in by hand. */
@Composable
private fun ConnectCard(onConnect: () -> Unit, modifier: Modifier = Modifier) = NoticeCard(
    "Let Binance update itself",
    "Connect a read-only key: your balance, P2P buys, transfers and Binance Pay come in by themselves.",
    "Connect",
    onConnect,
    modifier,
    icon = AppIcons.Repeat,
    hue = Hue.ORANGE,
)

/** The balance in USDT, what it is worth in RWF, and how fresh it is, on Binance's note. */
@Composable
private fun BalanceNote(state: BinanceUiState, onUpdateBalance: () -> Unit, modifier: Modifier = Modifier) {
    val note = AppTheme.colors.binance
    PrintedNote(note, Pattern.CHEVRONS, modifier) {
        NoteHead("Binance", state.freshness, Wallet.BINANCE, note, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        RollingAmount(state.usdtMinor.takeIf { !state.loading }, BinanceBook.CURRENCY, color = note.ink, currencyScale = 0.4f)
        val worth = when {
            state.rwfMinor != null -> "≈ ${amountOrDots(state.rwfMinor, "RWF")}"
            state.usdtMinor != 0L -> "Set the USDT rate to see it in RWF"
            else -> null
        }
        worth?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = note.ink) }
        state.walletsLine?.let {
            Spacer(Modifier.height(2.dp))
            Text(
                if (LocalHideAmounts.current) "•••" else it,
                style = MaterialTheme.typography.bodySmall,
                color = note.quietInk(),
            )
        }
        Spacer(Modifier.height(16.dp))
        NoteButton(
            when {
                state.syncing -> "Syncing…"
                state.connected -> "Sync now"
                else -> "Update balance"
            },
            onUpdateBalance,
            note,
            icon = AppIcons.Repeat,
            enabled = !state.syncing,
        )
    }
}

private data class QuickAction(val icon: ImageVector, val label: String, val hue: Hue, val onClick: () -> Unit)

/** The things you record most, one tap each; your balance has its own button above. */
@Composable
private fun QuickActions(items: List<QuickAction>, modifier: Modifier = Modifier) {
    val style = rememberFitting(linesOf(items.map { it.label }), MaterialTheme.typography.labelMedium, roomBeside(items.size))
    Row(modifier.fillMaxWidth().arrives()) {
        items.forEach { action ->
            PictureButton(
                onClick = action.onClick,
                picture = { HueAvatar(action.icon, action.hue, size = 54.dp) },
                modifier = Modifier.weight(1f),
            ) { Text(action.label, style = style, textAlign = TextAlign.Center, maxLines = nameLines()) }
        }
    }
}

/** The rate the RWF figures use, where it comes from, and a way to change it. */
@Composable
private fun RateCard(state: BinanceUiState, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier, onClick = onEdit, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.DollarCircle, Hue.YELLOW)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(state.rateText ?: "No USDT rate yet", style = MaterialTheme.typography.titleSmall)
                Text(
                    state.rateSource?.let { "$it. " + if (state.connected) "Each sync updates it." else "Your next buy updates it." }
                        ?: "Type what 1 USDT costs you, or record a buy and the app works it out.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                AppIcons.CaretRight,
                contentDescription = if (state.rateText == null) "Set it" else "Change it",
                tint = AppTheme.colors.muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A balance you read in the Binance app. */
@Composable
private fun CheckRow(line: BinanceLine.Check, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = PageEdge, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(AppIcons.Check, Hue.GRAY)
        Spacer(Modifier.width(14.dp))
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        WordsAndEnd(
            end = {
                AmountText(line.usdtMinor, BinanceBook.CURRENCY, style = MaterialTheme.typography.bodyLarge, tabular = true, currencyScale = 0.75f)
                Text(line.time, style = MaterialTheme.typography.bodySmall, color = quiet)
            },
        ) {
            Text("Balance checked", style = MaterialTheme.typography.bodyLarge)
            Text("What the Binance app showed", style = MaterialTheme.typography.bodySmall, color = quiet)
        }
    }
}

/** A dialog with one number to type, shared by the balance and the rate. */
@Composable
private fun NumberDialog(
    title: String,
    fields: @Composable (String, (String) -> Unit, String?) -> Unit,
    confirm: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
    initial: String = "",
) {
    var value by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { fields(value, { value = it; error = null }, error) },
        confirmButton = { SmallButton(confirm, onClick = { error = onSave(value) }, enabled = value.isNotBlank(), strong = true) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

/** What the update-balance dialog holds. */
@Composable
fun BalanceFields(value: String, onValue: (String) -> Unit, error: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Open the Binance app and type the USDT it shows (Spot and Funding together). From now on the " +
                "balance starts from it, and what you record afterwards adds to it or takes from it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        AppTextField(
            value = value,
            onValueChange = onValue,
            label = { Text("USDT on Binance now") },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** What the rate dialog holds. */
@Composable
fun RateFields(value: String, onValue: (String) -> Unit, error: String?, source: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "What 1 USDT costs you in RWF, as on Binance P2P. It turns your USDT into RWF for your total. " +
                "Each buy you record sets it again.",
            style = MaterialTheme.typography.bodyMedium,
        )
        AppTextField(
            value = value,
            onValueChange = onValue,
            label = { Text("RWF for 1 USDT") },
            singleLine = true,
            isError = error != null,
            supportingText = (error ?: source)?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

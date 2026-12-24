package app.myfinance.ui.binance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.toItem
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.shines
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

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
            val item = row.toItem(today)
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
        else -> "on " + Format.dayMonth(day)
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
        AlertDialog(
            onDismissRequest = { removeCheck = null },
            title = { Text("Remove this balance check?") },
            text = { Text("The balance goes back to the check before it, plus what you recorded since.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeCheck(id)
                    removeCheck = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removeCheck = null }) { Text("Keep") } },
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
    Scaffold(
        topBar = {
            AppTopBar("Binance", subtitle = if (state.connected) "USDT, synced with Binance" else "USDT, typed in by you", onBack = actions.onBack)
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item("hero") {
                BinanceHero(state, if (state.connected) onSyncNow else onUpdateBalance, Modifier.padding(horizontal = ScreenPadding))
            }
            state.syncError?.let { error ->
                item("sync-error") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 6.dp)) {
                        StatusLine(false, error)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = actions.onConnect) { Text("Change key") }
                            TextButton(onClick = onSyncNow, enabled = !state.syncing) { Text("Try again") }
                        }
                    }
                }
            }
            item("actions") {
                QuickActions(
                    listOf(
                        QuickAction(AppIcons.Savings, "Bought USDT") { actions.onBuy(null) },
                        QuickAction(AppIcons.CreditCard, "Spent") { actions.onAdd(EntryType.SPENT) },
                        QuickAction(AppIcons.CallMade, "Sold") { actions.onAdd(EntryType.MOVED_OUT) },
                        QuickAction(AppIcons.MoreHoriz, "More") { actions.onAdd(null) },
                    ),
                    Modifier.padding(horizontal = ScreenPadding),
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
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader(
                            "Which payment paid for these?",
                            Modifier.padding(horizontal = 20.dp),
                            subtitle = "P2P buys from Binance with no MoMo or I&M payment of that amount near them. Tap one to pick it.",
                        )
                        Spacer(Modifier.height(4.dp))
                        state.unmatched.forEach { item -> TransactionRow(item, onClick = { actions.onPickPayment(item.id) }) }
                    }
                }
            }
            if (state.waiting.isNotEmpty()) {
                item("waiting") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader(
                            "Did these buy USDT?",
                            Modifier.padding(horizontal = 20.dp),
                            subtitle = "Filed under Savings & crypto, with no USDT recorded. Tap one to add what you got.",
                        )
                        Spacer(Modifier.height(4.dp))
                        state.waiting.forEach { item -> TransactionRow(item, onClick = { actions.onBuy(item.id) }) }
                    }
                }
            }
            if (state.month.isNotEmpty()) {
                item("month") { BinanceMonthCard(state.month, Modifier.padding(horizontal = ScreenPadding)) }
            }
            item("rate") { RateCard(state, onEditRate, Modifier.padding(horizontal = ScreenPadding)) }
            if (state.cards.on) {
                item("card-emails") { CardEmailsCard(state.cards, onCardEmails, actions.onConnectGmail, Modifier.padding(horizontal = ScreenPadding)) }
            }
            item("history") {
                AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                    SectionHeader(
                        "History",
                        Modifier.padding(horizontal = 20.dp),
                        subtitle = state.syncInfo
                            ?: if (state.connected) "What Binance told the app, and what you recorded" else "What you recorded, and the balances you checked",
                    )
                    state.movesError?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    if (state.history.isEmpty()) {
                        Text(
                            "Nothing yet. Start with your balance: tap Update balance and type the USDT the Binance app shows.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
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
private fun ConnectCard(onConnect: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier, onClick = onConnect) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Autorenew, Hue.ORANGE, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Let Binance update itself", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Connect a read-only key: your balance, P2P buys, transfers and Binance Pay come in by themselves.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text("Connect", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** The balance in USDT, what it is worth in RWF, and how fresh it is, on Binance's dark gold. */
@Composable
private fun BinanceHero(state: BinanceUiState, onUpdateBalance: () -> Unit, modifier: Modifier = Modifier) {
    val dark = AppTheme.colors.dark
    val start = if (dark) Color(0xFF2B2108) else Color(0xFF3A2C05)
    val end = if (dark) Color(0xFF4A3608) else Color(0xFF6B4E06)
    val muted = Color.White.copy(alpha = 0.74f)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(start, end)))
            .shines(once = !state.loading)
            .padding(20.dp),
    ) {
        Text("On Binance", style = MaterialTheme.typography.labelLarge, color = muted)
        Spacer(Modifier.height(2.dp))
        RollingAmount(state.usdtMinor.takeIf { !state.loading }, BinanceBook.CURRENCY, color = Color.White, currencyScale = 0.45f)
        val worth = when {
            state.rwfMinor != null -> "≈ ${amountOrDots(state.rwfMinor, "RWF")}"
            state.usdtMinor != 0L -> "Set the USDT rate to see it in RWF"
            else -> null
        }
        worth?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Color.White) }
        state.walletsLine?.let {
            Spacer(Modifier.height(4.dp))
            Text(if (LocalHideAmounts.current) "•••" else it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Text(state.freshness, style = MaterialTheme.typography.bodySmall, color = muted)
        Spacer(Modifier.height(14.dp))
        FilledTonalButton(
            onClick = onUpdateBalance,
            enabled = !state.syncing,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = Color.White,
                contentColor = start,
                disabledContainerColor = Color.White.copy(alpha = 0.7f),
                disabledContentColor = start,
            ),
        ) {
            Icon(AppIcons.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    state.syncing -> "Syncing…"
                    state.connected -> "Sync now"
                    else -> "Update balance"
                },
            )
        }
    }
}

private data class QuickAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** The things you record most, one tap each; your balance has its own button above. */
@Composable
private fun QuickActions(items: List<QuickAction>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { action ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(AppTheme.colors.card)
                    .clickable(onClick = action.onClick)
                    .padding(vertical = 14.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HueAvatar(action.icon, Hue.ORANGE, size = 40.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    action.label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The rate the RWF figures use, where it comes from, and a way to change it. */
@Composable
private fun RateCard(state: BinanceUiState, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier, onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.CurrencyExchange, Hue.ORANGE, size = 40.dp)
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
            Text(if (state.rateText == null) "Set" else "Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A balance you read in the Binance app. */
@Composable
private fun CheckRow(line: BinanceLine.Check, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(AppIcons.Check, Hue.GRAY, size = 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Balance checked", style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                "What the Binance app showed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountText(line.usdtMinor, BinanceBook.CURRENCY, style = MaterialTheme.typography.bodyLarge, tabular = true, currencyScale = 0.75f)
            Text(line.time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { fields(value, { value = it; error = null }, error) },
        confirmButton = { TextButton(onClick = { error = onSave(value) }, enabled = value.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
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
        OutlinedTextField(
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
        OutlinedTextField(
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

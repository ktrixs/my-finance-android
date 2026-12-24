package app.myfinance.ui.binance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.BinanceState
import app.myfinance.data.LedgerRepository
import app.myfinance.data.LedgerRow
import app.myfinance.data.ManualEntry
import app.myfinance.data.Money
import app.myfinance.data.db.isP2pOrder
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Categories
import app.myfinance.insights.Names
import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.moneyWords
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlin.math.abs

/** A MoMo or I&M payment that may have bought the USDT. */
@Immutable
data class PaymentChoice(
    val id: Long,
    val title: String,
    val subtitle: String,
    val rwfMinor: Long,
    val row: LedgerRow,
    /** Who it went to, for "payments to them always buy USDT"; null when the message names no one. */
    val payee: String?,
)

data class BuyForm(
    /** The payment chosen; [NOT_LINKED] for USDT bought another way, null before a choice. */
    val selected: Long? = null,
    val usdt: String = "",
    /** The USDT field still holds the app's suggestion, so a new choice may replace it. */
    val suggested: Boolean = true,
    val always: Boolean = false,
    val error: String? = null,
    val saving: Boolean = false,
)

/** USDT that came to Binance, read there, whose MoMo or I&M payment you are picking. */
@Immutable
data class LinkTarget(
    val id: Long,
    val usdtMinor: Long,
    /** "Today 10:32 · from CryptoKing". */
    val subtitle: String,
    /** "Paid 87,600 RWF, 1,460 RWF per USDT". */
    val details: String?,
    /** Bought on P2P, rather than sent to you some other way. */
    val p2p: Boolean = true,
)

data class BuyUiState(
    val payments: List<PaymentChoice> = emptyList(),
    val form: BuyForm = BuyForm(),
    val rate: BigDecimal? = null,
    /** Set when picking the payment for a buy Binance already told the app about: no USDT to type. */
    val linking: LinkTarget? = null,
) {
    val choice: PaymentChoice? get() = payments.firstOrNull { it.id == form.selected }

    /** The rate this buy works out at, from the payment and the USDT typed. */
    val impliedRate: BigDecimal?
        get() {
            val paid = choice?.rwfMinor ?: return null
            val got = Money.parseInput(form.usdt) ?: return null
            return BigDecimal(paid).divide(got, 2, RoundingMode.HALF_UP)
        }

    companion object {
        const val NOT_LINKED = -1L
    }
}

object BuyUi {
    fun choices(state: BinanceState, preselected: LedgerRow?, today: LocalDate): List<PaymentChoice> {
        val rows = (listOfNotNull(preselected) + state.payments).distinctBy { it.id }
        return rows.map { row ->
            val e = row.entity
            PaymentChoice(
                id = e.id,
                title = TxText.title(row),
                subtitle = Format.rowTime(e.occurredAt, e.utcOffsetSeconds, today) + " · " + row.wallet.displayName + " · " + TxText.categoryLabel(row),
                rwfMinor = e.amountMinor,
                row = row,
                payee = e.counterparty?.takeIf { it.isNotBlank() },
            )
        }
    }

    /** What USDT read from Binance shows while you pick its payment. */
    fun target(row: LedgerRow, today: LocalDate): LinkTarget {
        val e = row.entity
        val who = e.counterparty?.takeIf { it.isNotBlank() }?.let { " · from $it" }.orEmpty()
        return LinkTarget(
            id = e.id,
            usdtMinor = e.amountMinor,
            subtitle = Format.rowTime(e.occurredAt, e.utcOffsetSeconds, today).replaceFirstChar { it.uppercase() } + who,
            details = e.description,
            p2p = e.isP2pOrder,
        )
    }

    /** The USDT a payment buys at [rate], to start the field with. */
    fun suggestion(rwfMinor: Long, rate: BigDecimal?): String {
        if (rate == null || rate.signum() <= 0) return ""
        return BigDecimal(rwfMinor).divide(rate, 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}

@HiltViewModel
class BuyUsdtViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val binance: BinanceRepository,
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
) : ViewModel() {
    private val preselectedId: Long? = savedState.get<Long>("payment")?.takeIf { it > 0 }

    /** USDT read from Binance, when picking its payment rather than recording a buy. */
    private val linkingId: Long? = savedState.get<Long>("usdt")?.takeIf { it > 0 }
    private val form = MutableStateFlow(BuyForm(selected = preselectedId))

    val state: StateFlow<BuyUiState> = combine(binance.state.filterNotNull(), analytics.ledger.filterNotNull(), form) { b, book, f ->
        val today = LocalDate.now()
        val pre = preselectedId?.let { id -> book.rows.firstOrNull { it.id == id && it.entity.conversionId == null } }
        val linking = linkingId?.let { id -> book.rows.firstOrNull { it.id == id } }
        val payments = BuyUi.choices(b, pre, today).let { list ->
            // For a buy Binance told the app about, the payments nearest its time come first.
            if (linking == null) list else list.sortedBy { abs(it.row.entity.occurredAt - linking.entity.occurredAt) }
        }
        val choice = payments.firstOrNull { it.id == f.selected }
        // Start the USDT with what the payment buys at your rate; your own typing is never replaced.
        val filled = if (linking == null && f.suggested && choice != null && f.usdt.isEmpty()) {
            f.copy(usdt = BuyUi.suggestion(choice.rwfMinor, b.rate?.rwfPerUsdt))
        } else {
            f
        }
        BuyUiState(payments, filled, b.rate?.rwfPerUsdt, linking?.let { BuyUi.target(it, today) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BuyUiState(form = BuyForm(selected = preselectedId)))

    fun select(id: Long) = form.update { current ->
        val usdt = if (current.suggested) "" else current.usdt
        current.copy(selected = id, usdt = usdt, error = null, always = false)
    }

    fun setUsdt(value: String) = form.update { it.copy(usdt = value, suggested = value.isEmpty(), error = null) }

    fun setAlways(on: Boolean) = form.update { it.copy(always = on) }

    fun save(onDone: () -> Unit) {
        val s = state.value
        s.linking?.let { target -> return link(s, target, onDone) }
        val usdt = Money.parseInput(s.form.usdt) ?: return form.update { it.copy(error = "Type the USDT that arrived on Binance.") }
        val selected = s.form.selected ?: return form.update { it.copy(error = "Pick the payment that paid for it, or say it wasn't from MoMo or I&M.") }
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            if (selected == BuyUiState.NOT_LINKED) {
                ledger.addManual(
                    ManualEntry(
                        wallet = Wallet.BINANCE,
                        currency = BinanceBook.CURRENCY,
                        direction = Direction.CREDIT,
                        kind = TxKind.INTERNAL_TRANSFER,
                        amount = usdt,
                        fee = BigDecimal.ZERO,
                        description = "Bought USDT",
                        at = OffsetDateTime.now(),
                    ),
                )
            } else {
                val choice = s.choice
                binance.recordBuy(selected, usdt)
                val key = choice?.row?.categorized?.matchKey
                if (s.form.always && key != null) {
                    analytics.addRule(key, Names.display(choice.payee ?: key.substringAfter(':')), Categories.SAVINGS.key)
                }
            }
            onDone()
        }
    }

    /** Pairs USDT read from Binance with the payment you picked, or says none paid for it. */
    private fun link(s: BuyUiState, target: LinkTarget, onDone: () -> Unit) {
        val selected = s.form.selected ?: return form.update { it.copy(error = "Pick the payment that paid for it, or say it wasn't from MoMo or I&M.") }
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            if (selected == BuyUiState.NOT_LINKED) {
                binance.notPaidFromAccounts(target.id)
            } else {
                binance.linkPayment(target.id, selected)
                val choice = s.choice
                val key = choice?.row?.categorized?.matchKey
                if (s.form.always && key != null) {
                    analytics.addRule(key, Names.display(choice.payee ?: key.substringAfter(':')), Categories.SAVINGS.key)
                }
            }
            onDone()
        }
    }
}

@Composable
fun BuyUsdtScreen(onDone: () -> Unit, viewModel: BuyUsdtViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BuyUsdtContent(
        state,
        onBack = onDone,
        onSelect = viewModel::select,
        onUsdt = viewModel::setUsdt,
        onAlways = viewModel::setAlways,
        onSave = { viewModel.save(onDone) },
    )
}

@Composable
fun BuyUsdtContent(
    state: BuyUiState,
    onBack: () -> Unit,
    onSelect: (Long) -> Unit,
    onUsdt: (String) -> Unit,
    onAlways: (Boolean) -> Unit,
    onSave: () -> Unit,
) {
    val linking = state.linking
    Scaffold(
        topBar = {
            if (linking != null) {
                AppTopBar("Paid with", subtitle = if (linking.p2p) "A P2P buy from Binance" else "USDT that came to Binance", onBack = onBack)
            } else {
                AppTopBar("Bought USDT", subtitle = "Savings, not spending", onBack = onBack)
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = true,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            if (linking != null) {
                item("synced") { SyncedBuyCard(state, linking, onAlways, onSave) }
            } else {
                item("amount") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                        Text("USDT you got", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = state.form.usdt,
                            onValueChange = onUsdt,
                            label = { Text("USDT that arrived on Binance") },
                            singleLine = true,
                            isError = state.form.error != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val implied = state.impliedRate
                        val note = when {
                            state.form.error != null -> state.form.error
                            implied != null -> "That's 1 USDT = ${BinanceUi.rateNumber(implied)} RWF. It becomes your rate."
                            state.choice != null && state.rate == null -> "Type what arrived on Binance: the app works out your rate from it."
                            else -> null
                        }
                        note?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.form.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val payee = state.choice?.payee
                        if (payee != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.fillMaxWidth().clickable { onAlways(!state.form.always) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = state.form.always, onCheckedChange = onAlways)
                                Text(
                                    "Payments to ${Names.display(payee)} always buy USDT",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onSave, enabled = !state.form.saving, modifier = Modifier.fillMaxWidth()) { Text("Save the buy") }
                    }
                }
            }
            item("payments") {
                AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                    SectionHeader(
                        if (linking != null) "Payments near that time" else "Paid with",
                        Modifier.padding(horizontal = 20.dp),
                        subtitle = "The MoMo or I&M payment to the seller. It then counts as saved, not spent.",
                    )
                    Spacer(Modifier.height(4.dp))
                    state.payments.forEach { choice ->
                        PaymentRow(choice, selected = state.form.selected == choice.id, onClick = { onSelect(choice.id) })
                    }
                    NotLinkedRow(selected = state.form.selected == BuyUiState.NOT_LINKED, onClick = { onSelect(BuyUiState.NOT_LINKED) })
                }
            }
        }
    }
}

/** The USDT Binance told the app about, and the button that saves the payment you pick for it. */
@Composable
private fun SyncedBuyCard(state: BuyUiState, target: LinkTarget, onAlways: (Boolean) -> Unit, onSave: () -> Unit) {
    AppCard(Modifier.padding(horizontal = ScreenPadding)) {
        Text(if (target.p2p) "Bought on P2P" else "Came to Binance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AmountText(target.usdtMinor, BinanceBook.CURRENCY, style = MaterialTheme.typography.headlineSmall, currencyScale = 0.55f)
        Text(moneyWords(target.subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        target.details?.let { Text(moneyWords(it), style = MaterialTheme.typography.bodyMedium) }
        state.form.error?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        val payee = state.choice?.payee
        if (payee != null) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().clickable { onAlways(!state.form.always) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.form.always, onCheckedChange = onAlways)
                Text("Payments to ${Names.display(payee)} always buy USDT", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onSave, enabled = !state.form.saving && state.form.selected != null, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.form.selected == BuyUiState.NOT_LINKED) "Save: not from MoMo or I&M" else "Save the payment")
        }
    }
}

@Composable
private fun PaymentRow(choice: PaymentChoice, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 8.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        CategoryAvatar(choice.row.categorized.category, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(choice.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(choice.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        AmountText(-choice.rwfMinor, "RWF", style = MaterialTheme.typography.bodyLarge, signed = true, tabular = true, currencyScale = 0.7f)
    }
}

@Composable
private fun NotLinkedRow(selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 8.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text("Not paid from MoMo or I&M", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Cash, or money already on Binance: the USDT is just added",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

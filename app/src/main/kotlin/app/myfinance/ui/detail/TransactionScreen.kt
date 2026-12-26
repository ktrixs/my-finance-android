package app.myfinance.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.BinanceStateBuilder
import app.myfinance.data.LedgerRepository
import app.myfinance.data.LedgerRow
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.db.isP2pOrder
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Hue
import app.myfinance.insights.LoanAccount
import app.myfinance.insights.PersonNames
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.UsdtBuy
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PaymentMatch
import app.myfinance.pay.PaymentsRepository
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.binance.BinanceUi
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LabelValueRow
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.sourceText
import app.myfinance.ui.components.toItem
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.pay.PayText
import app.myfinance.ui.pay.TokenCard
import app.myfinance.ui.pay.TokenUi
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A transaction, its account, and (for accounts you show) the category it ended up in. */
data class TransactionDetail(
    val tx: TransactionEntity,
    val wallet: WalletEntity?,
    val row: LedgerRow?,
    /** For a loan: everything with that person. */
    val loan: LoanAccount? = null,
    /** People you have loans with, to pick from when naming who a loan is with. */
    val loanPeople: List<String> = emptyList(),
    /**
     * For a payment to or from a person: whether everything with them is a loan (someone you lend to).
     * Null when the other side isn't a person.
     */
    val alwaysLoan: Boolean? = null,
    /** The payment to make (school fees, a loan) this pays, if any. */
    val planned: PlannedPayment? = null,
    /** You linked it yourself, rather than the amount matching. */
    val plannedByYou: Boolean = false,
    /** Your payments to make, to link it to one. */
    val plannedOptions: List<PlannedPayment> = emptyList(),
    /** The USDT buy this is part of: the MoMo or I&M payment, or the USDT that arrived on Binance. */
    val buy: UsdtBuy? = null,
    /** A MoMo or I&M payment that could have bought USDT on Binance and isn't linked to any yet. */
    val canRecordBuy: Boolean = false,
    /** USDT that came to Binance, read there, with no MoMo or I&M payment paired with it. */
    val syncedBuyUnpaired: Boolean = false,
    /** The USDT side of [buy] was read from Binance rather than typed in. */
    val buySynced: Boolean = false,
    /** The way to pay it again; null for one that comes only once, and for what wasn't paid from MoMo. */
    val payAgain: PayRoute? = null,
    /** The electricity it bought. */
    val token: TokenUi? = null,
)

@HiltViewModel
class TransactionViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    private val binance: BinanceRepository,
    payments: PaymentsRepository,
) : ViewModel() {
    private val id: Long = checkNotNull(savedState.get<Long>("id"))

    val detail: StateFlow<TransactionDetail?> =
        combine(
            ledger.transaction(id), ledger.wallets, analytics.ledger, combine(analytics.rules, payments.saved, ::Pair), binance.state,
        ) { tx, wallets, book, (rules, saved), usdt ->
            tx?.let {
                val person = personName(it)
                val wallet = wallets.firstOrNull { w -> w.id == it.walletId }
                val row = book?.rows?.firstOrNull { r -> r.id == it.id }
                val buy = usdt?.buys?.firstOrNull { b -> it.id in b.paymentIds || b.usdtTxId == it.id }
                TransactionDetail(
                    tx = it,
                    wallet = wallet,
                    row = row,
                    loan = book?.loans?.accountFor(it.id),
                    loanPeople = book?.loans?.accounts.orEmpty().sortedByDescending { a -> a.lastAt }.map { a -> a.name }.distinct(),
                    alwaysLoan = person?.let { name ->
                        rules.any { r -> r.categoryKey == Categories.LOANS.key && PersonNames.nameOfRule(r.matchKey)?.let { n -> PersonNames.same(n, name) } == true }
                    },
                    planned = book?.planned?.paymentFor(it.id),
                    plannedByYou = book?.planned?.linkedByYou(it.id) == true,
                    plannedOptions = book?.planned?.payments.orEmpty(),
                    buy = buy,
                    canRecordBuy = row != null && BinanceStateBuilder.couldPayForUsdt(it, wallet?.type, row.categorized.category),
                    syncedBuyUnpaired = buy == null && BinanceStateBuilder.mayBeBought(it) && (it.conversionId == null || it.conversionId == it.id),
                    buySynced = buy != null && book?.rows?.firstOrNull { r -> r.id == buy.usdtTxId }?.entity?.source == SourceChannel.API,
                    payAgain = row?.categorized?.txn?.let(PaymentMatch::routesOf)?.firstOrNull(),
                    token = TokenUi.of(it, TokenUi.meters(saved)),
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Takes back the link between this payment and the USDT it bought: the USDT entry goes too. */
    fun undoBuy() {
        val buy = detail.value?.buy ?: return
        viewModelScope.launch { binance.undoBuy(buy) }
    }

    /** Everything to and from this payment's person is a loan, or no longer is. */
    fun setAlwaysLoan(on: Boolean) {
        val name = detail.value?.tx?.let(::personName) ?: return
        viewModelScope.launch { if (on) analytics.addLendPerson(name) else analytics.removeLendPerson(name) }
    }

    private companion object {
        val PERSON_TEMPLATES = setOf(
            Template.MOMO_P2P_SENT, Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO,
            Template.MOMO_BANK_TRANSFER, Template.IMBANK_EMAIL_ALERT,
        )

        /** The person on the other side, when it's a transfer between people. */
        fun personName(tx: TransactionEntity): String? =
            tx.counterparty?.takeIf { tx.template in PERSON_TEMPLATES && PersonNames.words(it).size >= 2 }
    }

    fun setCategory(category: Category, everyTime: Boolean) {
        val row = detail.value?.row ?: return
        viewModelScope.launch { analytics.setCategory(row, category.key, everyTime) }
    }

    fun setNote(note: String) {
        viewModelScope.launch { analytics.setNote(id, note) }
    }

    fun setLoanWith(name: String?) {
        viewModelScope.launch { analytics.setLoanWith(id, name) }
    }

    /** Links this transaction to a payment to make, or says it is none of them ([PlannedPayments.NONE]). */
    fun setPlanned(choice: Long) {
        viewModelScope.launch { analytics.setPlannedPayment(id, choice) }
    }

    fun remove(onDone: () -> Unit) {
        viewModelScope.launch {
            ledger.remove(id)
            onDone()
        }
    }
}

@Composable
fun TransactionScreen(
    onBack: () -> Unit,
    onOpenLoans: () -> Unit,
    onBoughtUsdt: (Long) -> Unit = {},
    onOpenBinance: () -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    onPickPayment: (Long) -> Unit = {},
    onPayAgain: (Long) -> Unit = {},
    viewModel: TransactionViewModel = hiltViewModel(),
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    TransactionContent(
        detail,
        onBack,
        viewModel::setCategory,
        viewModel::setNote,
        onRemove = { viewModel.remove(onBack) },
        onLoanWith = viewModel::setLoanWith,
        onOpenLoans = onOpenLoans,
        onAlwaysLoan = viewModel::setAlwaysLoan,
        onPlanned = viewModel::setPlanned,
        onBoughtUsdt = onBoughtUsdt,
        onOpenBinance = onOpenBinance,
        onOpenTransaction = onOpenTransaction,
        onUndoBuy = viewModel::undoBuy,
        onPickPayment = onPickPayment,
        onPayAgain = onPayAgain,
    )
}

/** One line of what is known about a transaction. The one that names an [account] of yours has its logo. */
private class Detail(val label: String, val value: String?, val account: Wallet? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionContent(
    detail: TransactionDetail?,
    onBack: () -> Unit = {},
    onCategory: (Category, Boolean) -> Unit = { _, _ -> },
    onNote: (String) -> Unit = {},
    onRemove: () -> Unit = {},
    onLoanWith: (String?) -> Unit = {},
    onOpenLoans: () -> Unit = {},
    onAlwaysLoan: (Boolean) -> Unit = {},
    onPlanned: (Long) -> Unit = {},
    onBoughtUsdt: (Long) -> Unit = {},
    onOpenBinance: () -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    onUndoBuy: () -> Unit = {},
    onPickPayment: (Long) -> Unit = {},
    onPayAgain: (Long) -> Unit = {},
    today: LocalDate = LocalDate.now(),
) {
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmUndoBuy by remember { mutableStateOf(false) }
    var pickingPlanned by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf(false) }
    var namingLoan by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AppTopBar("", onBack = onBack, actions = {
                if (detail != null) {
                    CircleIconButton(AppIcons.Delete, "Remove", { confirmRemove = true })
                }
            })
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val current = detail ?: return@Scaffold
        val tx = current.tx
        val row = current.row
        val moneyIn = tx.direction == Direction.CREDIT
        val category = row?.categorized?.category
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(bottom = 24.dp),
        ) {
            Column(Modifier.fillMaxWidth().arrives().padding(top = 4.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (category != null) CategoryAvatar(category, size = 64.dp) else HueAvatar(AppIcons.ReceiptLong, Hue.GRAY, size = 64.dp)
                Spacer(Modifier.height(14.dp))
                Text(row?.let(TxText::title) ?: TxText.title(tx), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                AmountText(
                    if (moneyIn) tx.amountMinor else -tx.amountMinor,
                    tx.currency,
                    style = MaterialTheme.typography.displaySmall,
                    signed = true,
                    currencyScale = 0.5f,
                    color = when {
                        category?.type == CategoryType.TRANSFER || category?.type == CategoryType.LOAN ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                        moneyIn -> AppTheme.colors.moneyIn
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                // What is on Binance counts in RWF, at the rate of its day.
                row?.toItem(today)?.rwfMinor?.let {
                    Text("≈ ${moneyText(it, LedgerRow.RWF)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    Format.shortDayTime(tx.occurredAt, tx.utcOffsetSeconds, today).let { if (it.startsWith("Today") || it.startsWith("Yesterday")) it else Format.dateTime(tx.occurredAt, tx.utcOffsetSeconds) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val fee = row?.feeMinor ?: tx.feeMinor
                if (fee > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (row != null && TxText.isInterest(row)) "${moneyText(fee, tx.currency)} of it was interest" else "+ ${moneyText(fee, tx.currency)} fee",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
                current.payAgain?.let(PayText::again)?.let { again ->
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onClick = { onPayAgain(tx.id) }, modifier = Modifier.opensNext(20.dp)) {
                        Icon(AppIcons.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(again)
                    }
                }
            }

            current.token?.let { TokenCard(it) }

            if (row != null && category != null) {
                AppCard(onClick = { picking = true }, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryAvatar(category, size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(category.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                sourceText(row.categorized.source, TxText.payee(tx)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(AppIcons.Edit, contentDescription = "Change category", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                    TxText.betting(row)?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(moneyWords(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (category?.type == CategoryType.LOAN && row != null) {
                LoanCard(
                    current.loan,
                    row.categorized.txn.id,
                    alwaysLoan = current.alwaysLoan.takeIf { tx.loanWith == null },
                    onOpenLoans = onOpenLoans,
                    onRename = { namingLoan = true },
                    onAlwaysLoan = onAlwaysLoan,
                )
            }

            current.buy?.let { buy ->
                BuyCard(
                    buy,
                    isPayment = tx.id in buy.paymentIds,
                    today = today,
                    onOpenOther = { onOpenTransaction(if (tx.id in buy.paymentIds) buy.usdtTxId else buy.paymentId) },
                    onOpenBinance = onOpenBinance,
                    onUndo = { confirmUndoBuy = true },
                )
            }
            if (current.buy == null && current.canRecordBuy) {
                RecordBuyCard(saved = category?.key == Categories.SAVINGS.key, onClick = { onBoughtUsdt(tx.id) })
            }
            if (current.syncedBuyUnpaired) {
                PickPaymentCard(p2p = tx.isP2pOrder, saidNone = tx.conversionId == tx.id, onClick = { onPickPayment(tx.id) })
            }

            if (tx.direction == Direction.DEBIT && category?.type != CategoryType.TRANSFER && (current.planned != null || current.plannedOptions.isNotEmpty())) {
                PlannedCard(current, onClick = { pickingPlanned = true })
            }

            AppCard(onClick = { editingNote = true }, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HueAvatar(AppIcons.EditNote, Hue.GRAY, size = 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Note", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            tx.note ?: "Add a note",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (tx.note == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            AppCard(contentPadding = PaddingValues(vertical = 8.dp)) {
                SelectionContainer {
                    Column {
                        val details = buildList {
                            add(Detail("Account", current.wallet?.displayName, account = current.wallet?.type))
                            add(Detail("When", Format.dateTime(tx.occurredAt, tx.utcOffsetSeconds)))
                            add(Detail("Kind", row?.let(TxText::kind) ?: TxText.kind(tx.kind)))
                            row?.let(TxText::fee)?.let { (label, text) -> add(Detail(label, moneyWords(text))) }
                            tx.balanceAfterMinor?.let { add(Detail("Balance after", moneyText(it, tx.currency))) }
                            tx.overdraftAvailableMinor?.let { add(Detail("Overdraft still available", moneyText(it, tx.currency))) }
                            add(Detail(if (moneyIn) "From" else "To", tx.counterparty))
                            add(Detail("Phone", tx.counterpartyPhone))
                            add(Detail("Bank", tx.counterpartyBank))
                            tx.counterpartyWallet?.let { add(Detail("Your other account", TxText.wallet(it), account = it)) }
                            add(Detail("Details", tx.description?.let { moneyWords(it) }))
                            add(Detail("Reference", tx.externalId))
                            add(Detail("Matching reference", tx.linkedExternalId?.takeIf { it != tx.externalId }))
                            tx.valueDate?.let { add(Detail("Value date", runCatching { Format.date(LocalDate.parse(it)) }.getOrDefault(it))) }
                            if (current.token == null) add(Detail("Token", tx.token))
                            add(Detail("Read from", TxText.source(tx.source, current.wallet?.type)))
                        }.filter { !it.value.isNullOrBlank() }
                        details.forEachIndexed { i, detail ->
                            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = AppTheme.colors.grid)
                            LabelValueRow(detail.label, detail.value!!, company = detail.account?.let(Company::of))
                        }
                    }
                }
            }
        }

        if (picking && row != null) {
            CategoryPickerSheet(
                current = category,
                direction = tx.direction,
                payee = row.categorized.matchKey?.let { TxText.payee(tx) },
                canAlwaysLoan = current.alwaysLoan != null && tx.loanWith == null,
                onPick = { picked, everyTime ->
                    picking = false
                    onCategory(picked, everyTime)
                    // Cash handed over, or a message that names no one: ask who the loan is with.
                    if (picked.type == CategoryType.LOAN && tx.loanWith == null &&
                        (tx.template == Template.MOMO_CASH_OUT || TxText.payee(tx) == null)
                    ) {
                        namingLoan = true
                    }
                },
                onDismiss = { picking = false },
            )
        }
        if (namingLoan) {
            LoanPersonDialog(
                current = tx.loanWith ?: current.loan?.name?.takeIf { tx.template != Template.MOMO_CASH_OUT }.orEmpty(),
                payee = TxText.payee(tx)?.takeIf { tx.template != Template.MOMO_CASH_OUT },
                people = current.loanPeople,
                onDismiss = { namingLoan = false },
                onSave = {
                    namingLoan = false
                    onLoanWith(it)
                },
            )
        }
        if (editingNote) {
            NoteDialog(tx.note.orEmpty(), onDismiss = { editingNote = false }, onSave = {
                editingNote = false
                onNote(it)
            })
        }
        if (pickingPlanned) {
            PlannedDialog(
                options = current.plannedOptions,
                current = current.planned?.id ?: tx.plannedPaymentId,
                onDismiss = { pickingPlanned = false },
                onPick = {
                    pickingPlanned = false
                    onPlanned(it)
                },
            )
        }
    }

    if (confirmUndoBuy) {
        AlertDialog(
            onDismissRequest = { confirmUndoBuy = false },
            title = { Text("Undo this buy?") },
            text = {
                Text(
                    if (detail?.buySynced == true) {
                        "The payment counts as it did before, under its own category. The USDT stays on Binance, as Binance reported it."
                    } else {
                        "The USDT entry is removed from Binance, and the payment counts as it did before, under its own category."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUndoBuy = false
                    onUndoBuy()
                }) { Text("Undo the buy") }
            },
            dismissButton = { TextButton(onClick = { confirmUndoBuy = false }) { Text("Keep it") } },
        )
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove this transaction?") },
            text = { Text("It disappears from your lists and totals. If the same alert arrives again it stays removed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

/** A MoMo or I&M payment and the USDT it bought on Binance, seen from either side. */
@Composable
private fun BuyCard(
    buy: UsdtBuy,
    isPayment: Boolean,
    today: LocalDate,
    onOpenOther: () -> Unit,
    onOpenBinance: () -> Unit,
    onUndo: () -> Unit,
) {
    val usdt = moneyText(buy.usdtMinor, BinanceBook.CURRENCY)
    val rwf = moneyText(buy.rwfMinor, "RWF")
    val paidWith = if (buy.paidFrom == Wallet.IM_BANK) "I&M" else "MoMo"
    AppCard(contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.CurrencyExchange, Hue.AQUA, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (isPayment) "Bought USDT on Binance" else "Paid with $paidWith",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(if (isPayment) usdt else rwf, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${BinanceUi.rateNumber(buy.rate)} RWF per USDT, ${BinanceUi.dayWords(buy.at.toLocalDate(), today)}. " +
                        if (isPayment) "It counts as saved, not spent." else "That payment counts as saved, not spent.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 40.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onUndo) { Text("Undo") }
            TextButton(onClick = onOpenOther) { Text(if (isPayment) "The USDT entry" else "The payment") }
            TextButton(onClick = onOpenBinance) { Text("Binance") }
        }
    }
}

/** Asks whether this payment bought USDT, for payments a Binance P2P seller could have been paid with. */
@Composable
private fun RecordBuyCard(saved: Boolean, onClick: () -> Unit) {
    AppCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.CurrencyExchange, Hue.AQUA, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Binance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Did this buy USDT?", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    if (saved) {
                        "Say how much USDT it bought, and your Binance balance and rate follow."
                    } else {
                        "Say how much USDT it bought: it counts as saved instead of spent, and adds to Binance."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** For USDT that came to Binance: which MoMo or I&M payment paid for it. A [p2p] buy was paid for; the rest may have been. */
@Composable
private fun PickPaymentCard(p2p: Boolean, saidNone: Boolean, onClick: () -> Unit) {
    AppCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.CurrencyExchange, Hue.AQUA, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Paid with", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    when {
                        saidNone -> "Not from MoMo or I&M"
                        p2p -> "Which payment paid for this?"
                        else -> "Did you buy this USDT?"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (saidNone) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                )
                Text(
                    when {
                        saidNone -> "You said no MoMo or I&M payment went with it. Tap to pick one after all."
                        p2p -> "No MoMo or I&M payment of that amount came near it. Pick it, and it counts as saved, not spent."
                        else -> "If you paid for it from MoMo or I&M, pick that payment, and it counts as saved, not spent."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Which payment to make this pays: school fees, a loan, or none of them. */
@Composable
private fun PlannedCard(detail: TransactionDetail, onClick: () -> Unit) {
    val planned = detail.planned
    val notPlanned = detail.tx.plannedPaymentId == PlannedPayments.NONE
    AppCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Payments, Hue.YELLOW, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Payment to make", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    planned?.name ?: if (notPlanned) "None" else "Is this one of them?",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (planned == null && !notPlanned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    when {
                        planned != null && detail.plannedByYou -> "You linked it, so it stays out of your budgets."
                        planned != null -> "Same amount as planned, so it was linked. It stays out of your budgets."
                        notPlanned -> "You said it isn't one of your payments to make."
                        else -> "Link it to " + detail.plannedOptions.joinToString(" or ") { it.name } + ", and it stays out of your budgets."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(AppIcons.Edit, contentDescription = "Change the payment to make", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PlannedDialog(options: List<PlannedPayment>, current: Long?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which payment is this?") },
        text = {
            Column {
                options.forEach { payment ->
                    PlannedOption(payment.name, moneyText(payment.amountMinor, payment.currency) + if (payment.monthly) " every month" else " once", current == payment.id) {
                        onPick(payment.id)
                    }
                }
                PlannedOption("None of these", "It stays in your budgets.", current == PlannedPayments.NONE) { onPick(PlannedPayments.NONE) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PlannedOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NoteDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(300) },
                placeholder = { Text("What was it for?") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Who a loan is with and where it stands. With [alwaysLoan] (a payment to or from a person), a switch
 * makes everything with that person a loan.
 */
@Composable
private fun LoanCard(
    loan: LoanAccount?,
    txnId: Long,
    alwaysLoan: Boolean?,
    onOpenLoans: () -> Unit,
    onRename: () -> Unit,
    onAlwaysLoan: (Boolean) -> Unit,
) {
    val entry = loan?.entries?.firstOrNull { it.txnId == txnId }
    AppCard(onClick = onOpenLoans, contentPadding = PaddingValues(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Person, Hue.GREEN, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Loan with", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(loan?.name ?: "Someone", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        loan == null -> ""
                        loan.balanceMinor > 0 -> "Owes you ${moneyText(loan.balanceMinor, loan.currency)} now"
                        loan.balanceMinor < 0 -> "You owe ${moneyText(-loan.balanceMinor, loan.currency)} now"
                        else -> "All paid back"
                    } + if (entry?.matched == true) " · matched by the app" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRename) {
                Icon(AppIcons.Edit, contentDescription = "Change who this loan is with", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
        if (alwaysLoan != null) {
            // Lined up with the text above, past the avatar.
            HorizontalDivider(Modifier.padding(start = 54.dp, top = 10.dp, end = 12.dp, bottom = 6.dp), color = AppTheme.colors.grid)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 54.dp, end = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Always a loan", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Everything to and from ${loan?.name ?: "them"}, past and future",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = alwaysLoan, onCheckedChange = onAlwaysLoan)
            }
        }
    }
}

/** Names the person a loan is with: one of your loan people, the payee, or someone typed in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoanPersonDialog(current: String, payee: String?, people: List<String>, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Who is this loan with?") },
        text = {
            Column {
                Text(
                    "Their payments back are matched by this name.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    placeholder = { Text("Name, as MoMo shows it") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                val suggestions = (listOfNotNull(payee) + people).distinct().filter { it != text }.take(6)
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { name -> ChoicePill(name, selected = false, onClick = { text = name }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim().takeIf { it.isNotEmpty() && it != payee }) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

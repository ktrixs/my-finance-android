package app.myfinance.ui.detail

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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
import app.myfinance.data.db.countedByHand
import app.myfinance.data.db.isP2pOrder
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Hue
import app.myfinance.insights.LinkedBy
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
import app.myfinance.pay.PaymentsRepository
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.binance.BinanceUi
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppSwitch
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.Ask
import app.myfinance.ui.components.BOX_EDGE
import app.myfinance.ui.components.BOX_MARK
import app.myfinance.ui.components.BOX_MARK_GAP
import app.myfinance.ui.components.BoxLine
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.DetailBox
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.LabelValueRow
import app.myfinance.ui.components.PageLead
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.SortHere
import app.myfinance.ui.components.ask
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.sourceText
import app.myfinance.ui.components.toItem
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.pay.PayText
import app.myfinance.ui.pay.TokenCard
import app.myfinance.ui.pay.TokenUi
import app.myfinance.ui.pay.payAgain
import app.myfinance.ui.payee.PayeeLink
import app.myfinance.ui.payee.PayeeStateBuilder
import app.myfinance.ui.sort.Sorter
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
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
    /** How it came to pay that: you linked it, its amount matched, or it is filed under the category the payment names. */
    val plannedBy: LinkedBy? = null,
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
    /** What to ask about it, while it has no category. */
    val ask: Ask? = null,
    /** To the page of everything with the same shop or person, when there is more than this, or when it is a loan. */
    val payee: PayeeLink? = null,
)

@HiltViewModel
class TransactionViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    private val binance: BinanceRepository,
    private val sorter: Sorter,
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
                val today = LocalDate.now()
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
                    plannedBy = book?.planned?.linkedBy(it.id),
                    plannedOptions = book?.planned?.payments.orEmpty(),
                    buy = buy,
                    canRecordBuy = row != null && BinanceStateBuilder.couldPayForUsdt(it, wallet?.type, row.categorized.category),
                    syncedBuyUnpaired = buy == null && BinanceStateBuilder.mayBeBought(it) && (it.conversionId == null || it.conversionId == it.id),
                    buySynced = buy != null && book?.rows?.firstOrNull { r -> r.id == buy.usdtTxId }?.entity?.source == SourceChannel.API,
                    payAgain = row?.payAgain,
                    token = TokenUi.of(it, TokenUi.meters(saved)),
                    ask = row?.let { r -> book.ask(r, today) },
                    payee = row?.let(book::payeeOf)?.takeIf { payee -> book.byPayee.getValue(payee).size > 1 || book.loans.accountFor(row.id) != null }
                        ?.let { payee -> PayeeStateBuilder.link(book, payee, today) },
                )
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

    fun setCategory(category: Category, everyTime: Boolean) = sorter.file(id, category, everyTime)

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
    onOpenPayee: (String) -> Unit = {},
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
        onOpenPayee = onOpenPayee,
        onUndoBuy = viewModel::undoBuy,
        onPickPayment = onPickPayment,
        onPayAgain = onPayAgain,
    )
}

/** One line of what is known about a transaction. The one that names an [account] of yours has its logo. */
private class Detail(val label: String, val value: String?, val account: Wallet? = null)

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
    /** Opens the page of a shop or a person, given the key of their payments. */
    onOpenPayee: (String) -> Unit = {},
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

    val scroll = rememberScrollState()
    Scaffold(
        topBar = {
            AppTopBar("", onBack = onBack, over = scroll, actions = {
                if (detail != null) {
                    CircleIconButton(AppIcons.Trash, "Remove", { confirmRemove = true })
                }
            })
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        val current = detail ?: return@Scaffold
        val tx = current.tx
        val row = current.row
        val category = row?.categorized?.category
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(bottom = 24.dp),
            gap = 0.dp,
        ) {
            Lead(current, today, onPayAgain = { onPayAgain(tx.id) })
            Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(CardGap)) {
                current.token?.let { TokenCard(it) }
                if (row != null && category != null) {
                    DetailBox(
                        if (current.ask != null) "What was it for?" else category.name,
                        if (current.ask != null) "${category.name}, until you say" else sourceText(row.categorized.source, current.payee?.name ?: TxText.payee(tx)),
                        onClick = { picking = true },
                        mark = { CategoryAvatar(category, size = BOX_MARK) },
                        end = AppIcons.Pencil,
                        endDescription = "Change category",
                    ) {
                        TxText.betting(row)?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(moneyWords(it), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)
                        }
                        val item = remember(row, current.ask) { row.toItem(today).copy(ask = current.ask) }
                        SortHere(item, Modifier.padding(top = 6.dp))
                    }
                }
                row?.let { BackBoxes(it, onOpenTransaction) }
                if (category?.type == CategoryType.LOAN && row != null) {
                    LoanBox(
                        current.loan,
                        row.categorized.txn.id,
                        alwaysLoan = current.alwaysLoan.takeIf { tx.loanWith == null },
                        onOpen = current.payee?.let { { onOpenPayee(it.payee) } } ?: onOpenLoans,
                        onRename = { namingLoan = true },
                        onAlwaysLoan = onAlwaysLoan,
                    )
                } else {
                    current.payee?.let {
                        DetailBox(it.title, moneyWords(it.inShort), onClick = { onOpenPayee(it.payee) }, mark = { Initials(it.name, it.category.hue, size = BOX_MARK) })
                    }
                }
                current.buy?.let { buy ->
                    BuyBox(
                        buy,
                        isPayment = tx.id in buy.paymentIds,
                        today = today,
                        onOpenOther = { onOpenTransaction(if (tx.id in buy.paymentIds) buy.usdtTxId else buy.paymentId) },
                        onOpenBinance = onOpenBinance,
                        onUndo = { confirmUndoBuy = true },
                    )
                }
                if (current.buy == null && current.canRecordBuy) {
                    RecordBuyBox(saved = category?.key == Categories.SAVINGS.key, onClick = { onBoughtUsdt(tx.id) })
                }
                if (current.syncedBuyUnpaired) {
                    PickPaymentBox(p2p = tx.isP2pOrder, saidNone = tx.conversionId == tx.id, onClick = { onPickPayment(tx.id) })
                }
                if (tx.direction == Direction.DEBIT && category?.type != CategoryType.TRANSFER && (current.planned != null || current.plannedOptions.isNotEmpty())) {
                    PlannedBox(current, onClick = { pickingPlanned = true })
                }
                DetailBox(
                    tx.note ?: "Add a note",
                    if (tx.note != null) "Your note" else null,
                    onClick = { editingNote = true },
                    mark = { HueAvatar(AppIcons.Note, Hue.GRAY, size = BOX_MARK) },
                    end = AppIcons.Pencil,
                )
            }
            Details(current, today)
        }

        if (picking && row != null) {
            CategoryPickerSheet(
                current = category,
                direction = tx.direction,
                payee = row.categorized.matchKey?.let { TxText.payee(tx) },
                title = if (current.ask != null) "What was it for?" else "Choose a category",
                likely = current.ask?.likely.orEmpty(),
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
        AppDialog(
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
                SmallButton("Undo the buy", onClick = {
                    confirmUndoBuy = false
                    onUndoBuy()
                }, strong = true)
            },
            dismissButton = { SmallButton("Keep it", onClick = { confirmUndoBuy = false }) },
        )
    }

    if (confirmRemove) {
        AppDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove this transaction?") },
            text = {
                Text(
                    if (detail?.row?.countedByYou == true) "No figure counts it then, and I&M's page lists it again as money without an alert."
                    else "It disappears from your lists and totals. If the same alert arrives again it stays removed.",
                )
            },
            confirmButton = {
                SmallButton("Remove", onClick = {
                    confirmRemove = false
                    onRemove()
                }, strong = true)
            },
            dismissButton = { SmallButton("Cancel", onClick = { confirmRemove = false }) },
        )
    }
}

/** What it was, how much, when, and from or to which account. */
@Composable
private fun Lead(detail: TransactionDetail, today: LocalDate, onPayAgain: () -> Unit) {
    val tx = detail.tx
    val row = detail.row
    val category = row?.categorized?.category
    PageLead(
        category?.let(::categoryIcon) ?: AppIcons.Receipt,
        category?.hue ?: Hue.GRAY,
        title = row?.let(TxText::title) ?: TxText.title(tx),
        figure = {
            RollingAmount(
                if (tx.direction == Direction.CREDIT) tx.amountMinor else -tx.amountMinor,
                tx.currency,
                style = MaterialTheme.typography.displayLarge,
                signed = true,
                counts = false,
            )
        },
    ) {
        val muted = AppTheme.colors.muted
        // What is on Binance counts in RWF, at the rate of its day.
        row?.inRwf?.txn?.takeIf { it.currency != tx.currency && category?.type != CategoryType.TRANSFER }
            ?.let { Text("≈ ${moneyText(it.amountMinor, LedgerRow.RWF)}", style = Figures.row, color = muted) }
        Text(whenAndWhere(detail, today), style = MaterialTheme.typography.bodyLarge, color = muted)
        val fee = row?.feeMinor ?: tx.feeMinor
        if (fee > 0) {
            Text(
                if (row != null && TxText.isInterest(row)) "${moneyText(fee, tx.currency)} of it was interest" else "+ ${moneyText(fee, tx.currency)} fee",
                style = MaterialTheme.typography.bodyLarge,
                color = muted,
            )
        }
        detail.payAgain?.let(PayText::again)?.let {
            Spacer(Modifier.height(12.dp))
            SmallButton(it, onPayAgain, icon = AppIcons.PaperPlane, strong = true)
        }
    }
}

/** "Today 21:49, from MoMo", "Mon 14 Dec 2026, 08:10, from I&M Bank to MoMo". */
private fun whenAndWhere(detail: TransactionDetail, today: LocalDate): String {
    val tx = detail.tx
    val account = detail.wallet?.displayName
    val other = tx.counterpartyWallet?.let(TxText::wallet)
    val (from, to) = if (tx.direction == Direction.CREDIT) other to account else account to other
    return listOfNotNull(
        recently(tx, today) ?: Format.dateTime(tx.occurredAt, tx.utcOffsetSeconds),
        listOfNotNull(from?.let { "from $it" }, to?.let { "to $it" }).joinToString(" ").ifEmpty { null },
    ).joinToString(", ")
}

/** "Today 21:49" or "Yesterday 08:10"; null for one from longer ago, which has its date. */
private fun recently(tx: TransactionEntity, today: LocalDate): String? =
    Format.shortDayTime(tx.occurredAt, tx.utcOffsetSeconds, today).takeIf { it.startsWith("Today") || it.startsWith("Yesterday") }

/** Everything else that is known, line by line; it can be selected to copy. */
@Composable
private fun Details(detail: TransactionDetail, today: LocalDate) {
    val tx = detail.tx
    val row = detail.row
    val lines = buildList {
        add(Detail("Account", detail.wallet?.displayName, account = detail.wallet?.type))
        if (recently(tx, today) != null) add(Detail("When", Format.dateTime(tx.occurredAt, tx.utcOffsetSeconds)))
        add(Detail("Kind", row?.let(TxText::kind) ?: TxText.kind(tx.kind)))
        row?.let(TxText::fee)?.let { (label, text) -> add(Detail(label, moneyWords(text))) }
        tx.balanceAfterMinor?.let { add(Detail("Balance after", moneyText(it, tx.currency))) }
        tx.overdraftAvailableMinor?.let { add(Detail("Overdraft still available", moneyText(it, tx.currency))) }
        add(Detail(if (tx.direction == Direction.CREDIT) "From" else "To", tx.counterparty))
        add(Detail("Phone", tx.counterpartyPhone))
        add(Detail("Bank", tx.counterpartyBank))
        tx.counterpartyWallet?.let { add(Detail("Your other account", TxText.wallet(it), account = it)) }
        add(Detail("Details", tx.description?.let { moneyWords(it) }))
        add(Detail("Reference", tx.externalId))
        add(Detail("Matching reference", tx.linkedExternalId?.takeIf { it != tx.externalId }))
        tx.valueDate?.let { add(Detail("Value date", runCatching { Format.date(LocalDate.parse(it)) }.getOrDefault(it))) }
        if (detail.token == null) add(Detail("Token", tx.token))
        add(Detail("Read from", TxText.source(tx.source, detail.wallet?.type) + if (tx.countedByHand) ", counted by you" else ""))
    }.filter { !it.value.isNullOrBlank() }
    SelectionContainer(Modifier.arrives().padding(top = 14.dp)) {
        Column {
            lines.forEachIndexed { i, line ->
                if (i > 0) RowLine()
                LabelValueRow(line.label, line.value!!, company = line.account?.let(Company::of))
            }
        }
    }
}

/** What came back of a payment, or the payment that this came back from, and what that leaves. Each opens the other. */
@Composable
private fun BackBoxes(row: LedgerRow, onOpen: (Long) -> Unit) {
    val c = row.categorized
    val currency = row.entity.currency
    val paid = row.entity.direction == Direction.DEBIT
    val left = moneyText(c.countsMinor, currency)
    val whatIsLeft = when {
        paid -> if (c.countsMinor == 0L) "So this payment cost you nothing" else "So this payment cost you $left"
        c.countsMinor > 0 -> "The other $left came in"
        else -> "So it isn't income"
    }
    c.back.takeLast(BACKS).forEachIndexed { i, back ->
        val day = Format.dayMonth(back.at.toLocalDate())
        val part = moneyText(back.minor, currency)
        DetailBox(
            if (paid) "$part came back on $day" else "$part off your payment of $day",
            whatIsLeft.takeIf { i == minOf(c.back.size, BACKS) - 1 },
            onClick = { onOpen(back.txnId) },
            mark = { HueAvatar(AppIcons.ArrowIn, Hue.GREEN, size = BOX_MARK) },
        )
    }
}

/** Money taken off a payment in more parts than this is told of by the last of them. */
private const val BACKS = 4

/** A MoMo or I&M payment and the USDT it bought on Binance, seen from either side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuyBox(
    buy: UsdtBuy,
    isPayment: Boolean,
    today: LocalDate,
    onOpenOther: () -> Unit,
    onOpenBinance: () -> Unit,
    onUndo: () -> Unit,
) {
    val paidWith = if (buy.paidFrom == Wallet.IM_BANK) "I&M" else "MoMo"
    val rate = "${BinanceUi.rateNumber(buy.rate)} RWF per USDT, ${BinanceUi.dayWords(buy.at.toLocalDate(), today)}. "
    AppCard(contentPadding = PaddingValues(BOX_EDGE)) {
        if (isPayment) {
            BoxLine("Bought ${moneyText(buy.usdtMinor, BinanceBook.CURRENCY)}", "${rate}It counts as saved, not spent.", { UsdtMark() })
        } else {
            BoxLine("Paid ${moneyText(buy.rwfMinor, "RWF")} with $paidWith", "${rate}That payment counts as saved, not spent.", { UsdtMark() })
        }
        FlowRow(Modifier.padding(start = BOX_MARK + BOX_MARK_GAP, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(if (isPayment) "USDT entry" else "The payment", onOpenOther)
            SmallButton("Binance", onOpenBinance)
            SmallButton("Undo", onUndo)
        }
    }
}

@Composable
private fun UsdtMark() = HueAvatar(AppIcons.DollarCircle, Hue.AQUA, size = BOX_MARK)

/** Asks whether this payment bought USDT, for payments a Binance P2P seller could have been paid with. */
@Composable
private fun RecordBuyBox(saved: Boolean, onClick: () -> Unit) = DetailBox(
    "Did this buy USDT?",
    if (saved) {
        "Say how much USDT it bought, and your Binance balance and rate follow."
    } else {
        "Say how much USDT it bought: it counts as saved instead of spent, and adds to Binance."
    },
    onClick,
    mark = { UsdtMark() },
)

/** For USDT that came to Binance: which MoMo or I&M payment paid for it. A [p2p] buy was paid for; the rest may have been. */
@Composable
private fun PickPaymentBox(p2p: Boolean, saidNone: Boolean, onClick: () -> Unit) = DetailBox(
    when {
        saidNone -> "Not paid from MoMo or I&M"
        p2p -> "Which payment paid for this?"
        else -> "Did you buy this USDT?"
    },
    when {
        saidNone -> "You said no MoMo or I&M payment went with it. Tap to pick one after all."
        p2p -> "No MoMo or I&M payment of that amount came near it. Pick it, and it counts as saved, not spent."
        else -> "If you paid for it from MoMo or I&M, pick that payment, and it counts as saved, not spent."
    },
    onClick,
    mark = { UsdtMark() },
)

/** Which payment to make this pays: school fees, a loan, or none of them. */
@Composable
private fun PlannedBox(detail: TransactionDetail, onClick: () -> Unit) {
    val planned = detail.planned
    val notPlanned = detail.tx.plannedPaymentId == PlannedPayments.NONE
    DetailBox(
        planned?.name ?: if (notPlanned) "Not a payment to make" else "Is this a payment to make?",
        when {
            planned != null && detail.plannedBy == LinkedBy.YOU -> "A payment to make that you linked, so it stays out of your budgets."
            planned != null && detail.plannedBy == LinkedBy.CATEGORY ->
                "A payment to make that is paid by what you file under ${planned.category?.name ?: "its category"}, so it was linked. It stays out of your budgets."
            planned != null -> "A payment to make of the same amount, so it was linked. It stays out of your budgets."
            notPlanned -> "You said so, and it counts in your budgets."
            else -> "Link it to " + detail.plannedOptions.joinToString(" or ") { it.name } + ", and it stays out of your budgets."
        },
        onClick,
        mark = { HueAvatar(AppIcons.Banknote, Hue.YELLOW, size = BOX_MARK) },
        end = AppIcons.Pencil,
        endDescription = "Change the payment to make",
    )
}

@Composable
private fun PlannedDialog(options: List<PlannedPayment>, current: Long?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    AppDialog(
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
        confirmButton = { SmallButton("Cancel", onDismiss) },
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
            Text(title, style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
        }
    }
}

@Composable
private fun NoteDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Note") },
        text = {
            AppTextField(
                value = text,
                onValueChange = { text = it.take(300) },
                hint = "What was it for?",
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { SmallButton("Save", onClick = { onSave(text) }, strong = true) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

/**
 * Who a loan is with and where it stands. A tap opens everything with that person. With [alwaysLoan] (a payment to or
 * from a person), a switch makes all of it a loan.
 */
@Composable
private fun LoanBox(
    loan: LoanAccount?,
    txnId: Long,
    alwaysLoan: Boolean?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onAlwaysLoan: (Boolean) -> Unit,
) {
    val entry = loan?.entries?.firstOrNull { it.txnId == txnId }
    val state = when {
        loan == null -> null
        loan.balanceMinor > 0 -> "Owes you ${moneyText(loan.balanceMinor, loan.currency)} now"
        loan.balanceMinor < 0 -> "You owe ${moneyText(-loan.balanceMinor, loan.currency)} now"
        else -> "All paid back"
    }
    AppCard(onClick = onOpen, contentPadding = PaddingValues(start = BOX_EDGE, end = 12.dp, top = BOX_EDGE, bottom = BOX_EDGE)) {
        BoxLine(
            "Loan with ${loan?.name ?: "someone"}",
            listOfNotNull(state, "matched by the app".takeIf { entry?.matched == true }).joinToString(" · ").ifEmpty { null },
            { HueAvatar(AppIcons.Person, Hue.GREEN, size = BOX_MARK) },
        ) {
            CircleIconButton(AppIcons.Pencil, "Change who this loan is with", onRename)
        }
        if (alwaysLoan != null) {
            // Lined up with the words above, past the tile.
            HorizontalDivider(Modifier.padding(start = BOX_MARK + BOX_MARK_GAP, top = 10.dp, end = 4.dp), color = AppTheme.colors.line)
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(alwaysLoan, role = Role.Switch, onValueChange = onAlwaysLoan)
                    .padding(start = BOX_MARK + BOX_MARK_GAP, top = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Always a loan", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Everything to and from ${loan?.name ?: "them"}, past and future",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.muted,
                    )
                }
                Spacer(Modifier.width(12.dp))
                AppSwitch(alwaysLoan, onCheckedChange = null)
            }
        }
    }
}

/** Names the person a loan is with: one of your loan people, the payee, or someone typed in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoanPersonDialog(current: String, payee: String?, people: List<String>, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by remember { mutableStateOf(current) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Who is this loan with?") },
        text = {
            Column {
                Text("Their payments back are matched by this name.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                AppTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    hint = "Name, as MoMo shows it",
                    singleLine = true,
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
        confirmButton = { SmallButton("Save", onClick = { onSave(text.trim().takeIf { it.isNotEmpty() && it != payee }) }, strong = true) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

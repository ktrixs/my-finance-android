package app.myfinance.ui.loans

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.insights.Categories
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Hue
import app.myfinance.insights.LoanAccount
import app.myfinance.insights.LoanStep
import app.myfinance.insights.MatchKeys
import app.myfinance.insights.Names
import app.myfinance.insights.PersonNames
import app.myfinance.parser.Template
import app.myfinance.ui.Format
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PageLead
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One step with a person: a payment, a repayment or a settlement. */
data class LoanStepUi(
    val txnId: Long?,
    val settlementId: Long?,
    val date: LocalDate,
    val step: LoanStep,
    val amountMinor: Long,
    val matched: Boolean,
)

/** A person and where things stand with them. */
data class LoanPersonUi(
    val key: String,
    val name: String,
    val currency: String,
    /** Positive: they owe you. Negative: you owe them. */
    val balanceMinor: Long,
    val since: LocalDate?,
    val lastDate: LocalDate,
    /** Newest first. */
    val steps: List<LoanStepUi>,
)

/** Someone you often lend to: everything to and from them is a loan. */
data class LendPersonUi(val name: String)

/** A person from your MoMo and I&M history, with how many times money went between you. */
data class PersonChoiceUi(val name: String, val count: Int)

data class LoansUiState(
    val loading: Boolean = true,
    val currency: String = "RWF",
    val owedToYouMinor: Long = 0,
    val youOweMinor: Long = 0,
    val open: List<LoanPersonUi> = emptyList(),
    val settled: List<LoanPersonUi> = emptyList(),
    val lendPeople: List<LendPersonUi> = emptyList(),
    /** People to pick from when adding someone you lend to, most frequent first. */
    val choices: List<PersonChoiceUi> = emptyList(),
)

object LoansStateBuilder {
    private val PERSON_TEMPLATES = setOf(
        Template.MOMO_P2P_SENT, Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO, Template.IMBANK_EMAIL_ALERT,
    )

    fun build(ledger: Ledger, rules: List<CategoryRuleEntity> = emptyList()): LoansUiState {
        val book = ledger.loans
        val lendPeople = rules
            .filter { PersonNames.nameOfRule(it.matchKey) != null && it.categoryKey == Categories.LOANS.key }
            .map { LendPersonUi(it.label) }
            .sortedBy { it.name }
        return LoansUiState(
            loading = false,
            owedToYouMinor = book.owedToYou("RWF"),
            youOweMinor = book.youOwe("RWF"),
            open = book.open.map(::person),
            settled = book.settled.map(::person),
            lendPeople = lendPeople,
            choices = choices(ledger, lendPeople),
        )
    }

    /** People you sent money to or got money from (not shops, not your own accounts). */
    private fun choices(ledger: Ledger, lendPeople: List<LendPersonUi>): List<PersonChoiceUi> =
        ledger.rows.asSequence()
            .filter { row ->
                val e = row.entity
                e.template in PERSON_TEMPLATES && !e.counterparty.isNullOrBlank() &&
                    row.categorized.category.type != CategoryType.TRANSFER &&
                    (e.template != Template.IMBANK_EMAIL_ALERT || e.description.orEmpty().contains("EKASH", ignoreCase = true))
            }
            .groupBy { MatchKeys.normalize(it.entity.counterparty!!) }
            .map { (_, rows) -> PersonChoiceUi(Names.display(rows.first().entity.counterparty), rows.size) }
            .filter { choice -> lendPeople.none { PersonNames.same(it.name, choice.name) } }
            .sortedWith(compareByDescending<PersonChoiceUi> { it.count }.thenBy { it.name })
            .toList()

    private fun person(account: LoanAccount) = LoanPersonUi(
        key = account.key,
        name = account.name,
        currency = account.currency,
        balanceMinor = account.balanceMinor,
        since = account.since,
        lastDate = account.lastAt.toLocalDate(),
        steps = account.entries.reversed().map { e ->
            LoanStepUi(e.txnId, e.settlementId, e.at.toLocalDate(), e.step, e.amountMinor, e.matched)
        },
    )
}

@HiltViewModel
class LoansViewModel @Inject constructor(private val analytics: AnalyticsRepository) : ViewModel() {
    val state: StateFlow<LoansUiState> = combine(analytics.ledger.filterNotNull(), analytics.rules) { ledger, rules ->
        LoansStateBuilder.build(ledger, rules)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LoansUiState())

    fun addLendPerson(name: String) {
        viewModelScope.launch { analytics.addLendPerson(name) }
    }

    fun removeLendPerson(name: String) {
        viewModelScope.launch { analytics.removeLendPerson(name) }
    }

    fun settle(person: LoanPersonUi, amountMinor: Long) {
        viewModelScope.launch { analytics.settleLoan(person.key, person.name, person.currency, amountMinor) }
    }

    fun undoSettlement(id: Long) {
        viewModelScope.launch { analytics.removeSettlement(id) }
    }
}

@Composable
fun LoansScreen(
    onBack: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onPayBack: (String) -> Unit,
    viewModel: LoansViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LoansContent(
        state,
        onBack,
        onOpenTransaction,
        viewModel::settle,
        viewModel::undoSettlement,
        onAddLendPerson = viewModel::addLendPerson,
        onRemoveLendPerson = viewModel::removeLendPerson,
        onPayBack = onPayBack,
    )
}

@Composable
fun LoansContent(
    state: LoansUiState,
    onBack: () -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    onSettle: (LoanPersonUi, Long) -> Unit = { _, _ -> },
    onUndoSettlement: (Long) -> Unit = {},
    expandedKeys: Set<String> = emptySet(),
    onAddLendPerson: (String) -> Unit = {},
    onRemoveLendPerson: (String) -> Unit = {},
    /** Pays someone you owe from MoMo, given the loan's key. */
    onPayBack: (String) -> Unit = {},
) {
    val list = rememberLazyListState()
    var expanded by rememberSaveable { mutableStateOf(expandedKeys.toList()) }
    var settling by remember { mutableStateOf<LoanPersonUi?>(null) }
    var addingPerson by remember { mutableStateOf(false) }
    fun toggle(key: String) {
        expanded = if (key in expanded) expanded - key else expanded + key
    }

    Scaffold(
        topBar = { AppTopBar("Loans", onBack = onBack, over = list) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            if (state.loading) return@ArrivingList
            if (state.open.isEmpty() && state.settled.isEmpty()) {
                item("empty") {
                    EmptyState(
                        AppIcons.Handshake,
                        "No loans yet",
                        "Open a payment to a friend and choose Loans, or add the people you often lend to. The app keeps " +
                            "count, and sees when they pay you back. Borrowing works the same way.",
                        hue = Hue.GREEN,
                    )
                }
            } else {
                item("summary") { OwedPart(state) }
            }
            if (state.open.isNotEmpty()) {
                item("open-header") { PartTitle("Still open", Modifier.animateItem().arrives().padding(bottom = 8.dp)) }
                items(state.open, key = { "open-" + it.key + it.currency }) { person ->
                    PersonPart(
                        person,
                        expanded = person.key in expanded,
                        onToggle = { toggle(person.key) },
                        onOpenTransaction = onOpenTransaction,
                        onSettle = { settling = person },
                        onPayBack = if (person.balanceMinor < 0 && person.currency == "RWF") ({ onPayBack(person.key) }) else null,
                        onUndoSettlement = onUndoSettlement,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (state.settled.isNotEmpty()) {
                item("settled-header") { PartTitle("Paid back", Modifier.animateItem().arrives().padding(bottom = 8.dp)) }
                items(state.settled, key = { "settled-" + it.key + it.currency }) { person ->
                    PersonPart(
                        person,
                        expanded = person.key in expanded,
                        onToggle = { toggle(person.key) },
                        onOpenTransaction = onOpenTransaction,
                        onSettle = null,
                        onPayBack = null,
                        onUndoSettlement = onUndoSettlement,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            item("lend-people") { LendPeoplePart(state.lendPeople, onAdd = { addingPerson = true }, onRemove = onRemoveLendPerson) }
        }
    }

    if (addingPerson) {
        AddLendPersonDialog(
            state.choices,
            onDismiss = { addingPerson = false },
            onAdd = { name ->
                addingPerson = false
                onAddLendPerson(name)
            },
        )
    }

    settling?.let { person ->
        SettleDialog(
            person,
            onDismiss = { settling = null },
            onSettle = { amount ->
                settling = null
                onSettle(person, amount)
            },
        )
    }
}

/** What is still to come back to you, or to go back, with the larger thing to know in large. */
@Composable
private fun OwedPart(state: LoansUiState) {
    val onlyYouOwe = state.owedToYouMinor == 0L && state.youOweMinor > 0
    Column {
        PageLead(
            categoryIcon(Categories.LOANS),
            Categories.LOANS.hue,
            title = if (onlyYouOwe) "You owe" else "Owed to you",
            figure = { RollingAmount(if (onlyYouOwe) state.youOweMinor else state.owedToYouMinor, state.currency, style = MaterialTheme.typography.displayLarge) },
        ) {
            if (!onlyYouOwe) {
                Text(if (state.youOweMinor > 0) "You owe ${moneyText(state.youOweMinor, state.currency)}" else "You owe nothing", style = MaterialTheme.typography.bodyLarge)
            }
        }
        Text(
            "Loans count as neither spending nor income. When an alert says that someone paid you back, the app matches it " +
                "to what they owe.",
            Modifier.padding(horizontal = PageEdge),
            style = MaterialTheme.typography.bodyMedium,
            color = AppTheme.colors.muted,
        )
    }
}

/** The people you often lend to: everything to and from them counts as a loan. */
@Composable
private fun LendPeoplePart(people: List<LendPersonUi>, onAdd: () -> Unit, onRemove: (String) -> Unit) {
    PagePart(
        "People you lend to",
        subtitle = "Money you send them is a loan and money from them pays it back, however an alert spells the name.",
        action = "Add",
        onAction = onAdd,
    ) {
        people.forEach { person ->
            Row(Modifier.fillMaxWidth().padding(start = PageEdge, end = ScreenPadding, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Initials(person.name, Hue.GREEN)
                Spacer(Modifier.width(14.dp))
                RowName(person.name, Modifier.weight(1f))
                CircleIconButton(AppIcons.Close, "Stop counting ${person.name} as a loan", { onRemove(person.name) })
            }
        }
    }
}

/** Pick someone from your history, or type a name, to count everything with them as a loan. */
@Composable
private fun AddLendPersonDialog(choices: List<PersonChoiceUi>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    val shown = choices.filter { c -> words.all { it in c.name.lowercase() } }.take(6)
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Someone you lend to") },
        text = {
            Column {
                AppTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    hint = "Search or type a name",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                shown.forEach { choice ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onAdd(choice.name) }.padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Initials(choice.name, Hue.GREEN)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            RowName(choice.name, color = AppTheme.colors.ink)
                            Text(
                                if (choice.count == 1) "1 payment" else "${choice.count} payments",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.muted,
                            )
                        }
                    }
                }
                if (shown.isEmpty() && words.isNotEmpty()) {
                    Text(
                        "No one by that name in your history yet. You can still add the name.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.muted,
                    )
                }
            }
        },
        confirmButton = {
            val typed = query.trim()
            SmallButton("Add “${typed.ifEmpty { "name" }}”", onClick = { onAdd(typed) }, strong = true, enabled = PersonNames.words(typed).size >= 2)
        },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

/** " since 3 Dec". */
private fun since(date: LocalDate?): String = date?.let { " " + "since ${Format.dayMonth(it)}".unbroken() }.orEmpty()

/** Someone and what is between you. Tapped, each step of it comes out under the name, with what can be done about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonPart(
    person: LoanPersonUi,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onSettle: (() -> Unit)?,
    onPayBack: (() -> Unit)?,
    onUndoSettlement: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val owesYou = person.balanceMinor > 0
    Column(modifier.fillMaxWidth().arrives().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(onClickLabel = if (expanded) "Hide the steps" else "Show the steps", onClick = onToggle)
                .padding(horizontal = PageEdge, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Initials(person.name, if (person.balanceMinor < 0) Hue.ORANGE else Hue.GREEN)
            Spacer(Modifier.width(14.dp))
            WordsAndEnd(
                end = {
                    if (person.balanceMinor != 0L) {
                        AmountText(kotlin.math.abs(person.balanceMinor), person.currency, style = Figures.row, showCurrency = person.currency != "RWF")
                    }
                },
            ) {
                RowName(person.name)
                Text(
                    when {
                        owesYou -> "Owes you" + since(person.since)
                        person.balanceMinor < 0 -> "You owe" + since(person.since)
                        else -> "All paid back · ${Format.dayMonth(person.lastDate)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            val turned by animateFloatAsState(if (expanded) 180f else 0f, label = "turned")
            Icon(AppIcons.CaretDown, contentDescription = null, tint = colors.muted, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turned })
        }
        if (expanded) {
            AppCard(Modifier.padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                person.steps.forEach { step -> StepRow(step, person.currency, onOpenTransaction, onUndoSettlement) }
                if (onSettle != null) {
                    FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onPayBack != null) SmallButton("Pay back with MoMo", onPayBack, strong = true)
                        SmallButton(if (owesYou) "Paid back in cash or forgiven" else "Paid back in cash", onSettle)
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(step: LoanStepUi, currency: String, onOpenTransaction: (Long) -> Unit, onUndoSettlement: (Long) -> Unit) {
    val colors = AppTheme.colors
    val moneyIn = step.step == LoanStep.PAID_YOU_BACK || step.step == LoanStep.BORROWED
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (step.txnId != null) Modifier.clickable { onOpenTransaction(step.txnId) } else Modifier)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WordsAndEnd(
            end = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (step.step == LoanStep.SETTLED && step.settlementId != null) {
                        SmallButton("Undo", onClick = { onUndoSettlement(step.settlementId) })
                        Spacer(Modifier.width(10.dp))
                    }
                    AmountText(
                        if (step.step == LoanStep.SETTLED || moneyIn) step.amountMinor else -step.amountMinor,
                        currency,
                        style = Figures.row,
                        signed = step.step != LoanStep.SETTLED,
                        showCurrency = currency != "RWF",
                    )
                }
            },
        ) {
            Text(stepLabel(step.step), style = MaterialTheme.typography.titleSmall)
            Text(
                Format.dayMonth(step.date) + if (step.matched) " · matched by the app" else "",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
    }
}

private fun stepLabel(step: LoanStep) = when (step) {
    LoanStep.LENT -> "You lent"
    LoanStep.BORROWED -> "You borrowed"
    LoanStep.PAID_YOU_BACK -> "Paid you back"
    LoanStep.YOU_PAID_BACK -> "You paid back"
    LoanStep.SETTLED -> "Settled outside MoMo and I&M"
}

@Composable
private fun SettleDialog(person: LoanPersonUi, onDismiss: () -> Unit, onSettle: (Long) -> Unit) {
    val open = kotlin.math.abs(person.balanceMinor)
    var text by remember { mutableStateOf(Money.number(open, person.currency).replace(",", "")) }
    val amount = Money.parseInput(text)?.let { runCatching { Money.toMinor(it, person.currency) }.getOrNull() }
    val valid = amount != null && amount in 1..open
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settle with ${person.name}") },
        text = {
            Column {
                Text(
                    if (person.balanceMinor > 0) {
                        "For money ${person.name} paid back in cash, or a loan you're letting go. " +
                            "It won't count as income or spending."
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
                    label = { Text("Amount, ${person.currency}") },
                    supportingText = { Text("Open: ${moneyText(open, person.currency)}") },
                    isError = text.isNotBlank() && !valid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { SmallButton("Settle", onClick = { amount?.let(onSettle) }, strong = true, enabled = valid) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

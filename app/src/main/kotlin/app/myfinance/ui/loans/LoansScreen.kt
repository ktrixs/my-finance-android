package app.myfinance.ui.loans

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.MiniStat
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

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

@OptIn(ExperimentalMaterial3Api::class)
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
    val scroll = rememberBarOver(list)
    var expanded by rememberSaveable { mutableStateOf(expandedKeys.toList()) }
    var settling by remember { mutableStateOf<LoanPersonUi?>(null) }
    var addingPerson by remember { mutableStateOf(false) }
    fun toggle(key: String) {
        expanded = if (key in expanded) expanded - key else expanded + key
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Loans", onBack = onBack, scrollBehavior = scroll) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            if (state.loading) return@ArrivingList
            if (state.open.isEmpty() && state.settled.isEmpty()) {
                item("empty") {
                    EmptyState(
                        AppIcons.Handshake,
                        "No loans yet",
                        "When you lend someone money, open that payment and choose Loans, or add the people you " +
                            "often lend to below. The app keeps count of what they owe and spots it when they pay " +
                            "you back. Money you borrow works the same way.",
                    )
                }
                item("lend-people") {
                    LendPeopleCard(state.lendPeople, onAdd = { addingPerson = true }, onRemove = onRemoveLendPerson, Modifier.padding(horizontal = ScreenPadding))
                }
                return@ArrivingList
            }
            item("summary") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Row(Modifier.fillMaxWidth()) {
                        MiniStat("Owed to you", state.owedToYouMinor, state.currency, Modifier.weight(1f))
                        MiniStat("You owe", state.youOweMinor, state.currency, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Loans count as neither spending nor income. When someone pays you back by MoMo or I&M, " +
                            "the app matches it to what they owe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item("lend-people") {
                LendPeopleCard(state.lendPeople, onAdd = { addingPerson = true }, onRemove = onRemoveLendPerson, Modifier.padding(horizontal = ScreenPadding))
            }
            if (state.open.isNotEmpty()) {
                item("open-header") {
                    SectionHeader("Still open", Modifier.animateItem().arrives().padding(horizontal = ScreenPadding + 4.dp, vertical = 4.dp))
                }
                items(state.open, key = { "open-" + it.key + it.currency }) { person ->
                    PersonCard(
                        person,
                        expanded = person.key in expanded,
                        onToggle = { toggle(person.key) },
                        onOpenTransaction = onOpenTransaction,
                        onSettle = { settling = person },
                        onPayBack = if (person.balanceMinor < 0 && person.currency == "RWF") ({ onPayBack(person.key) }) else null,
                        onUndoSettlement = onUndoSettlement,
                        modifier = Modifier.animateItem().padding(horizontal = ScreenPadding),
                    )
                }
            }
            if (state.settled.isNotEmpty()) {
                item("settled-header") {
                    SectionHeader("Paid back", Modifier.animateItem().arrives().padding(horizontal = ScreenPadding + 4.dp, vertical = 4.dp))
                }
                items(state.settled, key = { "settled-" + it.key + it.currency }) { person ->
                    PersonCard(
                        person,
                        expanded = person.key in expanded,
                        onToggle = { toggle(person.key) },
                        onOpenTransaction = onOpenTransaction,
                        onSettle = null,
                        onPayBack = null,
                        onUndoSettlement = onUndoSettlement,
                        modifier = Modifier.animateItem().padding(horizontal = ScreenPadding),
                    )
                }
            }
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

/** The people you often lend to: everything to and from them counts as a loan. */
@Composable
private fun LendPeopleCard(people: List<LendPersonUi>, onAdd: () -> Unit, onRemove: (String) -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier, contentPadding = PaddingValues(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 8.dp)) {
        Text("People you lend to", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 12.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            "Money you send them is a loan and money from them pays it back, however MoMo or I&M spells the name.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Spacer(Modifier.height(8.dp))
        people.forEach { person ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Initials(person.name, Hue.GREEN)
                Spacer(Modifier.width(14.dp))
                Text(person.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { onRemove(person.name) }) {
                    Icon(AppIcons.Close, contentDescription = "Stop counting ${person.name} as a loan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = onAdd) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add someone")
        }
    }
}

/** Pick someone from your history, or type a name, to count everything with them as a loan. */
@Composable
private fun AddLendPersonDialog(choices: List<PersonChoiceUi>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    val shown = choices.filter { c -> words.all { it in c.name.lowercase() } }.take(6)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Someone you lend to") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    placeholder = { Text("Search or type a name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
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
                            Text(choice.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (choice.count == 1) "1 payment" else "${choice.count} payments",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (shown.isEmpty() && words.isNotEmpty()) {
                    Text(
                        "No one by that name in your MoMo or I&M history yet. You can still add the name.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            val typed = query.trim()
            TextButton(onClick = { onAdd(typed) }, enabled = PersonNames.words(typed).size >= 2) { Text("Add “${typed.ifEmpty { "name" }}”") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** " since 3 Dec". The no-break spaces keep it together when it has to go on a line of its own. */
private fun since(date: LocalDate?): String = date?.let { " " + "since ${Format.dayMonth(it)}".replace(' ', '\u00A0') }.orEmpty()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonCard(
    person: LoanPersonUi,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onSettle: (() -> Unit)?,
    onPayBack: (() -> Unit)?,
    onUndoSettlement: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val owesYou = person.balanceMinor > 0
    AppCard(modifier.animateContentSize(), contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Initials(person.name, if (person.balanceMinor < 0) Hue.ORANGE else Hue.GREEN)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(person.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        owesYou -> "Owes you" + since(person.since)
                        person.balanceMinor < 0 -> "You owe" + since(person.since)
                        else -> "All paid back · ${Format.dayMonth(person.lastDate)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (person.balanceMinor != 0L) {
                Spacer(Modifier.width(12.dp))
                AmountText(
                    kotlin.math.abs(person.balanceMinor),
                    person.currency,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (owesYou) AppTheme.colors.moneyIn else MaterialTheme.colorScheme.onSurface,
                    currencyScale = 0.62f,
                    tabular = true,
                )
            }
        }
        if (expanded) {
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = AppTheme.colors.grid)
            person.steps.forEach { step ->
                StepRow(step, person.currency, onOpenTransaction, onUndoSettlement)
            }
            if (onSettle != null) {
                FlowRow(Modifier.padding(start = 8.dp, bottom = 6.dp)) {
                    if (onPayBack != null) TextButton(onClick = onPayBack) { Text("Pay back with MoMo") }
                    TextButton(onClick = onSettle) { Text(if (owesYou) "Paid back in cash or forgiven…" else "Paid back in cash…") }
                }
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun StepRow(step: LoanStepUi, currency: String, onOpenTransaction: (Long) -> Unit, onUndoSettlement: (Long) -> Unit) {
    val moneyIn = step.step == LoanStep.PAID_YOU_BACK || step.step == LoanStep.BORROWED
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (step.txnId != null) Modifier.clickable { onOpenTransaction(step.txnId) } else Modifier)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stepLabel(step.step), style = MaterialTheme.typography.bodyMedium)
            Text(
                Format.dayMonth(step.date) + if (step.matched) " · matched by the app" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (step.step == LoanStep.SETTLED && step.settlementId != null) {
            TextButton(onClick = { onUndoSettlement(step.settlementId) }) { Text("Undo") }
        }
        AmountText(
            if (step.step == LoanStep.SETTLED) step.amountMinor else if (moneyIn) step.amountMinor else -step.amountMinor,
            currency,
            style = MaterialTheme.typography.bodyMedium,
            signed = step.step != LoanStep.SETTLED,
            color = if (moneyIn) AppTheme.colors.moneyIn else MaterialTheme.colorScheme.onSurface,
            tabular = true,
        )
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
    AlertDialog(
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(16) },
                    label = { Text("Amount, ${person.currency}") },
                    supportingText = { Text("Open: ${moneyText(open, person.currency)}") },
                    isError = text.isNotBlank() && !valid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { amount?.let(onSettle) }, enabled = valid) { Text("Settle") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

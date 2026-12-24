package app.myfinance.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.Category
import app.myfinance.insights.FoundSalary
import app.myfinance.insights.Names
import app.myfinance.insights.PlanFit
import app.myfinance.insights.PlanGroup
import app.myfinance.insights.PlanLine
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedStatus
import app.myfinance.insights.SalaryPlan
import app.myfinance.insights.SalaryPlanner
import app.myfinance.ui.Format
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.ShareBar
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlin.math.roundToInt

/** What the plan is made from: your spending history, the salary the alerts show, and this month's payments to make. */
data class PlanBasis(
    val usual: Map<Category, Long>,
    val months: Int,
    val found: FoundSalary?,
    val payments: List<PlannedStatus> = emptyList(),
    /** Usual spending a month that was never sorted, so it sits in Other spending. */
    val unsortedMinor: Long = 0,
    /** Payments from Binance that look like some of [payments]. */
    val maybePaid: List<MaybePaid> = emptyList(),
) {
    companion object {
        fun from(ledger: Ledger, today: LocalDate): PlanBasis {
            // Payments to make are planned on their own, so they don't also count as usual spending: neither
            // the ones linked to them, nor earlier payments of the same amount (last term's school fees).
            val planned = ledger.planned
            val history = if (planned.payments.isEmpty()) {
                ledger.inRwf
            } else {
                ledger.rows.filterNot(ledger::paysPlanned).map { it.inRwf }
            }
            val usual = SalaryPlanner.usualSpending(history, today)
            return PlanBasis(
                usual.byCategory,
                usual.months,
                SalaryPlanner.findSalary(ledger.categorized, today),
                planned.forMonth(YearMonth.from(today)),
                usual.unsortedMinor,
                MaybePaid.of(ledger, today),
            )
        }
    }
}

data class PlanUiState(
    val loading: Boolean = true,
    /** The salary field, digits only. */
    val salaryText: String = "",
    val savePercent: Int = SalaryPlanner.DEFAULT_SAVE_PERCENT,
    val found: FoundSalary? = null,
    /** Null until there is a salary to plan with. */
    val plan: SalaryPlan? = null,
    /** This month's payments to make: school fees, a loan. */
    val payments: List<PlannedStatus> = emptyList(),
    /** Payments from Binance that look like some of [payments], for you to say. */
    val maybePaid: List<MaybePaid> = emptyList(),
    /** Usual spending a month the app couldn't sort. */
    val unsortedMinor: Long = 0,
    /** You already have budgets, which using the plan changes. */
    val hasBudgets: Boolean = false,
    /** The plan was just made your budgets. */
    val applied: Boolean = false,
)

object PlanStateBuilder {
    fun build(basis: PlanBasis, salaryText: String, savePercent: Int, hasBudgets: Boolean): PlanUiState {
        val salary = salaryText.toLongOrNull()?.takeIf { it > 0 }
        return PlanUiState(
            loading = false,
            salaryText = salaryText,
            savePercent = savePercent,
            found = basis.found,
            plan = salary?.let { SalaryPlanner.plan(it, savePercent, basis.usual, basis.months, basis.payments.sumOf { p -> p.dueMinor }) },
            payments = basis.payments,
            maybePaid = basis.maybePaid,
            unsortedMinor = basis.unsortedMinor,
            hasBudgets = hasBudgets,
        )
    }
}

@HiltViewModel
class PlanViewModel @Inject constructor(
    private val analytics: AnalyticsRepository,
    private val settings: SettingsRepository,
    private val watcher: BudgetWatcher,
) : ViewModel() {
    /** What you typed or chose here; null until you change it, so the saved plan or the alerts fill it. */
    private val typedSalary = MutableStateFlow<String?>(null)
    private val chosenPercent = MutableStateFlow<Int?>(null)
    private val applied = MutableStateFlow(false)

    private val basis = analytics.ledger.filterNotNull()
        .map { PlanBasis.from(it, LocalDate.now()) }
        .flowOn(Dispatchers.Default)

    val state: StateFlow<PlanUiState> = combine(
        basis,
        settings.settings,
        analytics.budgets,
        combine(typedSalary, chosenPercent, applied, ::Triple),
    ) { basis, s, budgets, (typed, percent, done) ->
        val salaryText = typed ?: (s.salaryMinor ?: basis.found?.monthlyMinor)?.toString().orEmpty()
        PlanStateBuilder.build(basis, salaryText, percent ?: s.savePercent, budgets.isNotEmpty()).copy(applied = done)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState())

    fun setSalary(text: String) {
        typedSalary.value = text.filter(Char::isDigit).trimStart('0').take(10)
    }

    fun setSavePercent(percent: Int) {
        chosenPercent.value = percent
    }

    /** Adds a payment to make ([id] null), or changes one. */
    fun savePayment(id: Long?, name: String, amountMinor: Long, monthly: Boolean) {
        viewModelScope.launch {
            if (id == null) analytics.addPlannedPayment(name, amountMinor, monthly) else analytics.updatePlannedPayment(id, name, amountMinor, monthly)
        }
    }

    fun removePayment(id: Long) {
        viewModelScope.launch { analytics.removePlannedPayment(id) }
    }

    fun answer(maybe: MaybePaid, yes: Boolean) {
        viewModelScope.launch { analytics.answer(maybe.txId, maybe.paymentId, yes) }
    }

    /** Saves the salary and share, and makes the plan your budgets. */
    fun usePlan() {
        val plan = state.value.plan ?: return
        viewModelScope.launch {
            settings.setSalaryPlan(plan.salaryMinor, plan.savePercent)
            analytics.applyPlan(plan)
            watcher.checkSoon()
            applied.value = true
        }
    }
}

@Composable
fun PlanScreen(
    onBack: () -> Unit,
    onOpenCategory: (key: String, month: YearMonth) -> Unit = { _, _ -> },
    onOpenSort: () -> Unit = {},
    onOpenIndependence: (sharePercent: Int) -> Unit = {},
    viewModel: PlanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.applied) { if (state.applied) onBack() }
    PlanContent(
        state = state,
        onBack = onBack,
        onSalary = viewModel::setSalary,
        onSavePercent = viewModel::setSavePercent,
        onUse = viewModel::usePlan,
        onSavePayment = viewModel::savePayment,
        onRemovePayment = viewModel::removePayment,
        onMaybePaid = viewModel::answer,
        // "Usually" comes from the last full months, so a category opens on last month.
        onOpenCategory = { onOpenCategory(it.key, YearMonth.now().minusMonths(1)) },
        onOpenSort = onOpenSort,
        onOpenIndependence = onOpenIndependence,
    )
}

/** The colours of the salary bar: four categorical slots and a neutral for what's unassigned. */
private data class PlanColors(val payments: Color, val essential: Color, val flexible: Color, val leftOver: Color, val save: Color)

@Composable
private fun planColors(): PlanColors {
    val colors = AppTheme.colors
    // Slots 1 to 4 of the validated chart palette, light and dark steps (blue, orange, aqua, yellow);
    // the left-over is the muted chart neutral. Every segment is also named with its amount below the bar.
    return PlanColors(
        payments = if (colors.dark) Color(0xFFD28E05) else Color(0xFFF2A600),
        essential = if (colors.dark) Color(0xFF338CED) else Color(0xFF257DE0),
        flexible = colors.chartSpending,
        leftOver = colors.chartMuted,
        save = colors.chartIncome,
    )
}

@Composable
fun PlanContent(
    state: PlanUiState,
    onBack: () -> Unit = {},
    onSalary: (String) -> Unit = {},
    onSavePercent: (Int) -> Unit = {},
    onUse: () -> Unit = {},
    onSavePayment: (id: Long?, name: String, amountMinor: Long, monthly: Boolean) -> Unit = { _, _, _, _ -> },
    onRemovePayment: (Long) -> Unit = {},
    onMaybePaid: (MaybePaid, yes: Boolean) -> Unit = { _, _ -> },
    onOpenCategory: (Category) -> Unit = {},
    onOpenSort: () -> Unit = {},
    onOpenIndependence: (sharePercent: Int) -> Unit = {},
) {
    var confirming by remember { mutableStateOf(false) }
    var addingPayment by remember { mutableStateOf(false) }
    var editingPayment by remember { mutableStateOf<PlannedPayment?>(null) }
    Scaffold(
        topBar = { AppTopBar("Plan from your salary", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 4.dp),
            ready = !state.loading,
        ) {
            SalaryCard(state, onSalary)
            PaymentsCard(state.payments, onAdd = { addingPayment = true }, onEdit = { editingPayment = it })
            state.maybePaid.forEach { MaybePaidCard(it, onMaybePaid) }
            SaveCard(state, onSavePercent, onOpenIndependence)
            val plan = state.plan
            if (plan != null) {
                PlanSummaryCard(plan, state.unsortedMinor, onOpenSort)
                if (plan.lines.isNotEmpty()) {
                    PlanLinesCard(
                        "Essentials",
                        "Rent, food, transport, bills: they come first",
                        plan.lines.filter { it.group == PlanGroup.ESSENTIAL },
                        shareLeftOver = plan.leftOverMinor > 0,
                        onOpenCategory,
                    )
                    PlanLinesCard(
                        "Flexible",
                        "Spending you choose: it shares what essentials leave",
                        plan.lines.filter { it.group == PlanGroup.FLEXIBLE },
                        shareLeftOver = plan.fit == PlanFit.TRIMMED && plan.leftOverMinor > 0,
                        onOpenCategory,
                    )
                    Text(
                        "Tap a category to see what's in it. Money moved to your own accounts or to Binance isn't spending: " +
                            "file it under Transfers or Savings & crypto and the plan leaves it out.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                Button(
                    onClick = { if (state.hasBudgets) confirming = true else onUse() },
                    enabled = plan.spendMinor > 0,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Use this plan") }
                Text(
                    "Your monthly budget becomes ${moneyText(plan.spendMinor, "RWF")}" +
                        (if (plan.lines.isNotEmpty()) ", and each category above with an amount gets it as a budget" else "") +
                        (if (plan.paymentsMinor > 0) ". Payments to make don't count against them" else "") +
                        ". Change any of them later in Budgets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    if (addingPayment || editingPayment != null) {
        val editing = editingPayment
        PaymentDialog(
            initial = editing,
            onDismiss = {
                addingPayment = false
                editingPayment = null
            },
            onSave = { name, amount, monthly ->
                addingPayment = false
                editingPayment = null
                onSavePayment(editing?.id, name, amount, monthly)
            },
            onRemove = {
                editingPayment = null
                editing?.let { onRemovePayment(it.id) }
            },
        )
    }
    val plan = state.plan
    if (confirming && plan != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Replace your budgets?") },
            text = {
                Text(
                    "Your monthly budget and the budgets for the categories in this plan change to the plan's amounts, " +
                        "and a category the plan gives nothing loses its budget. Budgets for other categories stay as they are.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onUse()
                }) { Text("Use this plan") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SalaryCard(state: PlanUiState, onSalary: (String) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Text("Your take-home pay", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "What lands in your account each month, after tax.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.salaryText,
            onValueChange = onSalary,
            singleLine = true,
            label = { Text("Each month") },
            suffix = { Text("RWF") },
            visualTransformation = ThousandsSeparators,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        val found = state.found
        Spacer(Modifier.height(8.dp))
        if (found != null) {
            Text(
                "Your I&M alerts show about ${moneyText(found.monthlyMinor, "RWF")} a month" +
                    (found.payer?.let { " from ${Names.display(it)}" } ?: "") +
                    ", last on ${Format.dayMonth(found.lastDate)}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.salaryText != found.monthlyMinor.toString()) {
                TextButton(onClick = { onSalary(found.monthlyMinor.toString()) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text("Use ${moneyText(found.monthlyMinor, "RWF")}")
                }
            }
        } else {
            Text(
                "No salary found in your I&M alerts yet, so type it in. When it is paid into I&M, the app picks it up from the alert.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SaveCard(state: PlanUiState, onSavePercent: (Int) -> Unit, onOpenIndependence: (Int) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Save each month", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${state.savePercent}%", style = MaterialTheme.typography.titleMedium)
        }
        state.plan?.let {
            Text(
                if (it.saveMinor > 0) "${moneyText(it.saveMinor, "RWF")}, put aside as soon as the salary arrives" else "Nothing saved",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = state.savePercent.toFloat(),
            onValueChange = { onSavePercent((it / 5).roundToInt() * 5) },
            valueRange = 0f..SalaryPlanner.MAX_SAVE_PERCENT.toFloat(),
            steps = SalaryPlanner.MAX_SAVE_PERCENT / 5 - 1,
            modifier = Modifier.semantics { contentDescription = "Share of the salary saved" },
        )
        Text(
            "20% is a common goal. Start lower if money is tight, and raise it as the plan settles. " +
                "What you move to savings or Binance counts as saved once it's filed under Savings & crypto.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.savePercent > 0) {
            TextButton(onClick = { onOpenIndependence(state.savePercent) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text("When could I live off ${state.savePercent}% saved?")
            }
        }
    }
}

@Composable
private fun PlanSummaryCard(plan: SalaryPlan, unsortedMinor: Long = 0, onOpenSort: () -> Unit = {}) {
    val colors = planColors()
    AppCard(Modifier.fillMaxWidth()) {
        Text("You can spend up to", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            RollingAmount(plan.spendMinor, "RWF")
            Spacer(Modifier.width(8.dp))
            Text("a month", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
        }
        Text(
            "About ${roughMoneyText(plan.perDayMinor, "RWF")} a day.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        val segments = listOf(
            Segment("Payments to make", plan.paymentsMinor, colors.payments),
            Segment("Essentials", plan.essentialMinor, colors.essential),
            Segment("Flexible", plan.flexibleMinor, colors.flexible),
            Segment("Left over", plan.leftOverMinor, colors.leftOver),
            Segment("Saved", plan.saveMinor, colors.save),
        ).filter { it.minor > 0 }
        val hide = LocalHideAmounts.current
        ShareBar(
            segments.map { it.color to it.minor },
            description = segments.joinToString(", ") { if (hide) it.name else "${it.name} ${Money.format(it.minor, "RWF")}" },
            height = 14.dp,
        )
        Spacer(Modifier.height(12.dp))
        segments.forEach { segment ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(segment.color))
                Spacer(Modifier.width(10.dp))
                Text(segment.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(moneyText(segment.minor, "RWF"), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = AppTheme.colors.grid)
        Spacer(Modifier.height(12.dp))
        Text(fitText(plan), style = MaterialTheme.typography.bodyMedium)
        if (unsortedWorthSorting(unsortedMinor, plan.usualMinor)) {
            Spacer(Modifier.height(12.dp))
            Text(
                "About ${roughMoneyText(unsortedMinor, "RWF")} a month of this was never sorted, so it counts as Other spending. " +
                    "Sorting it tells the plan what's essential, and money you moved to your own accounts or Binance stops counting as spending.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onOpenSort, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Sort spending") }
        }
    }
}

/** Unsorted spending is worth a mention once it is at least 10,000 a month and a tenth of the usual. */
internal fun unsortedWorthSorting(unsortedMinor: Long, usualMinor: Long): Boolean =
    unsortedMinor >= 10_000 && unsortedMinor * 10 >= usualMinor

@Composable
private fun fitText(plan: SalaryPlan): String {
    // The gap is taken from the rounded figure shown, so the sentence adds up (646,000 and
    // 550,000 give 96,000). If rounding swallows a small gap, both figures are shown exact.
    val usualShown = Money.rough(plan.usualMinor, "RWF")
    val roughGap = usualShown - plan.spendMinor
    val usual = if (roughGap > 0 || plan.fit == PlanFit.FITS) moneyText(usualShown, "RWF") else moneyText(plan.usualMinor, "RWF")
    val gap = moneyText(if (roughGap > 0) roughGap else plan.overMinor, "RWF")
    val months = if (plan.monthsOfHistory == 1) "last month" else "the last ${plan.monthsOfHistory} months"
    return when (plan.fit) {
        PlanFit.FITS ->
            "You usually spend about $usual a month ($months), so this fits. " +
                "${moneyText(plan.leftOverMinor, "RWF")} is left for small things and surprises."
        PlanFit.TRIMMED -> {
            val flexibleUsual = roughMoneyText(plan.flexibleUsualMinor, "RWF")
            "You usually spend about $usual a month, $gap more than this. " +
                when {
                    plan.flexibleMinor > 0 ->
                        "Essentials keep what they usually take, and flexible spending gets what's left: " +
                            "${moneyText(plan.flexibleMinor, "RWF")}, down from about $flexibleUsual."
                    plan.leftOverMinor > 0 ->
                        "Essentials keep what they usually take. All flexible spending, usually about $flexibleUsual, " +
                            "shares the ${moneyText(plan.leftOverMinor, "RWF")} left over."
                    else ->
                        "Essentials keep what they usually take, which leaves nothing for flexible spending (usually about $flexibleUsual)."
                } +
                if (plan.flexibleMinor * 2 < plan.flexibleUsualMinor) " ${roomHelp(plan)}" else ""
        }
        PlanFit.TIGHT ->
            "You usually spend about $usual a month, $gap more than this. " +
                "Essentials alone usually take about ${roughMoneyText(plan.essentialUsualMinor, "RWF")}, so they come down too " +
                "and flexible spending gets nothing. ${roomHelp(plan)}"
        PlanFit.SHORT ->
            (
                if (plan.shortMinor > 0) {
                    "Your payments to make and saving come to ${moneyText(plan.shortMinor, "RWF")} more than your salary, so nothing is left to spend. "
                } else {
                    "Your payments to make and saving take all of your salary, so nothing is left to spend. "
                }
                ) + if (plan.saveMinor > 0) "Save less this month, or pay part of a payment next month." else "Pay part of a payment next month, or check the amounts."
        PlanFit.NO_HISTORY ->
            "There isn't a full month of spending to go on yet, so only the total is planned. " +
                "Come back after a month for an amount per category."
    }
}

/** What would make room, for a plan that cuts deep. */
private fun roomHelp(plan: SalaryPlan): String =
    if (plan.paymentsMinor > 0) "Saving less, or paying part of a payment next month, would leave more." else "Saving less for a while would leave more."

private data class Segment(val name: String, val minor: Long, val color: Color)

@Composable
private fun PlanLinesCard(
    title: String,
    subtitle: String,
    lines: List<PlanLine>,
    /** Whether a line without an amount of its own still has the left-over to draw on. */
    shareLeftOver: Boolean,
    onOpenCategory: (Category) -> Unit = {},
) {
    if (lines.isEmpty()) return
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 16.dp)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(moneyText(lines.sumOf { it.planMinor }, "RWF"), style = MaterialTheme.typography.titleSmall)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        lines.forEachIndexed { i, line ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 74.dp, end = 20.dp), color = AppTheme.colors.grid)
            Row(
                Modifier.fillMaxWidth()
                    .opensNext()
                    .clickable(onClickLabel = "See ${line.category.name}") { onOpenCategory(line.category) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryAvatar(line.category, size = 40.dp)
                Spacer(Modifier.width(14.dp))
                // Rough, like every "usually" in the app; the cut is taken from the figure shown.
                val usual = Money.rough(line.usualMinor, "RWF")
                val cut = usual - line.planMinor
                Column(Modifier.weight(1f)) {
                    Text(line.category.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Usually ${moneyText(usual, "RWF")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                val fromLeftOver = shareLeftOver && line.planMinor == 0L
                Column(horizontalAlignment = Alignment.End) {
                    if (fromLeftOver) {
                        Text(
                            "From the left over",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(moneyText(line.planMinor, "RWF"), style = MaterialTheme.typography.titleSmall)
                    }
                    if (cut >= 500 && !fromLeftOver) {
                        Text(
                            "${moneyText(cut, "RWF")} less",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

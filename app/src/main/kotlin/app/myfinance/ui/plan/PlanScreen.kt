package app.myfinance.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import app.myfinance.insights.Hue
import app.myfinance.insights.Names
import app.myfinance.insights.PlanFit
import app.myfinance.insights.PlanGroup
import app.myfinance.insights.PlanLine
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedStatus
import app.myfinance.insights.SalaryPlan
import app.myfinance.insights.SalaryPlanner
import app.myfinance.ui.Format
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PercentRuler
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.ShareBar
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.aboveKeyboard
import app.myfinance.ui.components.markOf
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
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
    /** Those of [payments] whose name points to a category with payments in it, for you to say whether those are it. */
    val categoryAsks: List<CategoryAsk> = emptyList(),
) {
    companion object {
        fun from(ledger: Ledger, today: LocalDate): PlanBasis {
            // Payments to make are planned on their own, so they don't also count as usual spending: neither the ones
            // linked to them, nor earlier payments of the same amount or under their category (last term's school fees).
            val usual = SalaryPlanner.usualSpending(ledger.usualForPlan, today)
            val maybePaid = MaybePaid.of(ledger, today)
            return PlanBasis(
                usual.byCategory,
                usual.months,
                SalaryPlanner.findSalary(ledger.categorized, today),
                ledger.planned.forMonth(YearMonth.from(today)),
                usual.unsortedMinor,
                maybePaid,
                CategoryAsk.of(ledger, today, maybePaid),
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
    /** Whether what is filed under a category is one of [payments], for you to say. */
    val categoryAsks: List<CategoryAsk> = emptyList(),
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
            categoryAsks = basis.categoryAsks,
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

    /** Adds a payment to make ([id] null), or changes one. [categoryKey] is the category that pays it, as you chose it or not. */
    fun savePayment(id: Long?, name: String, amountMinor: Long, monthly: Boolean, categoryKey: String?) {
        viewModelScope.launch {
            if (id == null) {
                analytics.addPlannedPayment(name, amountMinor, monthly, categoryKey = categoryKey)
            } else {
                analytics.updatePlannedPayment(id, name, amountMinor, monthly, categoryKey)
            }
        }
    }

    fun removePayment(id: Long) {
        viewModelScope.launch { analytics.removePlannedPayment(id) }
    }

    fun answer(maybe: MaybePaid, yes: Boolean) {
        viewModelScope.launch { analytics.answer(maybe.txId, maybe.paymentId, yes) }
    }

    fun answer(ask: CategoryAsk, yes: Boolean) {
        viewModelScope.launch { analytics.setPlannedCategory(ask.paymentId, ask.answer(yes)) }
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
        onCategoryAsk = viewModel::answer,
        // The averages come from the last full months, so a category opens on last month.
        onOpenCategory = { onOpenCategory(it.key, YearMonth.now().minusMonths(1)) },
        onOpenSort = onOpenSort,
        onOpenIndependence = onOpenIndependence,
    )
}

@Composable
fun PlanContent(
    state: PlanUiState,
    onBack: () -> Unit = {},
    onSalary: (String) -> Unit = {},
    onSavePercent: (Int) -> Unit = {},
    onUse: () -> Unit = {},
    onSavePayment: (id: Long?, name: String, amountMinor: Long, monthly: Boolean, categoryKey: String?) -> Unit = { _, _, _, _, _ -> },
    onRemovePayment: (Long) -> Unit = {},
    onMaybePaid: (MaybePaid, yes: Boolean) -> Unit = { _, _ -> },
    onCategoryAsk: (CategoryAsk, yes: Boolean) -> Unit = { _, _ -> },
    onOpenCategory: (Category) -> Unit = {},
    onOpenSort: () -> Unit = {},
    onOpenIndependence: (sharePercent: Int) -> Unit = {},
) {
    var confirming by remember { mutableStateOf(false) }
    var addingPayment by remember { mutableStateOf(false) }
    var editingPayment by remember { mutableStateOf<PlannedPayment?>(null) }
    val scroll = rememberScrollState()
    Scaffold(
        Modifier.aboveKeyboard(),
        topBar = { AppTopBar("Plan from your salary", onBack = onBack, over = scroll) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(top = 4.dp, bottom = 24.dp),
            ready = !state.loading,
            gap = 0.dp,
        ) {
            SalaryPart(state, onSalary)
            PaymentsPart(state.payments, onAdd = { addingPayment = true }, onEdit = { editingPayment = it })
            state.maybePaid.forEach { MaybePaidCard(it, onMaybePaid, Modifier.padding(horizontal = ScreenPadding).padding(top = CardGap)) }
            state.categoryAsks.forEach { CategoryAskCard(it, onCategoryAsk, Modifier.padding(horizontal = ScreenPadding).padding(top = CardGap)) }
            SavePart(state, onSavePercent, onOpenIndependence)
            val plan = state.plan
            if (plan != null) {
                PlanSummary(plan, state.unsortedMinor, onOpenSort)
                if (plan.lines.isNotEmpty()) {
                    PlanLines(
                        "Essentials",
                        "Rent, food, transport, bills: they come first",
                        plan.lines.filter { it.group == PlanGroup.ESSENTIAL },
                        shareLeftOver = plan.leftOverMinor > 0,
                        onOpenCategory,
                    )
                    PlanLines(
                        "Flexible",
                        "Spending you choose: it shares what essentials leave",
                        plan.lines.filter { it.group == PlanGroup.FLEXIBLE },
                        shareLeftOver = plan.fit == PlanFit.TRIMMED && plan.leftOverMinor > 0,
                        onOpenCategory,
                    )
                    Small(
                        "Tap a category to see what's in it. Money moved to your own accounts or to Binance isn't spending: " +
                            "file it under Transfers or Savings & crypto and the plan leaves it out.",
                        Modifier.padding(horizontal = PageEdge).padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
                MainButton(
                    "Use this plan",
                    onClick = { if (state.hasBudgets) confirming = true else onUse() },
                    Modifier.padding(horizontal = ScreenPadding),
                    enabled = plan.spendMinor > 0,
                )
                Small(
                    "Your monthly budget becomes ${moneyText(plan.spendMinor, "RWF")}" +
                        (if (plan.lines.isNotEmpty()) ", and each category above with an amount gets it as a budget" else "") +
                        (if (plan.paymentsMinor > 0) ". Payments to make don't count against them" else "") +
                        ". Change any of them later in Budgets.",
                    Modifier.padding(horizontal = PageEdge).padding(top = 12.dp),
                )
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
            onSave = { name, amount, monthly, categoryKey ->
                addingPayment = false
                editingPayment = null
                onSavePayment(editing?.id, name, amount, monthly, categoryKey)
            },
            onRemove = {
                editingPayment = null
                editing?.let { onRemovePayment(it.id) }
            },
        )
    }
    val plan = state.plan
    if (confirming && plan != null) {
        AppDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Replace your budgets?") },
            text = {
                Text(
                    "Your monthly budget and the budgets for the categories in this plan change to the plan's amounts, " +
                        "and a category the plan gives nothing loses its budget. Budgets for other categories stay as they are.",
                )
            },
            confirmButton = {
                SmallButton("Use this plan", onClick = {
                    confirming = false
                    onUse()
                }, strong = true)
            },
            dismissButton = { SmallButton("Cancel", onClick = { confirming = false }) },
        )
    }
}

/** What explains a figure or a choice without being needed to use it. */
@Composable
private fun Small(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)

@Composable
private fun SalaryPart(state: PlanUiState, onSalary: (String) -> Unit) {
    PagePart("Your take-home pay", subtitle = "What lands in your account each month, after tax.") {
        AppTextField(
            value = state.salaryText,
            onValueChange = onSalary,
            singleLine = true,
            label = { Text("Each month") },
            suffix = { Text("RWF") },
            visualTransformation = ThousandsSeparators,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding),
        )
        Spacer(Modifier.height(10.dp))
        val found = state.found
        val edge = Modifier.padding(horizontal = PageEdge)
        if (found != null) {
            Small(
                "Your alerts show about ${moneyText(found.monthlyMinor, "RWF")} a month" +
                    (found.payer?.let { " from ${Names.display(it)}" } ?: "") +
                    ", last on ${Format.dayMonth(found.lastDate)}.",
                edge,
            )
            if (state.salaryText != found.monthlyMinor.toString()) {
                SmallButton("Use ${moneyText(found.monthlyMinor, "RWF")}", onClick = { onSalary(found.monthlyMinor.toString()) }, Modifier.padding(horizontal = ScreenPadding).padding(top = 6.dp))
            }
        } else {
            Small("No salary found in your alerts yet, so type it in. Once one arrives and is filed under Salary, the app picks it up.", edge)
        }
    }
}

@Composable
private fun SavePart(state: PlanUiState, onSavePercent: (Int) -> Unit, onOpenIndependence: (Int) -> Unit) {
    PagePart("Save each month") {
        val edge = Modifier.padding(horizontal = PageEdge)
        Text("${state.savePercent}%", edge, style = MaterialTheme.typography.displayMedium)
        state.plan?.let {
            Text(
                if (it.saveMinor > 0) "${moneyText(it.saveMinor, "RWF")}, put aside as soon as the salary arrives" else "Nothing saved",
                edge,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Spacer(Modifier.height(12.dp))
        PercentRuler(
            state.savePercent,
            onSavePercent,
            0..SalaryPlanner.MAX_SAVE_PERCENT,
            "Share of the salary saved",
            step = 5,
            gap = 30.dp,
        )
        Spacer(Modifier.height(8.dp))
        Small(
            "20% is a common goal. Start lower if money is tight, and raise it as the plan settles. " +
                "What you move to savings or Binance counts as saved once it's filed under Savings & crypto.",
            edge,
        )
        if (state.savePercent > 0) {
            SmallButton(
                "When could I live off ${state.savePercent}% saved?",
                onClick = { onOpenIndependence(state.savePercent) },
                Modifier.padding(horizontal = ScreenPadding).padding(top = 6.dp),
                icon = AppIcons.PiggyBank,
            )
        }
    }
}

@Composable
private fun PlanSummary(plan: SalaryPlan, unsortedMinor: Long = 0, onOpenSort: () -> Unit = {}) {
    val colors = AppTheme.colors
    PagePart("You can spend up to") {
        Column(Modifier.padding(horizontal = PageEdge)) {
            RollingAmount(plan.spendMinor, "RWF", style = MaterialTheme.typography.displayLarge)
            Text("a month, about ${roughMoneyText(plan.perDayMinor, "RWF")} a day.", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            val segments = listOf(
                Segment("Payments to make", plan.paymentsMinor, markOf(Hue.YELLOW)),
                Segment("Essentials", plan.essentialMinor, markOf(Hue.BLUE)),
                Segment("Flexible", plan.flexibleMinor, colors.ink),
                Segment("Left over", plan.leftOverMinor, colors.chartMuted),
                Segment("Saved", plan.saveMinor, markOf(Hue.AQUA)),
            ).filter { it.minor > 0 }
            val hide = LocalHideAmounts.current
            ShareBar(
                segments.map { it.color to it.minor },
                description = segments.joinToString(", ") { if (hide) it.name else "${it.name} ${Money.format(it.minor, "RWF")}" },
            )
            Spacer(Modifier.height(10.dp))
            segments.forEach { segment ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(segment.color))
                    Spacer(Modifier.width(10.dp))
                    Text(segment.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    AmountText(segment.minor, "RWF", style = Figures.row, showCurrency = false)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(fitText(plan), style = MaterialTheme.typography.bodyLarge)
            if (unsortedWorthSorting(unsortedMinor, plan.usualMinor)) {
                Spacer(Modifier.height(12.dp))
                Small(
                    "About ${roughMoneyText(unsortedMinor, "RWF")} a month of this was never sorted, so the plan can't tell what it was for. " +
                        "Sorting it tells the plan what's essential, and money you moved to your own accounts or Binance stops counting as spending.",
                )
                Spacer(Modifier.height(4.dp))
                SmallButton("Sort spending", onOpenSort)
            }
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
            "On average you spend about $usual a month ($months), so this fits. " +
                "${moneyText(plan.leftOverMinor, "RWF")} is left for small things and surprises."
        PlanFit.TRIMMED -> {
            val flexibleUsual = roughMoneyText(plan.flexibleUsualMinor, "RWF")
            "On average you spend about $usual a month, $gap more than this. " +
                when {
                    plan.flexibleMinor > 0 ->
                        "Essentials keep what they take on average, and flexible spending gets what's left: " +
                            "${moneyText(plan.flexibleMinor, "RWF")}, down from about $flexibleUsual."
                    plan.leftOverMinor > 0 ->
                        "Essentials keep what they take on average. All flexible spending, about $flexibleUsual on average, " +
                            "shares the ${moneyText(plan.leftOverMinor, "RWF")} left over."
                    else ->
                        "Essentials keep what they take on average, which leaves nothing for flexible spending (about $flexibleUsual on average)."
                } +
                if (plan.flexibleMinor * 2 < plan.flexibleUsualMinor) " ${roomHelp(plan)}" else ""
        }
        PlanFit.TIGHT ->
            "On average you spend about $usual a month, $gap more than this. " +
                "Essentials alone take about ${roughMoneyText(plan.essentialUsualMinor, "RWF")} on average, so they come down too " +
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
private fun PlanLines(
    title: String,
    subtitle: String,
    lines: List<PlanLine>,
    /** Whether a line without an amount of its own still has the left-over to draw on. */
    shareLeftOver: Boolean,
    onOpenCategory: (Category) -> Unit = {},
) {
    if (lines.isEmpty()) return
    val muted = AppTheme.colors.muted
    PagePart(title, subtitle = "${moneyText(lines.sumOf { it.planMinor }, "RWF")}. $subtitle") {
        lines.forEach { line ->
            Row(
                Modifier.fillMaxWidth()
                    .opensNext()
                    .clickable(onClickLabel = "See ${line.category.name}") { onOpenCategory(line.category) }
                    .padding(horizontal = PageEdge, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryAvatar(line.category)
                Spacer(Modifier.width(14.dp))
                // Rough, as it is about a month to come; the cut is taken from the figure shown.
                val usual = Money.rough(line.usualMinor, "RWF")
                val cut = usual - line.planMinor
                WordsAndEnd(
                    end = {
                        if (shareLeftOver && line.planMinor == 0L) {
                            Text("From the left over", style = MaterialTheme.typography.bodySmall, color = muted)
                        } else {
                            AmountText(line.planMinor, "RWF", style = Figures.row, showCurrency = false)
                            if (cut >= 500) Text("${moneyText(cut, "RWF")} less", style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    },
                ) {
                    Text(line.category.name, style = MaterialTheme.typography.titleMedium)
                    Text("On average ${moneyText(usual, "RWF")}", style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
    }
}

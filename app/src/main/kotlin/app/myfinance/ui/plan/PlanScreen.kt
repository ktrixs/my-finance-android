package app.myfinance.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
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
import app.myfinance.insights.SalaryPlan
import app.myfinance.insights.SalaryPlanner
import app.myfinance.ui.Format
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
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
import javax.inject.Inject
import kotlin.math.roundToInt

/** What the plan is made from: your spending history and the salary the alerts show. */
data class PlanBasis(val usual: Map<Category, Long>, val months: Int, val found: FoundSalary?) {
    companion object {
        fun from(ledger: Ledger, today: LocalDate): PlanBasis {
            val (usual, months) = SalaryPlanner.usualSpending(ledger.categorized, today)
            return PlanBasis(usual, months, SalaryPlanner.findSalary(ledger.categorized, today))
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
            plan = salary?.let { SalaryPlanner.plan(it, savePercent, basis.usual, basis.months) },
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
fun PlanScreen(onBack: () -> Unit, viewModel: PlanViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.applied) { if (state.applied) onBack() }
    PlanContent(
        state = state,
        onBack = onBack,
        onSalary = viewModel::setSalary,
        onSavePercent = viewModel::setSavePercent,
        onUse = viewModel::usePlan,
    )
}

/** The colours of the salary bar: three categorical slots and a neutral for what's unassigned. */
private data class PlanColors(val essential: Color, val flexible: Color, val leftOver: Color, val save: Color)

@Composable
private fun planColors(): PlanColors {
    val colors = AppTheme.colors
    // Slots 1 to 3 of the validated chart palette, light and dark steps (blue, orange, aqua); the
    // left-over is the muted chart neutral. Every segment is also named with its amount below the bar.
    return PlanColors(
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
) {
    var confirming by remember { mutableStateOf(false) }
    Scaffold(
        topBar = { AppTopBar("Plan from your salary", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            SalaryCard(state, onSalary)
            SaveCard(state, onSavePercent)
            val plan = state.plan
            if (plan != null) {
                PlanSummaryCard(plan)
                if (plan.lines.isNotEmpty()) {
                    PlanLinesCard("Essentials", "Rent, food, transport, bills: trimmed last", plan.lines.filter { it.group == PlanGroup.ESSENTIAL })
                    PlanLinesCard("Flexible", "Spending you choose: trimmed first when money is short", plan.lines.filter { it.group == PlanGroup.FLEXIBLE })
                }
                Button(
                    onClick = { if (state.hasBudgets) confirming = true else onUse() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Use this plan") }
                Text(
                    "Your monthly budget becomes ${moneyText(plan.spendMinor, "RWF")}" +
                        (if (plan.lines.isNotEmpty()) ", and each category above gets its amount as a budget" else "") +
                        ". Change any of them later in Budgets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    val plan = state.plan
    if (confirming && plan != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Replace your budgets?") },
            text = {
                Text(
                    "Your monthly budget and the budgets for the categories in this plan change to the plan's amounts. " +
                        "Budgets for other categories stay as they are.",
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
                "No salary in your alerts yet, so type it in. If it is paid into I&M, the app finds it once Gmail is connected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SaveCard(state: PlanUiState, onSavePercent: (Int) -> Unit) {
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
            "20% is a common goal. Start lower if money is tight, and raise it as the plan settles.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlanSummaryCard(plan: SalaryPlan) {
    val colors = planColors()
    AppCard(Modifier.fillMaxWidth()) {
        Text("You can spend up to", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            AmountText(plan.spendMinor, "RWF", style = MaterialTheme.typography.displaySmall, currencyScale = 0.5f)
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
            Segment("Essentials", plan.essentialMinor, colors.essential),
            Segment("Flexible", plan.flexibleMinor, colors.flexible),
            Segment("Left over", plan.leftOverMinor, colors.leftOver),
            Segment("Saved", plan.saveMinor, colors.save),
        ).filter { it.minor > 0 }
        SplitBar(segments)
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
    }
}

@Composable
private fun fitText(plan: SalaryPlan): String {
    val usual = roughMoneyText(plan.usualMinor, "RWF")
    val months = if (plan.monthsOfHistory == 1) "last month" else "the last ${plan.monthsOfHistory} months"
    return when (plan.fit) {
        PlanFit.FITS ->
            "You usually spend about $usual a month ($months), so this fits. " +
                "${moneyText(plan.leftOverMinor, "RWF")} is left for small things and surprises."
        PlanFit.TRIMMED ->
            "You usually spend about $usual a month, ${roughMoneyText(plan.overMinor, "RWF")} more than this. " +
                "The plan trims flexible spending to fit and keeps essentials as they are."
        PlanFit.TIGHT ->
            "You usually spend about $usual a month, ${roughMoneyText(plan.overMinor, "RWF")} more than this. " +
                "Halving flexible spending isn't enough, so essentials come down too. Saving less for a while may be easier."
        PlanFit.NO_HISTORY ->
            "There isn't a full month of spending to go on yet, so only the total is planned. " +
                "Come back after a month for an amount per category."
    }
}

private data class Segment(val name: String, val minor: Long, val color: Color)

/** How the salary splits, as one bar: a 2 dp gap of card colour between parts, rounded ends. */
@Composable
private fun SplitBar(segments: List<Segment>) {
    Row(
        Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp))
            .semantics { contentDescription = segments.joinToString(", ") { "${it.name} ${Money.format(it.minor, "RWF")}" } },
    ) {
        segments.forEachIndexed { i, segment ->
            if (i > 0) Spacer(Modifier.width(2.dp))
            Box(Modifier.weight(segment.minor.toFloat()).fillMaxHeight().background(segment.color))
        }
    }
}

@Composable
private fun PlanLinesCard(title: String, subtitle: String, lines: List<PlanLine>) {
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
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Column(horizontalAlignment = Alignment.End) {
                    Text(moneyText(line.planMinor, "RWF"), style = MaterialTheme.typography.titleSmall)
                    if (cut >= 500) {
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

/** Shows "850000" as "850,000" while you type; the field keeps digits only. */
internal object ThousandsSeparators : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val out = StringBuilder()
        val toTransformed = IntArray(digits.length + 1)
        digits.forEachIndexed { i, c ->
            if (i > 0 && (digits.length - i) % 3 == 0) out.append(',')
            toTransformed[i] = out.length
            out.append(c)
        }
        toTransformed[digits.length] = out.length
        val shown = out.toString()
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = toTransformed[offset.coerceIn(0, digits.length)]

                override fun transformedToOriginal(offset: Int): Int = shown.take(offset.coerceIn(0, shown.length)).count { it != ',' }
            },
        )
    }
}

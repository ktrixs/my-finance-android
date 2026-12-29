package app.myfinance.ui.budgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.example.FirstDay
import app.myfinance.insights.BudgetState
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Category
import app.myfinance.insights.Hue
import app.myfinance.insights.LeftToday
import app.myfinance.insights.SalaryPlanner
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppSheet
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LocalExplainExample
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.ShareBar
import app.myfinance.ui.components.SheetTitle
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.StateLabel
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.markOf
import app.myfinance.ui.components.moneyNumber
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.partsOf
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberLabels
import app.myfinance.ui.components.rememberTrend
import app.myfinance.ui.components.roughMoneyNumber
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.home.LeftText
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.OpenLand
import app.myfinance.ui.land.addedUp
import app.myfinance.ui.land.rememberSunLine
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.plan.PaymentStateLabel
import app.myfinance.ui.plan.paymentCaption
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.system.rememberNotifyAccess
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val analytics: AnalyticsRepository,
    private val settings: SettingsRepository,
    private val watcher: BudgetWatcher,
    firstDay: FirstDay,
    ledger: LedgerRepository,
    binance: BinanceRepository,
) : ViewModel() {
    val state: StateFlow<BudgetsUiState> = combine(
        combine(firstDay.ledger, analytics.ledger.filterNotNull(), ::Pair),
        analytics.budgets,
        settings.settings.map { it.budgetAlerts to PlanSettings.of(it) }.distinctUntilChanged(),
        ledger.walletSummaries,
        binance.state,
    ) { (shown, own), budgets, (alerts, plan), summaries, onBinance ->
        // With a budget or a plan of your own the page is about that, and no example any more.
        val book = if (budgets.isEmpty() && plan.salaryMinor == null) shown else own
        BudgetsStateBuilder.build(book, budgets, alerts, LocalDate.now(), plan, summaries, onBinance)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetsUiState())

    fun setBudget(categoryKey: String?, limitMinor: Long) {
        viewModelScope.launch {
            analytics.setBudget(categoryKey, limitMinor)
            watcher.checkSoon()
        }
    }

    fun removeBudget(categoryKey: String?) {
        viewModelScope.launch { analytics.removeBudget(categoryKey) }
    }

    fun setAlerts(on: Boolean) {
        viewModelScope.launch {
            settings.setBudgetAlerts(on)
            if (on) watcher.checkSoon()
        }
    }
}

@Composable
fun BudgetsScreen(onOpenPlan: () -> Unit = {}, viewModel: BudgetsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    val notify = rememberNotifyAccess(viewModel::setAlerts)
    BudgetsContent(
        state = state.copy(alertsOn = state.alertsOn && notify.can),
        onOpenPlan = onOpenPlan,
        onSetBudget = { category, limit ->
            viewModel.setBudget(category, limit)
            // The alerts are on from the start, but Android wants to be asked: with the first budget it is clear what for.
            if (state.alertsOn && !notify.can) notify.ask(insists = false)
        },
        onRemoveBudget = viewModel::removeBudget,
        onAlerts = { on -> if (on && !notify.can) notify.ask() else viewModel.setAlerts(on) },
    )
}

/** Which budget the editor sheet is open for: null key = the overall budget. */
private data class Editing(val category: Category?, val current: Long?, val suggested: Long?, val average: Long?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsContent(
    state: BudgetsUiState,
    onOpenPlan: () -> Unit = {},
    onSetBudget: (String?, Long) -> Unit = { _, _ -> },
    onRemoveBudget: (String?) -> Unit = {},
    onAlerts: (Boolean) -> Unit = {},
) {
    val list = rememberTabListState(Tab.BUDGETS)
    val scroll = rememberBarOver(list)
    var editing by remember { mutableStateOf<Editing?>(null) }
    var picking by remember { mutableStateOf(false) }
    val explain = LocalExplainExample.current
    val summary = state.summary
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { TabTopBar("Budgets", scroll, list, actions = { if (state.example) ExamplePill() }) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = summary != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp),
            gap = 0.dp,
        ) {
            val overall = state.overall
            item("overall") {
                val above = padding.calculateTopPadding()
                val edit = {
                    // Nothing of an example is filled in for your own.
                    editing = if (state.example) Editing(null, null, null, null) else Editing(null, overall?.limitMinor, state.overallSuggestedMinor, state.overallAverageMinor)
                }
                if (summary != null && overall == null) NoBudgetPart(state.overallAverageMinor, above, edit) else LeftPart(overall, state, above, edit)
            }
            if (summary == null) return@ArrivingList
            if (overall != null) item("spent") { SpentOfBudget(overall, Modifier.arrives()) }
            item("categories-title") {
                val total = state.categories.sumOf { it.limitMinor }
                val monthly = state.overall?.limitMinor
                PartTitle(
                    "By category",
                    Modifier.arrives().padding(top = 6.dp, bottom = 10.dp),
                    // How the category budgets sit inside the monthly one, so the two never quietly disagree.
                    subtitle = when {
                        state.categories.isEmpty() -> "Limits for the categories you want to watch"
                        monthly == null -> "Together ${moneyText(total, "RWF")}"
                        total > monthly -> "Together ${moneyText(total, "RWF")}, more than your monthly budget of ${moneyText(monthly, "RWF")}"
                        else -> "Together ${moneyText(total, "RWF")} of your ${moneyText(monthly, "RWF")} monthly budget"
                    },
                    action = "Add".takeIf { !state.example },
                    onAction = { picking = true },
                )
            }
            items(state.categories, key = { it.budget.categoryKey ?: "" }) { status ->
                CategoryBudget(
                    status,
                    onClick = { if (state.example) explain() else editing = Editing(status.category, status.limitMinor, null, null) },
                    Modifier.animateItem().arrives().padding(horizontal = ScreenPadding).padding(bottom = 8.dp),
                )
            }
            item("plan") {
                if (state.salaryMinor == null) {
                    NoticeCard(
                        "Plan from your salary",
                        "Tell the app what you earn. It works out what to save and what each category can take, from how you usually spend.",
                        action = "Make a plan",
                        onAction = onOpenPlan,
                        modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 16.dp),
                        icon = AppIcons.Briefcase,
                        hue = Hue.GREEN,
                    )
                } else {
                    PlanPart(state.salaryMinor, state, onOpenPlan)
                }
            }
            item("alerts") {
                SwitchRow(
                    "Budget alerts",
                    "At 80%, and when a budget runs out",
                    state.alertsOn,
                    onAlerts,
                    Modifier.arrives().padding(top = 18.dp),
                    icon = AppIcons.BellRinging,
                )
            }
        }
    }

    if (picking) {
        CandidateSheet(state.candidates, onPick = { candidate ->
            picking = false
            editing = Editing(candidate.category, null, candidate.suggestedMinor, candidate.averageMinor)
        }, onDismiss = { picking = false })
    }
    editing?.let { e ->
        BudgetEditorSheet(
            category = e.category,
            currentMinor = e.current,
            suggestedMinor = e.suggested,
            averageMinor = e.average,
            onSave = {
                onSetBudget(e.category?.key, it)
                editing = null
            },
            onRemove = if (e.current != null) ({
                onRemoveBudget(e.category?.key)
                editing = null
            }) else null,
            onDismiss = { editing = null },
        )
    }
}

/** What the salary is for: what must be paid first, what is saved and what is left to spend, and how far this month is with them. */
@Composable
private fun PlanPart(salaryMinor: Long, state: BudgetsUiState, onOpen: () -> Unit) {
    val payments = state.payments
    val plan = SalaryPlanner.plan(salaryMinor, state.savePercent, emptyMap(), 0, payments.sumOf { it.dueMinor })
    val budget = state.overall?.limitMinor
    val colors = AppTheme.colors
    PagePart("Your plan", subtitle = "For a salary of ${moneyText(salaryMinor, "RWF")}", action = "Change", onAction = onOpen) {
        val shares = listOf(
            PlanShare("To spend", plan.spendMinor, colors.ink),
            PlanShare("To save, ${state.savePercent}%", plan.saveMinor, markOf(Hue.AQUA)),
            PlanShare("Payments to make", plan.paymentsMinor, markOf(Hue.YELLOW)),
        ).filter { it.minor > 0 }
        Column(Modifier.padding(horizontal = PageEdge)) {
            Spacer(Modifier.height(4.dp))
            ShareBar(shares.map { it.color to it.minor }, shares.map { "${it.name}: ${moneyText(it.minor, "RWF")}" }.joinToString(", "))
            Spacer(Modifier.height(10.dp))
            shares.forEach { share ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(share.color, CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(share.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    AmountText(share.minor, "RWF", style = Figures.row, showCurrency = false)
                }
            }
            // A plan changes with the month (a one-off paid, a payment added); budgets stay until you use it again.
            if (budget != null && plan.spendMinor > 0 && budget != plan.spendMinor) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Your monthly budget is ${moneyText(budget, "RWF")}, not the plan's ${moneyText(plan.spendMinor, "RWF")}. Open the plan and use it to match.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        payments.forEach { status ->
            PlanLine(AppIcons.Banknote, Hue.YELLOW, status.payment.name, moneyText(status.dueMinor, "RWF") + " · " + paymentCaption(status)) { PaymentStateLabel(status) }
        }
        if (plan.saveMinor > 0) {
            PlanLine(
                AppIcons.PiggyBank,
                Hue.AQUA,
                "Saved so far",
                "${moneyText(state.savedMinor, "RWF")} of ${moneyText(plan.saveMinor, "RWF")} · " +
                    if (state.spentFromBinance) "after what you spent from Binance" else "filed under Savings & crypto",
            ) { SavedStateLabel(state.savedMinor, plan.saveMinor) }
        }
    }
}

private class PlanShare(val name: String, val minor: Long, val color: Color)

/** Something the plan sets money aside for, and how far it is this month. */
@Composable
private fun PlanLine(icon: ImageVector, hue: Hue, name: String, about: String, state: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        HueAvatar(icon, hue)
        Spacer(Modifier.width(14.dp))
        WordsAndEnd(end = { state() }) {
            RowName(name)
            Text(about, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
        }
    }
}

/** Whether this month's saving is done. */
@Composable
private fun SavedStateLabel(savedMinor: Long, targetMinor: Long) {
    val done = savedMinor >= targetMinor
    StateLabel(
        if (done) AppIcons.CheckCircle else AppIcons.Clock,
        if (done) "Saved" else "${moneyNumber(targetMinor - savedMinor)} to go",
        if (done) AppTheme.colors.moneyIn else AppTheme.colors.muted,
    )
}

/** On track, nearly used up, or over. */
@Composable
fun BudgetStateLabel(state: BudgetState, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    when (state) {
        BudgetState.ON_TRACK -> StateLabel(AppIcons.CheckCircle, "On track", colors.moneyIn, modifier)
        BudgetState.WATCH -> StateLabel(AppIcons.Warning, "Watch it", colors.warning, modifier)
        BudgetState.OVER -> StateLabel(AppIcons.WarningCircle, "Over", colors.bad, modifier)
    }
}

/** What is left of the month's budget and how much of that is for today, on the sky over the way it goes down. */
@Composable
private fun LeftPart(status: BudgetStatus?, state: BudgetsUiState, above: Dp, onEdit: () -> Unit) {
    val summary = state.summary
    val left = remember(status, summary) {
        if (status == null || summary == null) emptyList() else summary.dailySpent.take(summary.daysElapsed).addedUp().map { status.limitMinor - it }
    }
    var read by remember(left) { mutableStateOf<Int?>(null) }
    val days = summary?.daysInMonth ?: 1
    val line = rememberSunLine(
        rememberTrend(
            left,
            remember(left) { List(left.size) { it / days.toFloat() } },
            remember(left) { left.partsOf(maxOf(status?.limitMinor ?: 0, 1).toDouble()) },
            onRead = { read = it?.coerceAtLeast(1) },
        ),
    )
    val colors = AppTheme.colors
    val labels = rememberLabels()
    LandPart(
        above,
        LeftHill.HIGH,
        scenery = { density, size, top -> LeftHill(density, size, top, line, days, colors, labels) },
        hills = if (line.known) with(line) { Modifier.readsDays("What was left of the budget after each day") } else Modifier,
    ) {
        Column(Modifier.padding(horizontal = PageEdge)) {
            val then = read?.let(left::getOrNull)
            val minor = then ?: status?.leftMinor
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        minor == null -> ""
                        then != null -> (if (minor < 0) "Over on " else "Left on ") + Format.dayMonth(state.today.withDayOfMonth(read ?: 1))
                        minor < 0 -> "Over your monthly budget"
                        else -> "Left until ${Format.dayMonth(state.today.withDayOfMonth(days))}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                SmallButton(if (state.example) "Set yours" else "Change", onEdit, Modifier.offset(x = PageEdge - ScreenPadding))
            }
            RollingAmount(minor?.let(::abs), "RWF", style = MaterialTheme.typography.displayLarge, quick = then != null)
            Text(status?.let { forToday(it, state.left) } ?: AnnotatedString(""), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** "17,800 RWF of it is left for today": Home's figure, and what it goes by where that isn't the budget. */
@Composable
private fun forToday(status: BudgetStatus, left: LeftToday?): AnnotatedString = buildAnnotatedString {
    val days = if (status.daysLeft == 1) "1 day" else "${status.daysLeft} days"
    val safe = left?.safe
    when {
        status.leftMinor <= 0 -> append(if (status.daysLeft > 0) "The budget is used up with $days to go." else "Today is the last day of the month.")
        left == null -> Unit
        safe != null && left.shortMinor > 0 -> append("Your money is ${moneyText(left.shortMinor, "RWF")} short before ${LeftText.payday(safe)}, so none of it is for today.")
        else -> {
            val figure = @Composable { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(moneyText(LeftText.figure(left), "RWF")) } }
            if (left.leftMinor < 0) {
                append("Today is ")
                figure()
                append(" over its share")
            } else {
                figure()
                append(" of it is left for today")
            }
            append(if (safe == null || left.goesByBudget) "." else ", as your money has to last until ${LeftText.payday(safe)}.")
        }
    }
}

/** How much of the budget is spent, and where that leads. */
@Composable
private fun SpentOfBudget(status: BudgetStatus, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = AppTheme.colors.ink, fontWeight = FontWeight.SemiBold)) { append("${moneyNumber(status.spentMinor)} spent") }
            append(" of ${moneyText(status.limitMinor, "RWF")}.")
            if (status.daysLeft > 0 && status.projectedMinor > status.spentMinor) append(" At this pace you end on ${moneyText(status.projectedMinor, "RWF")}.")
        },
        modifier.padding(horizontal = PageEdge).padding(top = 10.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = AppTheme.colors.muted,
    )
}

/** What a monthly budget is for, for someone who has none. */
@Composable
private fun NoBudgetPart(averageMinor: Long?, above: Dp, onSet: () -> Unit) {
    val colors = AppTheme.colors
    LandPart(above, OpenLand.HIGH, scenery = { density, size, top -> OpenLand(density, size, top, colors) }) {
        Column(Modifier.padding(horizontal = PageEdge)) {
            Text("Set a monthly budget", style = MaterialTheme.typography.headlineSmall)
            Text(
                (averageMinor?.takeIf { it > 0 }?.let { "You spend about ${roughMoneyText(it, "RWF")} a month. " } ?: "") +
                    "A budget shows each day whether you're on track, and warns you at 80%.",
                Modifier.padding(top = 4.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            SmallButton("Set a budget", onSet, strong = true)
        }
    }
}

/**
 * A category's budget as a field that fills up with its colour. Its words are in the ink of that colour as far as it goes,
 * and in the page's ink from there on. What is over the limit is said in red as well.
 */
@Composable
private fun CategoryBudget(status: BudgetStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val category = status.category ?: return
    val colors = AppTheme.colors
    val fill = colors.hue(category.hue)
    val part by grownTo(status.used.coerceIn(0.0, 1.0).toFloat())
    val press = remember { MutableInteractionSource() }
    Box(
        modifier
            .fillMaxWidth()
            .indication(press, Sinks)
            .clip(BudgetShape)
            .background(colors.box)
            .clickable(press, indication = null, onClickLabel = "Change the ${category.name} budget", onClick = onClick),
    ) {
        BudgetWords(status, category, colors.ink)
        BudgetWords(
            status,
            category,
            fill.ink,
            Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent {
                clipRect(right = size.width * part) {
                    drawRect(fill.field)
                    this@drawWithContent.drawContent()
                }
            },
        )
    }
}

@Composable
private fun BudgetWords(status: BudgetStatus, category: Category, ink: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(categoryIcon(category), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        WordsAndEnd(end = { LeftOfBudget(status, ink) }) {
            RowName(category.name, color = ink)
            Text(
                "${moneyNumber(status.spentMinor)} of ${moneyNumber(status.limitMinor)}",
                style = MaterialTheme.typography.bodySmall,
                color = ink.copy(alpha = 0.8f),
            )
        }
    }
}

/** What there still is of a category's budget, or in red how far it is over. */
@Composable
private fun LeftOfBudget(status: BudgetStatus, ink: Color) {
    val colors = AppTheme.colors
    if (status.leftMinor < 0) {
        // It stands on the whole colour of its category, which is bright: red words at night, as red isn't dark enough there.
        val (paper, words) = if (colors.dark) colors.page to colors.bad else colors.bad to colors.page
        Text(
            "${moneyNumber(-status.leftMinor)} over",
            style = MaterialTheme.typography.labelLarge,
            color = words,
            maxLines = 1,
            modifier = Modifier.background(paper, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (status.state == BudgetState.WATCH) {
            Icon(AppIcons.Warning, contentDescription = "Nearly used up", tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text("${moneyNumber(status.leftMinor)} left", style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, modifier = Modifier.padding(end = 4.dp))
    }
}

private val BudgetShape = RoundedCornerShape(20.dp)

/** What a category takes in a month. When this month already took more, that comes first, as it does in the order of the list. */
@Composable
private fun usuallySpent(c: BudgetCandidate): String {
    val usual = c.averageMinor?.takeIf { it > 0 }
    val thisMonth = "${moneyText(c.spentMinor, "RWF")} this month"
    return when {
        usual != null && c.spentMinor > usual -> "$thisMonth, usually ${roughMoneyNumber(usual)}"
        usual != null -> "About ${roughMoneyText(usual, "RWF")} a month"
        c.spentMinor > 0 -> thisMonth
        else -> "Nothing spent recently"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CandidateSheet(candidates: List<BudgetCandidate>, onPick: (BudgetCandidate) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppSheet(onDismiss, sheet) { CandidateList(candidates, onPick) }
}

/** What stands on that sheet. */
@Composable
internal fun CandidateList(candidates: List<BudgetCandidate>, onPick: (BudgetCandidate) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        SheetTitle("Which category?", subtitle = "What you spend most on comes first.")
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(candidates, key = { it.category.key }) { c ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = PageEdge, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryAvatar(c.category)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.category.name, style = MaterialTheme.typography.titleMedium)
                        Text(usuallySpent(c), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
                    }
                }
            }
        }
    }
}

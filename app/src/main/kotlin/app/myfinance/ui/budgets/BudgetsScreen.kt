package app.myfinance.ui.budgets

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.BudgetState
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Category
import app.myfinance.insights.Hue
import app.myfinance.insights.SalaryPlanner
import app.myfinance.reminders.Reminders
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppSheet
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.BudgetBar
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.HueAvatar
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
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.markOf
import app.myfinance.ui.components.moneyNumber
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.roughMoneyNumber
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.plan.PaymentStateLabel
import app.myfinance.ui.plan.paymentCaption
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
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
) : ViewModel() {
    val state: StateFlow<BudgetsUiState> = combine(
        analytics.ledger.filterNotNull(),
        analytics.budgets,
        settings.settings.map { Triple(it.budgetAlerts, it.salaryMinor, it.savePercent) }.distinctUntilChanged(),
    ) { book, budgets, (alerts, salary, savePercent) ->
        BudgetsStateBuilder.build(book, budgets, alerts, LocalDate.now(), salary, savePercent)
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
    val context = LocalContext.current
    var canNotify by remember { mutableStateOf(Reminders.canNotify(context)) }
    LifecycleResumeEffect(context) {
        canNotify = Reminders.canNotify(context)
        onPauseOrDispose {}
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify = granted
        viewModel.setAlerts(granted)
    }
    // Only Android 13 and later ask; before that the app may always notify.
    val askToNotify = { if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    BudgetsContent(
        state = state.copy(alertsOn = state.alertsOn && canNotify),
        onOpenPlan = onOpenPlan,
        onSetBudget = { category, limit ->
            viewModel.setBudget(category, limit)
            // The alerts are on from the start, but Android wants to be asked: with the first budget it is clear what for.
            if (state.alertsOn && !canNotify) askToNotify()
        },
        onRemoveBudget = viewModel::removeBudget,
        onAlerts = { on -> if (on && !canNotify) askToNotify() else viewModel.setAlerts(on) },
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
    val summary = state.summary
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            AppTopBar(
                "Budgets",
                scrollBehavior = scroll,
                subtitle = summary?.let { "${it.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} · ${it.daysInMonth - it.daysElapsed} days to go" },
            )
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = summary != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp),
            gap = 0.dp,
        ) {
            if (summary == null) return@ArrivingList
            item("overall") {
                val overall = state.overall
                if (overall != null) {
                    OverallPart(overall, state.today, onEdit = { editing = Editing(null, overall.limitMinor, state.overallSuggestedMinor, state.overallAverageMinor) })
                } else {
                    NoticeCard(
                        "Set a monthly budget",
                        state.overallAverageMinor?.takeIf { it > 0 }?.let {
                            "You spend about ${roughMoneyText(it, "RWF")} a month. A budget shows each day whether you're on track, and warns you at 80%."
                        } ?: "A budget shows each day whether you're on track, and warns you at 80%.",
                        action = "Set a budget",
                        onAction = { editing = Editing(null, null, state.overallSuggestedMinor, state.overallAverageMinor) },
                        modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 8.dp),
                        icon = AppIcons.PiggyBank,
                        hue = Hue.AQUA,
                    )
                }
            }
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
                    action = "Add",
                    onAction = { picking = true },
                )
            }
            items(state.categories, key = { it.budget.categoryKey ?: "" }) { status ->
                CategoryBudget(
                    status,
                    onClick = { editing = Editing(status.category, status.limitMinor, null, null) },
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

/** What is left of the month's budget, how fast it goes, and what a day may still cost. */
@Composable
private fun OverallPart(status: BudgetStatus, today: LocalDate, onEdit: () -> Unit) {
    val colors = AppTheme.colors
    val end = today.withDayOfMonth(today.lengthOfMonth())
    val over = status.leftMinor < 0
    Column(Modifier.fillMaxWidth().arrives().padding(horizontal = PageEdge)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (over) "Over your monthly budget" else "Left until ${Format.dayMonth(end)}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            SmallButton("Change", onEdit, Modifier.offset(x = PageEdge - ScreenPadding))
        }
        RollingAmount(abs(status.leftMinor), "RWF", style = MaterialTheme.typography.displayLarge, color = if (over) colors.bad else colors.ink)
        Spacer(Modifier.height(10.dp))
        BudgetBar(status.used, status.state, today.dayOfMonth / today.lengthOfMonth().toFloat())
        Spacer(Modifier.height(8.dp))
        Row {
            Text("${moneyNumber(status.spentMinor)} spent", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("of ${moneyNumber(status.limitMinor)}", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        if (status.daysLeft > 0) {
            Spacer(Modifier.height(12.dp))
            val strong = SpanStyle(color = colors.ink, fontWeight = FontWeight.SemiBold)
            Text(
                buildAnnotatedString {
                    if (status.leftMinor > 0) {
                        withStyle(strong) { append("${moneyText(status.leftMinor / status.daysLeft, "RWF")} a day") }
                        append(" keeps you on budget for the ${status.daysLeft} days left.")
                    } else {
                        append("The budget is used up with ${status.daysLeft} days to go.")
                    }
                    if (status.projectedMinor > status.spentMinor) append(" At this pace you end on ${moneyText(status.projectedMinor, "RWF")}.")
                },
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}

/** A category's budget as a field that fills up with its colour. What is over the limit is said in red as well. */
@Composable
private fun CategoryBudget(status: BudgetStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val category = status.category ?: return
    val colors = AppTheme.colors
    val fill = colors.hue(category.hue).field
    val part by grownTo(status.used.coerceIn(0.0, 1.0).toFloat())
    val press = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .indication(press, Sinks)
            .clip(BudgetShape)
            .background(colors.box)
            .drawBehind { drawRect(fill, size = Size(size.width * part, size.height)) }
            .clickable(press, indication = null, onClickLabel = "Change the ${category.name} budget", onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(categoryIcon(category), contentDescription = null, tint = colors.ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        WordsAndEnd(end = { LeftOfBudget(status) }) {
            RowName(category.name, color = colors.ink)
            Text(
                "${moneyNumber(status.spentMinor)} of ${moneyNumber(status.limitMinor)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink.copy(alpha = 0.8f),
            )
        }
    }
}

/** What there still is of a category's budget, or in red how far it is over. */
@Composable
private fun LeftOfBudget(status: BudgetStatus) {
    val colors = AppTheme.colors
    if (status.leftMinor < 0) {
        Text(
            "${moneyNumber(-status.leftMinor)} over",
            style = MaterialTheme.typography.labelLarge,
            color = colors.page,
            maxLines = 1,
            modifier = Modifier.background(colors.bad, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (status.state == BudgetState.WATCH) {
            Icon(AppIcons.Warning, contentDescription = "Nearly used up", tint = colors.ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text("${moneyNumber(status.leftMinor)} left", style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1, modifier = Modifier.padding(end = 4.dp))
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

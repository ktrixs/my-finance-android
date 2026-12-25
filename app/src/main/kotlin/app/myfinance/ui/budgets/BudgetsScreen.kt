package app.myfinance.ui.budgets

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Money
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.BudgetState
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.Category
import app.myfinance.insights.Hue
import app.myfinance.insights.PlannedStatus
import app.myfinance.insights.SalaryPlanner
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.plan.PaymentStateLabel
import app.myfinance.ui.plan.paymentCaption
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.Meter
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.theme.AppTheme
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
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.setAlerts(granted)
    }
    BudgetsContent(
        state = state,
        onOpenPlan = onOpenPlan,
        onSetBudget = viewModel::setBudget,
        onRemoveBudget = viewModel::removeBudget,
        onAlerts = { on ->
            val needsPermission = on && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needsPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.setAlerts(on)
        },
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
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = summary != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp),
        ) {
            if (summary == null) return@ArrivingList
            item("plan") {
                PlanCard(
                    state.salaryMinor,
                    state.savePercent,
                    state.payments,
                    onOpenPlan,
                    Modifier.padding(horizontal = ScreenPadding),
                    state.savedMinor,
                    state.spentFromBinance,
                    state.overall?.limitMinor,
                )
            }
            item("overall") {
                val overall = state.overall
                if (overall != null) {
                    OverallCard(overall, state.today, Modifier.padding(horizontal = ScreenPadding)) {
                        editing = Editing(null, overall.limitMinor, state.overallSuggestedMinor, state.overallAverageMinor)
                    }
                } else {
                    AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                        HueAvatar(AppIcons.Savings, Hue.AQUA, size = 44.dp)
                        Spacer(Modifier.height(14.dp))
                        Text("Set a monthly budget", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.overallAverageMinor?.takeIf { it > 0 }?.let {
                                "You spend about ${roughMoneyText(it, "RWF")} a month. A budget shows each day whether you're on track, and warns you at 80%."
                            } ?: "A budget shows each day whether you're on track, and warns you at 80%.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = {
                            editing = Editing(null, null, state.overallSuggestedMinor, state.overallAverageMinor)
                        }) { Text("Set a budget") }
                    }
                }
            }
            item("categories-title") {
                val total = state.categories.sumOf { it.limitMinor }
                val monthly = state.overall?.limitMinor
                SectionHeader(
                    "Category budgets",
                    Modifier.arrives().padding(start = ScreenPadding + 4.dp, end = ScreenPadding, top = 8.dp),
                    // How the category budgets sit inside the monthly one, so the two never quietly disagree.
                    subtitle = when {
                        state.categories.isEmpty() -> "Limits for the categories you want to watch"
                        monthly == null -> "Together ${moneyText(total, "RWF")}"
                        total > monthly -> "Together ${moneyText(total, "RWF")}, more than your monthly budget of ${moneyText(monthly, "RWF")}"
                        else -> "Together ${moneyText(total, "RWF")} of your ${moneyText(monthly, "RWF")} monthly budget"
                    },
                )
            }
            if (state.categories.isNotEmpty()) {
                item("categories") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 8.dp)) {
                        state.categories.forEachIndexed { i, status ->
                            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = AppTheme.colors.grid)
                            CategoryBudgetRow(status, onClick = { editing = Editing(status.category, status.limitMinor, null, null) })
                        }
                    }
                }
            }
            item("add") {
                FilledTonalButton(
                    onClick = { picking = true },
                    modifier = Modifier.fillMaxWidth().arrives().padding(horizontal = ScreenPadding).height(52.dp),
                ) {
                    Icon(AppIcons.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add a category budget")
                }
            }
            item("alerts") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HueAvatar(AppIcons.NotificationsActive, Hue.BLUE, size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Budget alerts", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "A notification when a budget reaches 80% and when it runs out.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = state.alertsOn, onCheckedChange = onAlerts)
                    }
                }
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

/** Your salary plan in one line with this month's payments to make, or an invitation to make one. */
@Composable
private fun PlanCard(
    salaryMinor: Long?,
    savePercent: Int,
    payments: List<PlannedStatus>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    savedMinor: Long = 0,
    spentFromBinance: Boolean = false,
    monthlyBudgetMinor: Long? = null,
) {
    if (salaryMinor == null) {
        AppCard(modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HueAvatar(AppIcons.Work, Hue.GREEN, size = 44.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Plan from your salary", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tell the app what you earn. It works out what to save and what each category can take, from how you usually spend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Button(onClick = onOpen) { Text("Make a plan") }
        }
    } else {
        val plan = SalaryPlanner.plan(salaryMinor, savePercent, emptyMap(), 0, payments.sumOf { it.dueMinor })
        AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HueAvatar(AppIcons.Work, Hue.GREEN, size = 40.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Your plan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Salary ${moneyText(salaryMinor, "RWF")}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        buildString {
                            if (plan.paymentsMinor > 0) append("Payments ${moneyText(plan.paymentsMinor, "RWF")}, ")
                            append("save ${moneyText(plan.saveMinor, "RWF")} ($savePercent%), spend up to ${moneyText(plan.spendMinor, "RWF")}")
                        }.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(AppIcons.ChevronRight, contentDescription = "Change the plan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // A plan changes with the month (a one-off paid, a payment added); budgets stay until you use it again.
            if (monthlyBudgetMinor != null && plan.spendMinor > 0 && monthlyBudgetMinor != plan.spendMinor) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Your monthly budget is ${moneyText(monthlyBudgetMinor, "RWF")}, not the plan's ${moneyText(plan.spendMinor, "RWF")}. " +
                        "Open the plan and use it to match.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (payments.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = AppTheme.colors.grid)
                payments.forEach { status ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(status.payment.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(moneyText(status.dueMinor, "RWF") + " · " + paymentCaption(status), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        PaymentStateLabel(status)
                    }
                }
            }
            if (plan.saveMinor > 0) {
                if (payments.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = AppTheme.colors.grid)
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Saved so far", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${moneyText(savedMinor, "RWF")} of ${moneyText(plan.saveMinor, "RWF")} · " +
                                if (spentFromBinance) "after what you spent from Binance" else "filed under Savings & crypto",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    SavedStateLabel(savedMinor, plan.saveMinor)
                }
            }
        }
    }
}

/** Whether this month's saving is done: an icon and words, never colour alone. */
@Composable
private fun SavedStateLabel(savedMinor: Long, targetMinor: Long) {
    val colors = AppTheme.colors
    val done = savedMinor >= targetMinor
    val tint = if (done) (if (colors.dark) Color(0xFF6FD69A) else Color(0xFF0E7A44)) else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (done) AppIcons.CheckCircle else AppIcons.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            if (done) "Saved" else "${moneyText(targetMinor - savedMinor, "RWF")} to go",
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}

/** On track, nearly used up, or over: an icon and a word, never colour alone. */
@Composable
fun BudgetStateLabel(state: BudgetState, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val (icon, text, tint) = when (state) {
        BudgetState.ON_TRACK -> Triple(AppIcons.CheckCircle, "On track", if (colors.dark) Color(0xFF6FD69A) else Color(0xFF0E7A44))
        BudgetState.WATCH -> Triple(AppIcons.Warning, "Watch it", if (colors.dark) colors.warning else Color(0xFF8C5E00))
        BudgetState.OVER -> Triple(AppIcons.Error, "Over", if (colors.dark) Color(0xFFF28B8B) else Color(0xFFB3261E))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@Composable
private fun OverallCard(status: BudgetStatus, today: LocalDate, modifier: Modifier = Modifier, onEdit: () -> Unit) {
    AppCard(modifier, onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Monthly budget", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            BudgetStateLabel(status.state)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            RollingAmount(abs(status.leftMinor), "RWF")
            Spacer(Modifier.width(8.dp))
            Text(
                if (status.leftMinor >= 0) "left" else "over",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Meter(status.used, status.state, height = 10.dp)
        Spacer(Modifier.height(8.dp))
        Row {
            Text("Spent ${moneyText(status.spentMinor, "RWF")}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text("of ${moneyText(status.limitMinor, "RWF")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (status.daysLeft > 0) {
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = AppTheme.colors.grid)
            Spacer(Modifier.height(12.dp))
            val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())
            val perDay = if (status.leftMinor > 0) status.leftMinor / status.daysLeft else 0L
            Text(
                if (status.leftMinor > 0) {
                    "${moneyText(perDay, "RWF")} a day keeps you on budget for the ${status.daysLeft} days left."
                } else {
                    "The budget is used up with ${status.daysLeft} days to go."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (status.projectedMinor > status.spentMinor) {
                Text(
                    "At this pace: ${moneyText(status.projectedMinor, "RWF")} by ${Format.dayMonth(endOfMonth)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CategoryBudgetRow(status: BudgetStatus, onClick: () -> Unit) {
    val category = status.category ?: return
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Change ${category.name} budget", onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(category, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(category.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BudgetStateLabel(status.state)
            }
            Spacer(Modifier.height(8.dp))
            Meter(status.used, status.state)
            Spacer(Modifier.height(6.dp))
            Row {
                Text(
                    "${moneyNumber(status.spentMinor)} of ${moneyText(status.limitMinor, "RWF")}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Text(
                    if (status.leftMinor >= 0) "${moneyNumber(status.leftMinor)} left" else "${moneyNumber(-status.leftMinor)} over",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** An RWF amount without its currency, for tight lines where the currency is said once. */
@Composable
private fun moneyNumber(minor: Long): String = if (LocalHideAmounts.current) "•••" else Money.number(minor, "RWF")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CandidateSheet(candidates: List<BudgetCandidate>, onPick: (BudgetCandidate) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text("Which category?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
        Text(
            "Ordered by what you usually spend.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(candidates, key = { it.category.key }) { c ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryAvatar(c.category, size = 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.category.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            c.averageMinor?.takeIf { it > 0 }?.let { "About ${roughMoneyText(it, "RWF")} a month" }
                                ?: if (c.spentMinor > 0) "${moneyText(c.spentMinor, "RWF")} this month" else "Nothing spent recently",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

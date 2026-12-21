package app.myfinance.ui.home

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.insights.Hue
import app.myfinance.insights.InsightKind
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryRankRow
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.DeltaChip
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.InsightCard
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PaceChart
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.Sparkline
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.components.walletHue
import app.myfinance.ui.components.walletIcon
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where Home's cards lead. Every action defaults to doing nothing, for previews and screenshots. */
data class HomeActions(
    val onToggleHide: () -> Unit = {},
    val onTurnOnMomo: () -> Unit = {},
    val onOpenReview: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onOpenCategory: (String) -> Unit = {},
    val onOpenInsights: () -> Unit = {},
    val onOpenActivity: () -> Unit = {},
    val onOpenBudgets: () -> Unit = {},
    val onOpenSort: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
)

@Composable
fun HomeScreen(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun momoReadable() = SystemSettings.notificationAccessGranted(context) ||
        (viewModel.sms.available && viewModel.sms.permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    var momoOn by remember { mutableStateOf(momoReadable()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { momoOn = momoReadable() }
    HomeContent(
        state = state,
        momoAlertsOff = state.momoShown && !momoOn,
        actions = actions.copy(onTurnOnMomo = { SystemSettings.openNotificationAccess(context) }),
    )
}

private val TODAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

private fun greeting(time: LocalTime) = when (time.hour) {
    in 4..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(state: HomeUiState, momoAlertsOff: Boolean, actions: HomeActions, now: LocalTime = LocalTime.now()) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            AppTopBar(
                title = greeting(now),
                subtitle = state.today.format(TODAY),
                scrollBehavior = scroll,
                actions = { CircleIconButton(AppIcons.Settings, "Settings", actions.onOpenSettings) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item("hero") { BalanceCard(state, actions.onToggleHide, Modifier.padding(horizontal = ScreenPadding)) }
            if (state.wallets.isNotEmpty()) {
                item("wallets") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = ScreenPadding),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.wallets, key = { it.id }) { card ->
                            WalletCard(
                                card,
                                onClick = when (card.action) {
                                    CardAction.NONE -> null
                                    CardAction.CONNECT_BANK -> actions.onOpenSettings
                                },
                            )
                        }
                    }
                }
            }
            if (momoAlertsOff) {
                item("momo-off") {
                    NoticeCard(
                        title = "MoMo alerts are off",
                        text = "Turn on notification access so new MoMo SMS show up here within seconds.",
                        action = "Turn on",
                        onAction = actions.onTurnOnMomo,
                        icon = AppIcons.NotificationsActive,
                        modifier = Modifier.padding(horizontal = ScreenPadding),
                    )
                }
            }
            state.loans?.let { loans ->
                item("loans") { LoansCard(loans, actions.onOpenLoans, Modifier.padding(horizontal = ScreenPadding)) }
            }
            when (val notice = state.bankNotice) {
                BankNotice.NotConnected -> item("bank") {
                    NoticeCard(
                        title = "See your I&M balance here",
                        text = "I&M emails an alert for every transaction. Connect the Gmail that receives them, " +
                            "and your bank balance and payments show up here.",
                        action = "Connect Gmail",
                        onAction = actions.onOpenSettings,
                        icon = AppIcons.AccountBalance,
                        modifier = Modifier.padding(horizontal = ScreenPadding),
                    )
                }
                is BankNotice.Failed -> item("bank") {
                    NoticeCard(
                        title = "Can't read your I&M emails",
                        text = notice.message + " Check the app password in Settings.",
                        action = "Open Settings",
                        onAction = actions.onOpenSettings,
                        icon = AppIcons.Error,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = ScreenPadding),
                    )
                }
                null -> Unit
            }
            if (state.reviewCount > 0) {
                item("review") {
                    NoticeCard(
                        title = "${state.reviewCount} alert${if (state.reviewCount == 1) "" else "s"} to look at",
                        text = "These came from MoMo or I&M in a layout the app doesn't know yet.",
                        action = "Review",
                        onAction = actions.onOpenReview,
                        icon = AppIcons.Info,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = ScreenPadding),
                    )
                }
            }
            if (!state.loading && !state.hasTransactions) {
                item("empty") {
                    EmptyState(
                        AppIcons.ReceiptLong,
                        "Nothing here yet",
                        if (state.momoShown) "Your next MoMo SMS or bank alert shows up here within seconds." else "Your transactions will show up here.",
                    )
                }
            }
            val summary = state.summary
            if (state.hasTransactions && summary != null) {
                item("month") { MonthCard(state, actions.onOpenInsights, Modifier.padding(horizontal = ScreenPadding)) }
                if (state.insights.isNotEmpty()) {
                    item("insights-title") {
                        SectionHeader("Worth knowing", Modifier.padding(start = ScreenPadding + 4.dp, end = ScreenPadding, top = 8.dp))
                    }
                    item("insights") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = ScreenPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.insights, key = { it.kind.name + it.title }) { insight ->
                                InsightCard(insight, onClick = {
                                    val key = insight.categoryKey
                                    when {
                                        insight.kind == InsightKind.UNSORTED -> actions.onOpenSort()
                                        insight.kind == InsightKind.BUDGET && key == null -> actions.onOpenBudgets()
                                        key != null -> actions.onOpenCategory(key)
                                        else -> actions.onOpenInsights()
                                    }
                                })
                            }
                        }
                    }
                }
                if (state.topCategories.isNotEmpty()) {
                    item("where") {
                        AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                            SectionHeader(
                                "Where it went",
                                Modifier.padding(start = 20.dp, end = 8.dp),
                                subtitle = summary.month.format(MONTH),
                                action = "See all",
                                onAction = actions.onOpenInsights,
                            )
                            Spacer(Modifier.height(4.dp))
                            val max = state.topCategories.maxOf { it.amountMinor }
                            state.topCategories.forEach { total ->
                                CategoryRankRow(total, max, summary.currency, onClick = { actions.onOpenCategory(total.category.key) })
                            }
                        }
                    }
                }
                if (state.upcoming.isNotEmpty()) {
                    item("upcoming") {
                        AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                            SectionHeader(
                                "Coming up",
                                Modifier.padding(horizontal = 20.dp),
                                subtitle = "Regular payments, about ${roughMoneyText(state.recurringMonthlyMinor, "RWF")} a month",
                            )
                            Spacer(Modifier.height(4.dp))
                            state.upcoming.forEach { RecurringRow(it, state.today, "RWF") }
                        }
                    }
                }
                item("recent") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 14.dp)) {
                        SectionHeader("Recent", Modifier.padding(start = 20.dp, end = 8.dp), action = "See all", onAction = actions.onOpenActivity)
                        Spacer(Modifier.height(4.dp))
                        state.recent.forEach { item -> TransactionRow(item, onClick = { actions.onOpenTransaction(item.id) }) }
                    }
                }
            }
        }
    }
}

/** The total across accounts on a green gradient, with its 30-day trend and this month's money in and out. */
@Composable
private fun BalanceCard(state: HomeUiState, onToggleHide: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val hidden = LocalHideAmounts.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroEnd)))
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Total balance", style = MaterialTheme.typography.labelLarge, color = colors.onHeroMuted, modifier = Modifier.weight(1f))
            IconButton(onClick = onToggleHide) {
                Icon(
                    if (hidden) AppIcons.VisibilityOff else AppIcons.Visibility,
                    contentDescription = if (hidden) "Show amounts" else "Hide amounts",
                    tint = colors.onHero,
                )
            }
        }
        Column(Modifier.padding(end = 12.dp)) {
            if (state.totalMinor != null) {
                AmountText(state.totalMinor, "RWF", style = MaterialTheme.typography.displayMedium, color = colors.onHero, currencyScale = 0.42f)
            } else {
                Text("—", style = MaterialTheme.typography.displayMedium, color = colors.onHero)
            }
            Text(state.totalNote, style = MaterialTheme.typography.bodySmall, color = colors.onHeroMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (state.trend.count { it != null } >= 2) {
                Spacer(Modifier.height(8.dp))
                Sparkline(state.trend, Color.White, height = 52.dp)
            } else {
                Spacer(Modifier.height(16.dp))
            }
            Spacer(Modifier.height(12.dp))
            val summary = state.summary
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowPill("In this month", summary?.incomeMinor ?: 0, AppIcons.ArrowDownward, Modifier.weight(1f), signed = true)
                FlowPill("Out this month", -(summary?.spentMinor ?: 0), AppIcons.ArrowUpward, Modifier.weight(1f), signed = true)
            }
        }
    }
}

@Composable
private fun FlowPill(label: String, minor: Long, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, signed: Boolean) {
    val colors = AppTheme.colors
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.13f)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onHero, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onHeroMuted, maxLines = 1)
            AmountText(minor, "RWF", style = MaterialTheme.typography.titleSmall, color = colors.onHero, signed = signed, tabular = true, currencyScale = 0.7f)
        }
    }
}

@Composable
private fun WalletCard(card: WalletCardUi, onClick: (() -> Unit)?) {
    AppCard(Modifier.width(172.dp), onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(walletIcon(card.type), walletHue(card.type), size = 32.dp)
            Spacer(Modifier.width(10.dp))
            Text(card.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        if (card.headline != null) {
            Text(card.headline, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (card.amountMinor != null) {
            AmountText(
                card.amountMinor,
                card.currency,
                style = MaterialTheme.typography.titleLarge,
                tabular = true,
                currencyScale = 0.6f,
                color = if (card.amountMinor < 0) AppTheme.colors.critical else Color.Unspecified,
            )
        } else {
            Text("—", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            card.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** What friends owe you and what you owe them, from the loans you marked. */
@Composable
private fun LoansCard(card: LoansCardUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier, onClick = onClick, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Handshake, Hue.GREEN, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Loans", style = MaterialTheme.typography.titleSmall)
                Text(
                    (if (card.people == 1) "1 person" else "${card.people} people") + " · not counted as spending",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (card.owedToYouMinor > 0) {
                    Text("Owed to you", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AmountText(card.owedToYouMinor, "RWF", style = MaterialTheme.typography.titleSmall, color = AppTheme.colors.moneyIn, tabular = true, currencyScale = 0.7f)
                }
                if (card.youOweMinor > 0) {
                    Text("You owe", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AmountText(card.youOweMinor, "RWF", style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.7f)
                }
            }
        }
    }
}

/** This month's spending so far, against last month at the same day, with the pace chart. */
@Composable
private fun MonthCard(state: HomeUiState, onOpenInsights: () -> Unit, modifier: Modifier = Modifier) {
    val summary = state.summary ?: return
    val colors = AppTheme.colors
    AppCard(modifier, onClick = onOpenInsights) {
        Text(
            "Spent in ${summary.month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)} so far",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        AmountText(summary.spentMinor, summary.currency, style = MaterialTheme.typography.displaySmall, currencyScale = 0.5f)
        state.comparison?.let {
            Spacer(Modifier.height(8.dp))
            DeltaChip(it.percent, it.text, upIsGood = false)
        }
        val payments = state.paymentsSpentMinor
        if (payments > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Includes ${moneyText(payments, summary.currency)} of payments to make, which your budget leaves out.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        PaceChart(
            daily = summary.dailySpent,
            previousDaily = summary.previousDailySpent,
            daysElapsed = summary.daysElapsed,
            currency = summary.currency,
            // The line counts payments to make already paid, so it compares like with like; it is
            // named on the chart, so the legend leaves it out then.
            budgetMinor = state.overallBudget?.limitMinor?.plus(payments),
            budgetLabel = if (payments > 0) "Budget + payments" else "Budget",
        )
        Spacer(Modifier.height(10.dp))
        LegendRow(
            buildList {
                add(colors.chart to "This month")
                add(colors.chartMuted to "Last month")
                if (state.overallBudget != null && payments == 0L) add(MaterialTheme.colorScheme.onSurfaceVariant to "Budget")
            },
        )
    }
}

package app.myfinance.ui.home

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.insights.Hue
import app.myfinance.insights.InsightKind
import app.myfinance.insights.SafeToSpend
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayRoute
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryRankRow
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.DeltaChip
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.FromBinanceNote
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.InsightCard
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PaceChart
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.ShareBar
import app.myfinance.ui.components.Sparkline
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.components.walletHue
import app.myfinance.ui.components.walletIcon
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.motion.shines
import app.myfinance.ui.plan.MaybePaid
import app.myfinance.ui.plan.MaybePaidCard
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppColors
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.TabularNumbers
import app.myfinance.ui.theme.moneyInColor
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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
    val onOpenBinance: () -> Unit = {},
    val onPay: (PayRoute) -> Unit = {},
    /** The day the next salary comes; null goes back to the app's guess. */
    val onSetPayday: (LocalDate?) -> Unit = {},
    /** Whether a payment from Binance was the payment to make it looks like. */
    val onMaybePaid: (MaybePaid, yes: Boolean) -> Unit = { _, _ -> },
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
        actions = actions.copy(
            onTurnOnMomo = { SystemSettings.openNotificationAccess(context) },
            onSetPayday = viewModel::setPayday,
            onMaybePaid = viewModel::answer,
        ),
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
    val list = rememberTabListState(Tab.HOME)
    val totalGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    var pickingPayday by remember { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            AppTopBar(
                title = greeting(now),
                // The total stays in sight once its card is scrolled away.
                subtitle = if (totalGone && state.totalMinor != null) "Total ${moneyText(state.totalMinor, "RWF")}" else state.today.format(TODAY),
                scrollBehavior = scroll,
                actions = { CircleIconButton(AppIcons.Settings, "Settings", actions.onOpenSettings) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item("hero") { BalanceCard(state, actions.onToggleHide, Modifier.padding(horizontal = ScreenPadding)) }
            if (state.momoShown) {
                item("pay") { PayButtons(actions.onPay, Modifier.padding(horizontal = ScreenPadding)) }
            }
            if (state.wallets.isNotEmpty()) {
                item("wallets") {
                    MoneyCard(
                        state,
                        onOpen = { card ->
                            when (card.action) {
                                CardAction.NONE -> Unit
                                CardAction.CONNECT_BANK -> actions.onOpenSettings()
                                CardAction.OPEN_BINANCE -> actions.onOpenBinance()
                            }
                        },
                        modifier = Modifier.padding(horizontal = ScreenPadding),
                    )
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
            state.safe?.let { safe ->
                item("safe") {
                    SafeToSpendCard(safe, state.today, actions.onOpenBudgets, onPayday = { pickingPayday = true }, Modifier.padding(horizontal = ScreenPadding))
                }
            }
            state.maybePaid?.let { maybe ->
                item("maybe-paid") { MaybePaidCard(maybe, actions.onMaybePaid, Modifier.padding(horizontal = ScreenPadding)) }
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
                        text = notice.message,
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
                        text = "These came from MoMo, MoKash or I&M in a layout the app doesn't know yet.",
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
                        SectionHeader("Worth knowing", Modifier.arrives().padding(start = ScreenPadding + 4.dp, end = ScreenPadding, top = 8.dp))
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
    val safe = state.safe
    if (pickingPayday && safe != null) {
        val set = { date: LocalDate? ->
            actions.onSetPayday(date)
            pickingPayday = false
        }
        PaydayPicker(safe, state.today, onPick = set, onForget = { set(null) }, onDismiss = { pickingPayday = false })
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
            .shines(once = !state.loading)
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
            if (state.totalMinor != null || state.loading) {
                RollingAmount(state.totalMinor, "RWF", style = MaterialTheme.typography.displayMedium, color = colors.onHero, currencyScale = 0.42f)
            } else {
                Text("—", style = MaterialTheme.typography.displayMedium, color = colors.onHero)
            }
            Text(state.totalNote, style = MaterialTheme.typography.bodySmall, color = colors.onHeroMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // While the figures are being read the card already has its size, so nothing below it jumps.
            if (state.loading || state.trend.count { it != null } >= 2) {
                Spacer(Modifier.height(8.dp))
                if (state.loading) Spacer(Modifier.height(52.dp)) else Sparkline(state.trend, Color.White, height = 52.dp)
            } else {
                Spacer(Modifier.height(16.dp))
            }
            Spacer(Modifier.height(12.dp))
            val nothing = if (state.loading) null else 0L
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowPill("In this month", state.summary?.incomeMinor ?: nothing, AppIcons.ArrowDownward, Modifier.weight(1f))
                FlowPill("Out this month", state.summary?.spentMinor?.unaryMinus() ?: nothing, AppIcons.ArrowUpward, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FlowPill(label: String, minor: Long?, icon: ImageVector, modifier: Modifier) {
    val colors = AppTheme.colors
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onHero, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onHeroMuted, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 11.sp, 0.5.sp))
            RollingAmount(minor, "RWF", style = MaterialTheme.typography.titleSmall.merge(TabularNumbers), color = colors.onHero, signed = true, currencyScale = 0.7f)
        }
    }
}

/** Paying from MoMo, one tap from the balance it comes out of. */
@Composable
private fun PayButtons(onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Always on two lines, so that the four stay alike whatever the width.
        PayButton("Send to\nMTN", AppIcons.Send, Hue.YELLOW, Modifier.weight(1f)) { onPay(PayRoute.MOMO_NUMBER) }
        PayButton("Send to\nAirtel", AppIcons.Send, Hue.RED, Modifier.weight(1f)) { onPay(PayRoute.EKASH_NUMBER) }
        PayButton("Pay a\nshop", AppIcons.Storefront, Hue.GREEN, Modifier.weight(1f)) { onPay(PayRoute.MOMO_PAY) }
        PayButton("To my\nbank", AppIcons.AccountBalance, Hue.BLUE, Modifier.weight(1f)) { onPay(PayRoute.EKASH_ACCOUNT) }
    }
}

@Composable
private fun PayButton(label: String, icon: ImageVector, hue: Hue, modifier: Modifier, onClick: () -> Unit) {
    AppCard(modifier.fillMaxHeight(), onClick = onClick, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            HueAvatar(icon, hue)
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Every account in one card: a bar of each one's share of the total, then a row per account. */
@Composable
private fun MoneyCard(state: HomeUiState, onOpen: (WalletCardUi) -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier, contentPadding = PaddingValues(vertical = 14.dp)) {
        val inBar = state.shares.filter { it.rwfMinor > 0 }
        SectionHeader(
            "Your money",
            Modifier.padding(horizontal = 20.dp),
            subtitle = if (inBar.size >= 2) "Each account's share of your total" else null,
        )
        if (inBar.size >= 2) {
            val colors = AppTheme.colors
            val percents = state.wallets.associate { it.type to it.sharePercent }
            ShareBar(
                inBar.map { walletColor(it.type, colors) to it.rwfMinor },
                "Share of your total: " + inBar.joinToString(", ") { "${walletName(it.type)} ${shareText(percents[it.type] ?: 0)}" },
                Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        state.wallets.forEach { card ->
            WalletRow(card, onClick = if (card.action == CardAction.NONE) null else ({ onOpen(card) }))
        }
    }
}

private fun walletColor(type: Wallet, colors: AppColors): Color = when (type) {
    Wallet.MOMO -> colors.walletMomo
    Wallet.IM_BANK -> colors.walletBank
    Wallet.BINANCE -> colors.walletBinance
    Wallet.MOKASH -> colors.walletMokash
    Wallet.MOMO_ADVANCE -> colors.critical
}

private fun walletName(type: Wallet) = when (type) {
    Wallet.MOMO -> "MoMo"
    Wallet.IM_BANK -> "I&M Bank"
    Wallet.BINANCE -> "Binance"
    Wallet.MOKASH -> "MoKash"
    Wallet.MOMO_ADVANCE -> "Overdraft"
}

/** One account: its icon in the bar's colour, how fresh its figure is, the amount and its share. */
@Composable
private fun WalletRow(card: WalletCardUi, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(walletIcon(card.type), walletHue(card.type), size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(card.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                moneyWords(card.note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            when {
                card.headline != null -> Text(card.headline, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                card.amountMinor != null -> RollingAmount(
                    card.amountMinor,
                    card.currency,
                    style = MaterialTheme.typography.titleSmall.merge(TabularNumbers),
                    currencyScale = 0.7f,
                    color = if (card.amountMinor < 0) AppTheme.colors.critical else Color.Unspecified,
                    atEnd = true,
                )
                else -> Text("—", style = MaterialTheme.typography.titleSmall)
            }
            card.sharePercent?.let { percent ->
                Text(
                    shareText(percent),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun shareText(percent: Int) = if (percent < 1) "under 1%" else "$percent%"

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

/**
 * What can be spent a day until payday, once the payments to make, the bills due before it and the rest of
 * the month's saving are set aside; or how far short the money is.
 */
@Composable
private fun SafeToSpendCard(safe: SafeToSpend, today: LocalDate, onOpen: () -> Unit, onPayday: () -> Unit, modifier: Modifier = Modifier) {
    val short = safe.shortMinor > 0
    val until = SafeText.until(safe, today)
    // The payday's line below is as tall as a finger needs, so it brings most of the space under it.
    AppCard(modifier, onClick = onOpen, contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(if (short) AppIcons.Warning else AppIcons.Today, if (short) Hue.RED else Hue.GREEN, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (short) "Short before payday" else "Safe to spend",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (short) {
                    Text(
                        moneyText(safe.shortMinor, "RWF"),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingAmount(safe.perDayMinor, "RWF", style = MaterialTheme.typography.headlineSmall, currencyScale = 0.55f)
                        Text(" a day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (short) {
                "What must come out before payday is more than MoMo and I&M hold, $until."
            } else {
                "${moneyText(safe.safeMinor, "RWF")} to last $until."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        SafeText.setAside(safe, LocalHideAmounts.current)?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SafeText.fromBinance(safe, LocalHideAmounts.current)?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!short && safe.setAsideMinor > 0 && safe.availableMinor > 0) {
            Spacer(Modifier.height(12.dp))
            SafeBar(safe)
        }
        // The whole card opens Budgets; this line is the payday's own.
        TextButton(onClick = onPayday, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) { Text(paydayAction(safe)) }
    }
}

/** The money on MoMo and I&M: the part set aside, and the part safe to spend. */
@Composable
private fun SafeBar(safe: SafeToSpend) {
    val total = safe.availableMinor.coerceAtLeast(1)
    val aside = safe.setAsideMinor.coerceIn(0, total)
    val colors = AppTheme.colors
    ShareBar(
        listOf(colors.chartMuted to aside, moneyInColor() to total - aside).filter { it.second > 0 },
        "${(aside * 100.0 / total).roundToInt()}% of the money on MoMo and I&M is set aside",
        height = 10.dp,
    )
    Spacer(Modifier.height(6.dp))
    LegendRow(listOf(colors.chartMuted to "Set aside", moneyInColor() to "Safe to spend"))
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
        RollingAmount(summary.spentMinor, summary.currency)
        state.comparison?.let {
            Spacer(Modifier.height(8.dp))
            DeltaChip(it.percent, it.text, upIsGood = false)
        }
        FromBinanceNote(summary)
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

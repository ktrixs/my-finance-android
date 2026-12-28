package app.myfinance.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.insights.Hue
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightKind
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.SafeToSpend
import app.myfinance.parser.Wallet
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryRankRow
import app.myfinance.ui.components.ChangeLine
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.FromBinanceNote
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.InsightCard
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PaceChart
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.ShareBar
import app.myfinance.ui.components.Shrinking
import app.myfinance.ui.components.SlidesOn
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberMomoAccess
import app.myfinance.ui.components.rememberTrend
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.rememberSunLine
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.lightsUp
import app.myfinance.ui.plan.MaybePaid
import app.myfinance.ui.plan.MaybePaidCard
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Where Home leads. Every action defaults to doing nothing, for previews and screenshots. */
data class HomeActions(
    val onToggleHide: () -> Unit = {},
    val onTurnOnMomo: () -> Unit = {},
    val onOpenReview: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    /** To where Gmail is connected for I&M's alerts. */
    val onConnectBank: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onOpenCategory: (String) -> Unit = {},
    val onOpenInsights: () -> Unit = {},
    /** Every transaction. */
    val onOpenActivity: () -> Unit = {},
    /** An account's own page. */
    val onOpenAccount: (Wallet) -> Unit = {},
    val onOpenBudgets: () -> Unit = {},
    /** To the plan that is made from what you earn. */
    val onMakePlan: () -> Unit = {},
    val onOpenSort: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
    val onOpenBinance: () -> Unit = {},
    /** The day the next salary comes; null goes back to the app's guess. */
    val onSetPayday: (LocalDate?) -> Unit = {},
    /** Whether a payment from Binance was the payment to make it looks like. */
    val onMaybePaid: (MaybePaid, yes: Boolean) -> Unit = { _, _ -> },
)

@Composable
fun HomeScreen(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    val toTop by viewModel.toTop.collectAsStateWithLifecycle()
    val momo = rememberMomoAccess(viewModel.sms)
    val context = LocalContext.current
    HomeContent(
        state = state,
        momoAlertsOff = state.momoShown && !momo.sms && !momo.notifications,
        actions = actions.copy(
            onTurnOnMomo = { SystemSettings.openNotificationAccess(context) },
            onSetPayday = viewModel::setPayday,
            onMaybePaid = viewModel::answer,
        ),
        toTop = toTop,
        onTop = viewModel::atTop,
    )
}

internal val LONG_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

/**
 * Everything you have, first as one figure with the month that led to it, then account by account as a stack of notes.
 * Under them is what wants an answer, what came last, what can still be spent, and where this month's money went.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    state: HomeUiState,
    momoAlertsOff: Boolean,
    actions: HomeActions,
    /** Whether the page has to go back to its top by itself, until [onTop]. */
    toTop: Boolean = false,
    onTop: () -> Unit = {},
) {
    val list = rememberTabListState(Tab.HOME)
    val scroll = rememberBarOver(list)
    val totalGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    var pickingPayday by remember { mutableStateOf(false) }
    val hidden = LocalHideAmounts.current
    if (toTop && !state.loading) {
        LaunchedEffect(Unit) {
            list.scrollToItem(0)
            onTop()
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TabTopBar(
                scroll,
                list,
                actions = {
                    CircleIconButton(if (hidden) AppIcons.EyeSlash else AppIcons.Eye, if (hidden) "Show amounts" else "Hide amounts", actions.onToggleHide)
                    CircleIconButton(AppIcons.Gear, "Settings", actions.onOpenSettings)
                },
            ) {
                // The total stays in sight once it is scrolled away.
                val day = state.today.format(LONG_DAY)
                val total = state.totalMinor?.takeIf { totalGone }?.let { moneyText(it, "RWF") }
                SlidesOn(total ?: day, Alignment.CenterStart) {
                    if (it == day) {
                        Shrinking(it, MaterialTheme.typography.bodyLarge, color = AppTheme.colors.muted)
                    } else {
                        Shrinking(it, MaterialTheme.typography.titleLarge)
                    }
                }
            }
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        val fresh = rememberNewcomers(state.recent)
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp,
            ),
            gap = 0.dp,
        ) {
            item("total") { TotalPart(state, padding.calculateTopPadding(), actions.onOpenInsights) }
            if (state.accounts.isNotEmpty()) {
                item("accounts") {
                    // The stack has the words with least in them: an account's own page has the rest.
                    NoteStack(
                        state.wallets.filter { it.type != Wallet.MOMO_ADVANCE },
                        onOpen = { card ->
                            when (card.action) {
                                CardAction.OPEN_ACCOUNT -> actions.onOpenAccount(card.type)
                                CardAction.CONNECT_BANK -> actions.onConnectBank()
                                CardAction.OPEN_BINANCE -> actions.onOpenBinance()
                            }
                        },
                        Modifier.padding(horizontal = ScreenPadding).padding(top = 16.dp),
                    )
                }
            }
            notices(state, momoAlertsOff, actions)
            state.safe?.let { safe -> item("safe") { SafeToSpendPart(safe, state.spendsFrom, state.today, actions.onOpenBudgets, onPayday = { pickingPayday = true }, Modifier.animateItem()) } }
            if (!state.loading && !state.hasTransactions) {
                item("empty") {
                    EmptyState(
                        AppIcons.Receipt,
                        "Nothing here yet",
                        when {
                            momoAlertsOff -> "Once MoMo alerts are on, your payments show up here."
                            state.waitsFor != null -> "Your next ${state.waitsFor} shows up here by itself."
                            else -> "Your transactions will show up here."
                        } + if (state.hasPlan) "" else " Until then, you can plan your month.",
                        Modifier.animateItem(),
                        action = "Make a plan".takeIf { !state.hasPlan },
                        onAction = actions.onMakePlan,
                    )
                }
            }
            val summary = state.summary
            if (state.hasTransactions && summary != null) {
                latest("Latest", state.recent, fresh, onAll = actions.onOpenActivity, actions.onOpenTransaction)
                state.loans?.let { loans -> box("loans") { LoansCard(loans, actions.onOpenLoans) } }
                item("month") { MonthPart(state, summary, actions.onOpenInsights, Modifier.animateItem()) }
                worthKnowing(state.insights, actions)
                if (state.topCategories.isNotEmpty()) {
                    item("where") {
                        PagePart("Where it went", Modifier.animateItem(), action = "See all", onAction = actions.onOpenInsights) {
                            val max = state.topCategories.maxOf { it.amountMinor }
                            state.topCategories.forEach { total ->
                                CategoryRankRow(total, max, summary.currency, onClick = { actions.onOpenCategory(total.category.key) })
                            }
                        }
                    }
                }
                if (state.upcoming.isNotEmpty()) {
                    item("upcoming") {
                        PagePart("Coming up", Modifier.animateItem(), subtitle = "Regular payments, about ${roughMoneyText(state.recurringMonthlyMinor, "RWF")} a month") {
                            state.upcoming.forEach { RecurringRow(it, state.today, "RWF") }
                        }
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

/** A box of its own in the list. */
private fun LazyListScope.box(key: String, content: @Composable () -> Unit) =
    item(key) { Box(Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = 16.dp)) { content() } }

/**
 * Everything you have, as large as the screen allows, and what came in and went out this month, on the sky over the hill that
 * the last 30 days make. The sun stands over today. A finger drawn along the hill takes it back, and with it the figure to
 * what it was on each of those days.
 */
@Composable
private fun TotalPart(state: HomeUiState, above: Dp, onOpenInsights: () -> Unit) {
    val trend = if (state.loading) emptyList() else state.trend
    var read by remember(trend) { mutableStateOf<Int?>(null) }
    val days = rememberSunLine(rememberTrend(trend) { read = it })
    val colors = AppTheme.colors
    LandPart(
        above,
        BalanceHills.HIGH,
        scenery = { density, size, top -> BalanceHills(density, size, top, days, colors) },
        hills = if (days.known) with(days) { Modifier.readsDays("Your total on each of the last ${trend.size} days") } else Modifier,
    ) {
        Column(Modifier.padding(horizontal = PageEdge)) {
            Text(read?.let { dayRead(it, state.trend, state.today) } ?: "Total balance", style = MaterialTheme.typography.titleMedium)
            ReadFigure(state.totalMinor, state.trend, read, "RWF", Figures.total, waiting = state.loading)
            state.totalNote?.let { Text(moneyWords(it), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted) }
        }
        Flows(state, onOpenInsights)
    }
}

/** What came in and what went out this month, in one line that leads to Insights. */
@Composable
private fun Flows(state: HomeUiState, onOpen: () -> Unit) {
    val colors = AppTheme.colors
    val nothing = if (state.loading) null else 0L
    FlowRow(
        Modifier
            .padding(horizontal = PageEdge - 8.dp)
            // Not rounder: with large text this has three lines, and round sides would cut into them.
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Open Insights", onClick = onOpen)
            .heightIn(min = 44.dp)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Flow(state.summary?.incomeMinor ?: nothing, "in", AppIcons.ArrowIn, colors.moneyIn)
        Flow(state.summary?.spentMinor ?: nothing, "out", AppIcons.ArrowOut, colors.ink)
        Text("this month", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

@Composable
private fun Flow(minor: Long?, way: String, icon: ImageVector, ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        RollingAmount(minor, "RWF", style = Figures.row, color = ink, showCurrency = false)
        Text(" $way", style = MaterialTheme.typography.titleMedium, color = ink)
    }
}

/** What stands in the way of the figures being right, or wants a yes or a no. */
private fun LazyListScope.notices(state: HomeUiState, momoAlertsOff: Boolean, actions: HomeActions) {
    if (momoAlertsOff) {
        box("momo-off") {
            NoticeCard(
                title = "MoMo alerts are off",
                text = "Turn on notification access so new MoMo SMS show up here within seconds.",
                action = "Turn on",
                onAction = actions.onTurnOnMomo,
                icon = AppIcons.BellRinging,
                hue = Hue.YELLOW,
            )
        }
    }
    state.bankNotice?.let { box("bank") { BankNoticeCard(it, actions.onConnectBank) } }
    state.maybePaid?.let { box("maybe-paid") { MaybePaidCard(it, actions.onMaybePaid) } }
    if (state.reviewCount > 0) {
        box("review") {
            NoticeCard(
                title = "${state.reviewCount} alert${if (state.reviewCount == 1) "" else "s"} to look at",
                text = "These came from MoMo, MoKash or I&M in a layout the app doesn't know yet.",
                action = "Review",
                onAction = actions.onOpenReview,
                icon = AppIcons.Envelope,
                hue = Hue.ORANGE,
            )
        }
    }
}

/** Why I&M's balance is missing or old, and what to do about it. */
@Composable
internal fun BankNoticeCard(notice: BankNotice, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) = when (notice) {
    BankNotice.NotConnected -> NoticeCard(
        title = "See your I&M balance here",
        text = "I&M emails an alert for every transaction. Connect the Gmail that receives them, " +
            "and your bank balance and payments show up here.",
        action = "Connect Gmail",
        onAction = onOpenSettings,
        icon = AppIcons.Bank,
        hue = Hue.BLUE,
        modifier = modifier,
    )
    is BankNotice.Failed -> NoticeCard(
        title = "Can't read your I&M emails",
        text = notice.message,
        action = "Open Settings",
        onAction = onOpenSettings,
        icon = AppIcons.WarningCircle,
        hue = Hue.RED,
        modifier = modifier,
    )
}

/**
 * The latest transactions. Each is an item of its own, so a payment that has just come in lands on top, lit up for a
 * moment, and the others make room for it.
 */
internal fun LazyListScope.latest(title: String, rows: List<TxItem>, fresh: Set<Long>, onAll: () -> Unit, onOpen: (Long) -> Unit) {
    item("latest", "title") {
        PartTitle(title, Modifier.animateItem().arrives().padding(bottom = 6.dp), action = "See all", onAction = onAll)
    }
    items(rows, key = { "tx-${it.id}" }, contentType = { "transaction" }) { row ->
        TransactionRow(row, onClick = { onOpen(row.id) }, Modifier.animateItem().arrives().lightsUp(row.id in fresh))
    }
}

/** Which of the latest transactions weren't among them the last time they were shown. None the first time. */
@Composable
internal fun rememberNewcomers(rows: List<TxItem>): Set<Long> {
    val known = remember { mutableSetOf<Long>() }
    return remember(rows) {
        val now = rows.mapTo(HashSet()) { it.id }
        val new = if (known.isEmpty()) emptySet() else now - known
        known.clear()
        known += now
        new
    }
}

private fun LazyListScope.worthKnowing(insights: List<Insight>, actions: HomeActions) {
    if (insights.isEmpty()) return
    item("insights-title") { PartTitle("Worth knowing", Modifier.animateItem().arrives().padding(bottom = 10.dp)) }
    item("insights") {
        LazyRow(
            Modifier.animateItem(),
            contentPadding = PaddingValues(horizontal = ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(insights, key = { it.kind.name + it.title }) { insight ->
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

/** What friends owe you and what you owe them, from the loans you marked. */
@Composable
private fun LoansCard(card: LoansCardUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Handshake, Hue.GREEN)
            Spacer(Modifier.width(14.dp))
            WordsAndEnd(
                end = {
                    if (card.owedToYouMinor > 0) Owed("Owed to you", card.owedToYouMinor, AppTheme.colors.moneyIn)
                    if (card.youOweMinor > 0) Owed("You owe", card.youOweMinor, AppTheme.colors.ink)
                },
            ) {
                Text("Loans", style = MaterialTheme.typography.titleMedium)
                Text(
                    (if (card.people == 1) "1 person" else "${card.people} people") + ", not in your spending",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.muted,
                )
            }
        }
    }
}

@Composable
private fun Owed(label: String, minor: Long, ink: Color) {
    AmountText(minor, "RWF", style = Figures.row, color = ink)
    Text(label, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
}

/**
 * What can be spent a day until payday, once the payments to make, the bills due before it and the rest of
 * the month's saving are set aside; or how far short the money is.
 */
@Composable
private fun SafeToSpendPart(
    safe: SafeToSpend,
    from: List<String>,
    today: LocalDate,
    onOpen: () -> Unit,
    onPayday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val short = safe.shortMinor > 0
    val until = SafeText.until(safe, today)
    PagePart(if (short) "Short before payday" else "Safe to spend", modifier, action = "Budgets", onAction = onOpen) {
        Column(Modifier.padding(horizontal = PageEdge)) {
            val figure = MaterialTheme.typography.displayMedium
            if (short) {
                AmountText(safe.shortMinor, "RWF", style = figure, color = AppTheme.colors.bad, currencyScale = 0.42f)
            } else {
                RollingAmount(safe.perDayMinor, "RWF", style = figure, currencyScale = 0.42f, per = " a day")
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (short) {
                    "What must come out before payday is more than ${from.joinToString(" and ")} ${if (from.size == 1) "holds" else "hold"}, $until."
                } else {
                    "${moneyText(safe.safeMinor, "RWF")} to last $until."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (!short && safe.setAsideMinor > 0 && safe.availableMinor > 0) {
                Spacer(Modifier.height(14.dp))
                SafeBar(safe, from)
            }
            val hidden = LocalHideAmounts.current
            listOfNotNull(SafeText.setAside(safe, hidden), SafeText.fromBinance(safe, hidden)).forEach {
                Spacer(Modifier.height(8.dp))
                Text(moneyWords(it), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)
            }
            Spacer(Modifier.height(6.dp))
            SmallButton(paydayAction(safe), onPayday, icon = AppIcons.CalendarCheck)
        }
    }
}

/** The money on the accounts you spend [from]: the part safe to spend, and the part set aside. */
@Composable
private fun SafeBar(safe: SafeToSpend, from: List<String>) {
    val total = safe.availableMinor.coerceAtLeast(1)
    val aside = safe.setAsideMinor.coerceIn(0, total)
    val colors = AppTheme.colors
    ShareBar(
        listOf(colors.ink to total - aside, colors.chartMuted to aside).filter { it.second > 0 },
        "${(aside * 100.0 / total).roundToInt()}% of the money on ${from.joinToString(" and ")} is set aside",
    )
    Spacer(Modifier.height(8.dp))
    LegendRow(listOf(Key(colors.ink, "Safe to spend"), Key(colors.chartMuted, "Set aside")), line = false)
}

/** This month's spending so far, against last month at the same day, with the pace chart. */
@Composable
private fun MonthPart(state: HomeUiState, summary: MonthSummary, onOpenInsights: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    PagePart("Spent in ${summary.month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)}", modifier, action = "Insights", onAction = onOpenInsights) {
        Column(Modifier.padding(horizontal = PageEdge)) {
            RollingAmount(summary.spentMinor, summary.currency, style = MaterialTheme.typography.displayMedium, currencyScale = 0.42f)
            state.comparison?.let { ChangeLine(it.percent, it.change, it.against, upIsGood = false) }
            FromBinanceNote(summary)
            val payments = state.paymentsSpentMinor
            if (payments > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Includes ${moneyText(payments, summary.currency)} of payments to make, which your budget leaves out.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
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
            LegendRow(listOf(Key(colors.ink, "This month"), Key(colors.faint, "Last month", dots = true)))
        }
    }
}

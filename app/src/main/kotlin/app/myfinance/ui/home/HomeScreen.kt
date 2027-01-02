package app.myfinance.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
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
import app.myfinance.ingest.AccountsNews
import app.myfinance.insights.Hue
import app.myfinance.insights.LeftToday
import app.myfinance.insights.StillUnpaid
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountLine
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CheckWords
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.PaymentRow
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.Shrinking
import app.myfinance.ui.components.SlidesOn
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.canCheck
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberLabels
import app.myfinance.ui.components.rememberMomoAccess
import app.myfinance.ui.components.rememberTrend
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.components.tightRows
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.SunGauge
import app.myfinance.ui.land.rememberSunLine
import app.myfinance.ui.land.rememberSunRise
import app.myfinance.ui.motion.PullDown
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.lightsUp
import app.myfinance.ui.motion.pullsDown
import app.myfinance.ui.motion.rememberPullDown
import app.myfinance.ui.motion.under
import app.myfinance.ui.plan.CategoryAsk
import app.myfinance.ui.plan.CategoryAskCard
import app.myfinance.ui.plan.MaybePaid
import app.myfinance.ui.plan.MaybePaidCard
import app.myfinance.ui.plan.StillUnpaidCard
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.rememberNotifyAccess
import app.myfinance.ui.system.rememberSmsQuestion
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where Home leads. Every action defaults to doing nothing, for previews and screenshots. */
data class HomeActions(
    val onToggleHide: () -> Unit = {},
    val onTurnOnMomo: () -> Unit = {},
    val onOpenReview: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    /** To where Gmail is connected for I&M's alerts. */
    val onConnectBank: () -> Unit = {},
    /** To what today's figure is made of. */
    val onOpenToday: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onOpenInsights: () -> Unit = {},
    /** Every transaction. */
    val onOpenActivity: () -> Unit = {},
    /** An account's own page. */
    val onOpenAccount: (Wallet) -> Unit = {},
    /** To the plan that is made from what you earn. */
    val onMakePlan: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
    /** To the page of a shop or a person, by the key of their payments. */
    val onOpenPayee: (String) -> Unit = {},
    val onOpenBinance: () -> Unit = {},
    /** Whether a payment from Binance was the payment to make it looks like. */
    val onMaybePaid: (MaybePaid, yes: Boolean) -> Unit = { _, _ -> },
    /** Whether what is filed under a category is the payment to make whose name points to it. */
    val onCategoryAsk: (CategoryAsk, yes: Boolean) -> Unit = { _, _ -> },
    /** You don't want to hear of these unpaid payments until payday. */
    val onUnpaidQuiet: (StillUnpaid) -> Unit = {},
    /** Asks every account for what is new there. */
    val onCheck: () -> Unit = {},
    /** The day the next salary comes, and the budget for a month: what someone new can say already. Null takes it back. */
    val onSetPayday: (LocalDate?) -> Unit = {},
    val onSetBudget: (Long?) -> Unit = {},
)

@Composable
fun HomeScreen(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    val toTop by viewModel.toTop.collectAsStateWithLifecycle()
    val budgetAlerts by viewModel.budgetAlerts.collectAsStateWithLifecycle()
    val news by viewModel.news.collectAsStateWithLifecycle()
    val notify = rememberNotifyAccess(viewModel::setBudgetAlerts)
    val sms = viewModel.sms
    val momo = rememberMomoAccess(sms)
    // With the new messages come the ones that are already in the inbox: your own months instead of the example.
    val askForSms = rememberSmsQuestion(sms, onAllowed = viewModel::readInbox)
    val context = LocalContext.current
    HomeContent(
        state = state,
        momoAlertsOff = state.momoShown && !momo.sms && !momo.notifications,
        actions = actions.copy(
            onTurnOnMomo = { if (sms.available) askForSms() else SystemSettings.openNotificationAccess(context) },
            onMaybePaid = viewModel::answer,
            onCategoryAsk = viewModel::answer,
            onUnpaidQuiet = viewModel::quiet,
            onCheck = viewModel::check,
            onSetPayday = viewModel::setPayday,
            onSetBudget = { limit ->
                viewModel.setBudget(limit)
                // As in Budgets: with the first one it is clear what the app wants to notify you of.
                if (limit != null && budgetAlerts && !notify.can) notify.ask(insists = false)
            },
        ),
        toTop = toTop,
        onTop = viewModel::atTop,
        news = news,
    )
}

internal val LONG_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

/**
 * Everything you have, first as one figure with the month that led to it, and what of it is left for today. Then account by
 * account as a stack of notes, and under them what wants an answer, what came last, and what is still to come.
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
    /** What there is to say about [HomeActions.onCheck]. */
    news: AccountsNews? = null,
) {
    val list = rememberTabListState(Tab.HOME)
    val pull = rememberPullDown(list, busy = news != null, onLetGo = actions.onCheck)
    val scroll = rememberBarOver(list)
    val totalGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val hidden = LocalHideAmounts.current
    if (toTop && !state.loading) {
        LaunchedEffect(Unit) {
            list.scrollToItem(0)
            onTop()
        }
    }
    Scaffold(
        modifier = Modifier.pullsDown(pull).nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TabTopBar(
                scroll,
                list,
                actions = {
                    // It stands beside the total, until that is scrolled away.
                    AnimatedVisibility(state.example && totalGone, enter = fadeIn(), exit = fadeOut()) { ExamplePill(Modifier.padding(end = 6.dp)) }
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
            ).under(pull),
            gap = 0.dp,
        ) {
            item("total") { TotalPart(state, padding.calculateTopPadding(), actions, pull, news) }
            state.firstSteps?.let { steps ->
                item("steps") {
                    FirstStepsCard(steps, momoAlertsOff, state.today, actions, Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = 8.dp))
                }
            }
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
                        Modifier.padding(horizontal = ScreenPadding).padding(top = 8.dp),
                    )
                }
            }
            notices(state, momoAlertsOff && !state.example, actions)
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
            if (state.hasTransactions) {
                latest("Latest", state.recent, fresh, onAll = actions.onOpenActivity, actions.onOpenTransaction)
                state.people?.let { people -> item("people") { PeoplePart(people, actions.onOpenLoans, Modifier.animateItem()) } }
                if (state.upcoming.isNotEmpty()) {
                    item("upcoming") {
                        PagePart("Coming up", Modifier.animateItem(), subtitle = "Regular payments, about ${roughMoneyText(state.recurringMonthlyMinor, "RWF")} a month") {
                            state.upcoming.forEach { RecurringRow(it, state.today, "RWF", onClick = { actions.onOpenPayee(it.matchKey) }) }
                        }
                    }
                }
            }
        }
    }
}

/** A box of its own in the list. */
private fun LazyListScope.box(key: String, content: @Composable () -> Unit) =
    item(key) { Box(Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = 16.dp)) { content() } }

/**
 * Everything you have, as large as the screen allows, and what is left of it for today, on the sky over the hill that the
 * last 30 days make. The sun stands over today. A finger drawn along the hill takes it back, and with it the figure to what
 * it was on each of those days. One that draws the page down brings the sun up, and has every account asked for what is new.
 */
@Composable
private fun TotalPart(state: HomeUiState, above: Dp, actions: HomeActions, pull: PullDown, news: AccountsNews?) {
    val trend = if (state.loading) emptyList() else state.trend
    var read by remember(trend) { mutableStateOf<Int?>(null) }
    val days = rememberSunLine(rememberTrend(trend) { read = it })
    val colors = AppTheme.colors
    val labels = rememberLabels()
    val first = Format.dayMonth(state.today.minusDays(trend.lastIndex.coerceAtLeast(0).toLong()))
    val rise = rememberSunRise(pull, goesOn = news is AccountsNews.Asking)
    LandPart(
        above,
        BalanceHills.HIGH,
        scenery = { density, size, top -> BalanceHills(density, size, top, days, first, colors, labels, rise) },
        hills = if (days.known) with(days) { Modifier.readsDays("Your total on each of the last ${trend.size} days") } else Modifier,
        pull = pull,
        between = { CheckWords(pull, news) },
    ) {
        Column(Modifier.padding(horizontal = PageEdge).canCheck(actions.onCheck)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(read?.let { dayRead(it, state.trend, state.today) } ?: "Total balance", style = MaterialTheme.typography.titleMedium)
                if (state.example) ExamplePill()
            }
            ReadFigure(state.totalMinor, state.trend, read, "RWF", Figures.total, waiting = state.loading)
            state.totalNote?.let { Text(moneyWords(it), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted) }
        }
        if (state.loading || state.left != null) {
            TodayCard(state.left, state.today, actions.onOpenToday, Modifier.padding(horizontal = ScreenPadding).padding(top = 6.dp))
        } else {
            Flows(state, actions.onOpenInsights)
        }
    }
}

/**
 * What is left to spend today. As much of it as there still is, so many points of the sun are lit. A tap opens what it is
 * made of. With large text, the words have a line of their own under the sun.
 */
@Composable
private fun TodayCard(left: LeftToday?, today: LocalDate, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val tight = tightRows()
    val says = left?.let(LeftText::says).orEmpty()
    val under = left?.let { moneyWords(LeftText.under(it, today, LocalHideAmounts.current)) }.orEmpty()
    AppCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(start = 13.dp, end = 14.dp, top = 11.dp, bottom = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SunGauge(left?.part, 62.dp)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                RollingAmount(
                    left?.let(LeftText::figure),
                    "RWF",
                    style = MaterialTheme.typography.displaySmall,
                    currencyScale = 0.47f,
                    per = if (tight) "" else " $says",
                )
                Text(if (tight) says else under, style = if (tight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
            }
            Icon(AppIcons.CaretRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        if (tight) Text(under, Modifier.padding(start = 5.dp, top = 6.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** What came in and what went out this month, while there is nothing yet to say about today. A tap leads to Insights. */
@Composable
private fun Flows(state: HomeUiState, onOpen: () -> Unit) {
    val colors = AppTheme.colors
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
        Flow(state.summary?.incomeMinor ?: 0, "in", AppIcons.ArrowIn, colors.moneyIn)
        Flow(state.summary?.spentMinor ?: 0, "out", AppIcons.ArrowOut, colors.ink)
        Text("this month", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

@Composable
private fun Flow(minor: Long, way: String, icon: ImageVector, ink: Color) {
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
                text = "Let My Finance read MoMo's SMS, and every payment shows up here within seconds.",
                action = "Turn on",
                onAction = actions.onTurnOnMomo,
                icon = AppIcons.BellRinging,
                hue = Hue.YELLOW,
            )
        }
    }
    state.bankNotice?.let { box("bank") { BankNoticeCard(it, actions.onConnectBank) } }
    // One question at a time. The one about all that is filed under a category settles more than the one about a single payment.
    val categoryAsk = state.categoryAsk
    if (categoryAsk != null) {
        box("category-ask") { CategoryAskCard(categoryAsk, actions.onCategoryAsk) }
    } else {
        state.maybePaid?.let { box("maybe-paid") { MaybePaidCard(it, actions.onMaybePaid) } }
    }
    state.unpaid?.let { box("unpaid") { StillUnpaidCard(it, actions.onMakePlan, actions.onUnpaidQuiet) } }
    if (state.reviewCount > 0) {
        box("review") {
            NoticeCard(
                title = "${state.reviewCount} alert${if (state.reviewCount == 1) "" else "s"} the app can't read",
                text = if (state.reviewCount == 1) {
                    "It tells of money in words the app doesn't know yet. No figure has it in until you count it."
                } else {
                    "They tell of money in words the app doesn't know yet. No figure has them in until you count them."
                },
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
        text = "I&M emails an alert for nearly every transaction. Connect the Gmail that receives them, " +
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
        PaymentRow(row, onClick = { onOpen(row.id) }, Modifier.animateItem().arrives().lightsUp(row.id in fresh))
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

/** What friends owe you and what you owe them, from the loans you marked. */
@Composable
private fun PeoplePart(people: PeopleUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    PagePart("People", modifier, action = "Loans", onAction = onOpen) {
        if (people.owedToYouMinor > 0) AmountLine("Owed to you", people.owedToYouMinor, "RWF", showCurrency = false)
        if (people.youOweMinor > 0) AmountLine("You owe", people.youOweMinor, "RWF", showCurrency = false)
    }
}

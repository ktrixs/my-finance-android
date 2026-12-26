package app.myfinance.ui.home

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CardGap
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
import app.myfinance.ui.components.TransactionRow
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.WalletMark
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.partOfCard
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.components.walletIcon
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.lightsUp
import app.myfinance.ui.motion.opensNext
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
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Where Home's cards lead. Every action defaults to doing nothing, for previews and screenshots. */
data class HomeActions(
    val onToggleHide: () -> Unit = {},
    val onTurnOnMomo: () -> Unit = {},
    val onOpenReview: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onOpenCategory: (String) -> Unit = {},
    val onOpenInsights: () -> Unit = {},
    /** All transactions, or those of one account. */
    val onOpenActivity: (Wallet?) -> Unit = {},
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
    val state by viewModel.state.collectWhenSeen { it.loading }
    val bring by viewModel.bring.collectAsStateWithLifecycle()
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
        bring = bring,
        onBrought = { viewModel.bringForward(null) },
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
fun HomeContent(
    state: HomeUiState,
    momoAlertsOff: Boolean,
    actions: HomeActions,
    now: LocalTime = LocalTime.now(),
    /** The account whose card has to come to the front by itself, until [onBrought]. */
    bring: Wallet? = null,
    onBrought: () -> Unit = {},
) {
    val list = rememberTabListState(Tab.HOME)
    val scroll = rememberBarOver(list)
    val deck = rememberPagerState { state.accounts.size + 1 }
    val scope = rememberCoroutineScope()
    // The card a tap is bringing to the front. What is under the deck is its own from the start, not that of the cards it passes.
    var coming by remember { mutableStateOf<Int?>(null) }
    val front = coming ?: deck.currentPage
    // Everything under the deck belongs to the card in front: an account's, or the first one with all of them.
    val account = state.accounts.getOrNull(front - 1)
    val deckGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    var pickingPayday by remember { mutableStateOf(false) }
    val hidden = LocalHideAmounts.current
    if (bring != null && !state.loading) {
        LaunchedEffect(bring) {
            deck.scrollToPage(state.accounts.indexOfFirst { it.card.type == bring } + 1)
            list.scrollToItem(0)
            onBrought()
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            AppTopBar(
                title = greeting(now),
                // What the card in front says stays in sight once the deck is scrolled away.
                subtitle = if (deckGone) frontText(state, account) ?: state.today.format(TODAY) else state.today.format(TODAY),
                scrollBehavior = scroll,
                actions = {
                    CircleIconButton(if (hidden) AppIcons.VisibilityOff else AppIcons.Visibility, if (hidden) "Show amounts" else "Hide amounts", actions.onToggleHide)
                    CircleIconButton(AppIcons.Settings, "Settings", actions.onOpenSettings)
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val fresh = rememberNewcomers(account?.card?.type, account?.recent ?: state.recent)
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp,
            ),
            gap = 0.dp,
        ) {
            item("deck") {
                HomeDeck(state, deck, onOpen = { card ->
                    when (card.action) {
                        CardAction.NONE -> actions.onOpenActivity(card.type)
                        CardAction.CONNECT_BANK -> actions.onOpenSettings()
                        CardAction.OPEN_BINANCE -> actions.onOpenBinance()
                    }
                })
            }
            // What is about MoMo goes with its card and with the one for everything, and stays put between the two.
            val aboutMomo = Under(this, "momo", deck) { page -> page == 0 || state.accounts.getOrNull(page - 1)?.card?.type == Wallet.MOMO }
            if (state.momoShown && aboutMomo.shownFor(front)) {
                aboutMomo.item("pay") { PayButtons(actions.onPay, it.padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 4.dp)) }
            }
            if (momoAlertsOff && aboutMomo.shownFor(front)) {
                aboutMomo.block("off") {
                    NoticeCard(
                        title = "MoMo alerts are off",
                        text = "Turn on notification access so new MoMo SMS show up here within seconds.",
                        action = "Turn on",
                        onAction = actions.onTurnOnMomo,
                        icon = AppIcons.NotificationsActive,
                    )
                }
            }
            val under = Under(this, "card $front", deck) { page -> page == front }
            if (account != null) {
                under.accountPage(account, state, actions, fresh)
            } else {
                under.totalPage(
                    state,
                    actions,
                    fresh,
                    onBring = { type ->
                        val page = state.accounts.indexOfFirst { it.card.type == type } + 1
                        if (page > 0) {
                            scope.launch { list.animateScrollToItem(0) }
                            scope.launch {
                                coming = page
                                try {
                                    deck.animateScrollToPage(page)
                                } finally {
                                    coming = null
                                }
                            }
                        }
                    },
                    onPayday = { pickingPayday = true },
                )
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

/** "Total 2,883,883 RWF", or "MoMo 602,300 RWF" with that account's card in front. */
@Composable
private fun frontText(state: HomeUiState, account: AccountUi?): String? =
    if (account == null) state.totalMinor?.let { "Total ${moneyText(it, "RWF")}" } else account.card.amountMinor?.let { "${account.card.name} ${moneyText(it, account.card.currency)}" }

/**
 * What is under the deck for the cards it is [shownFor]. It goes with the swipe: gone by the time such a card is half
 * turned away, when what belongs to the next one starts coming in, so the two are never seen over each other.
 */
private class Under(private val list: LazyListScope, private val name: String, private val deck: PagerState, val shownFor: (Int) -> Boolean) {
    /** [content] gets what makes it go with the swipe, and softly make room for what comes in above it. */
    fun item(key: String, contentType: String? = null, content: @Composable LazyItemScope.(Modifier) -> Unit) =
        list.item("$name $key", contentType) { content(Modifier.animateItem().goesWith(deck, shownFor)) }

    /** One card. */
    fun block(key: String, content: @Composable () -> Unit) =
        item(key) { Box(it.padding(horizontal = ScreenPadding).padding(top = CardGap)) { content() } }
}

/** How far what is under the deck moves while it goes or comes. */
private val SLIDE = 28.dp

/** Read as it is drawn, so that a swipe lays nothing out again. */
private fun Modifier.goesWith(deck: PagerState, shownFor: (Int) -> Boolean) = graphicsLayer {
    val away = awayFrom(deck.currentPage + deck.currentPageOffsetFraction, shownFor)
    alpha = (1f - 2f * abs(away)).coerceAtLeast(0f)
    translationX = -2f * away * SLIDE.toPx()
    // Its parts fade one by one, which looks the same here and needs no picture of the whole first.
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/**
 * How far the deck, [at] a card or between two, is from the cards something is [shownFor]: 0 with one of them in front
 * or on the way from one to another, up to 1 with the next card in front and down to -1 with the one before.
 */
internal fun awayFrom(at: Float, shownFor: (Int) -> Boolean): Float {
    val left = floor(at).toInt()
    val past = at - left
    return when {
        shownFor(left) -> if (shownFor(left + 1)) 0f else past
        shownFor(left + 1) -> past - 1f
        else -> 1f
    }
}

/** What belongs to one account: what stands in its way, and its latest transactions. */
private fun Under.accountPage(account: AccountUi, state: HomeUiState, actions: HomeActions, fresh: Set<Long>) {
    val card = account.card
    if (card.type == Wallet.IM_BANK) bankNotice(state.bankNotice, actions)
    if (card.type == Wallet.BINANCE) state.maybePaid?.let { block("maybe-paid") { MaybePaidCard(it, actions.onMaybePaid) } }
    if (account.recent.isEmpty()) {
        block("none") {
            EmptyState(walletIcon(card.type), "Nothing on ${card.name} yet", "What moves on this account shows up here.")
        }
    } else {
        latest("Recent on ${card.name}", account.recent, fresh, onAll = { actions.onOpenActivity(card.type) }, actions.onOpenTransaction)
    }
}

/** What belongs to all of your money together. */
private fun Under.totalPage(state: HomeUiState, actions: HomeActions, fresh: Set<Long>, onBring: (Wallet) -> Unit, onPayday: () -> Unit) {
    if (state.wallets.isNotEmpty()) {
        block("wallets") { MoneyCard(state, onOpen = { onBring(if (it.type == Wallet.MOMO_ADVANCE) Wallet.MOMO else it.type) }) }
    }
    state.safe?.let { safe -> block("safe") { SafeToSpendCard(safe, state.today, actions.onOpenBudgets, onPayday) } }
    state.maybePaid?.let { block("maybe-paid") { MaybePaidCard(it, actions.onMaybePaid) } }
    bankNotice(state.bankNotice, actions)
    if (state.reviewCount > 0) {
        block("review") {
            NoticeCard(
                title = "${state.reviewCount} alert${if (state.reviewCount == 1) "" else "s"} to look at",
                text = "These came from MoMo, MoKash or I&M in a layout the app doesn't know yet.",
                action = "Review",
                onAction = actions.onOpenReview,
                icon = AppIcons.Info,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
    if (!state.loading && !state.hasTransactions) {
        block("empty") {
            EmptyState(
                AppIcons.ReceiptLong,
                "Nothing here yet",
                if (state.momoShown) "Your next MoMo SMS or bank alert shows up here within seconds." else "Your transactions will show up here.",
            )
        }
    }
    val summary = state.summary
    if (state.hasTransactions && summary != null) {
        latest("Recent", state.recent, fresh, onAll = { actions.onOpenActivity(null) }, actions.onOpenTransaction)
        state.loans?.let { loans -> block("loans") { LoansCard(loans, actions.onOpenLoans) } }
        block("month") { MonthCard(state, actions.onOpenInsights) }
        if (state.insights.isNotEmpty()) {
            item("insights-title") {
                SectionHeader("Worth knowing", it.arrives().padding(start = ScreenPadding + 4.dp, end = ScreenPadding, top = 20.dp))
            }
            item("insights") {
                LazyRow(
                    it.padding(top = CardGap),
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
            block("where") {
                AppCard(contentPadding = PaddingValues(vertical = 14.dp)) {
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
            block("upcoming") {
                AppCard(contentPadding = PaddingValues(vertical = 14.dp)) {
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
    }
}

private fun Under.bankNotice(notice: BankNotice?, actions: HomeActions) = when (notice) {
    BankNotice.NotConnected -> block("bank") {
        NoticeCard(
            title = "See your I&M balance here",
            text = "I&M emails an alert for every transaction. Connect the Gmail that receives them, " +
                "and your bank balance and payments show up here.",
            action = "Connect Gmail",
            onAction = actions.onOpenSettings,
            icon = AppIcons.AccountBalance,
        )
    }
    is BankNotice.Failed -> block("bank") {
        NoticeCard(
            title = "Can't read your I&M emails",
            text = notice.message,
            action = "Open Settings",
            onAction = actions.onOpenSettings,
            icon = AppIcons.Error,
            color = MaterialTheme.colorScheme.error,
        )
    }
    null -> Unit
}

/**
 * The latest transactions as one card. Each is an item of its own, so a payment that has just come in lands on top, lit
 * up for a moment, and the others make room for it.
 */
private fun Under.latest(title: String, rows: List<TxItem>, fresh: Set<Long>, onAll: () -> Unit, onOpen: (Long) -> Unit) {
    item("recent", "recent-title") {
        SectionHeader(
            title,
            it
                .arrives()
                .padding(horizontal = ScreenPadding)
                .padding(top = CardGap)
                .partOfCard(first = true, last = false)
                .padding(start = 20.dp, end = 8.dp),
            action = "See all",
            onAction = onAll,
        )
    }
    rows.forEachIndexed { i, row ->
        item("tx-${row.id}", "transaction") {
            TransactionRow(
                row,
                onClick = { onOpen(row.id) },
                it
                    .arrives()
                    .padding(horizontal = ScreenPadding)
                    .partOfCard(first = false, last = i == rows.lastIndex)
                    .lightsUp(row.id in fresh),
            )
        }
    }
}

/** Which of an account's latest transactions weren't among them the last time they were shown. None the first time. */
@Composable
private fun rememberNewcomers(account: Wallet?, rows: List<TxItem>): Set<Long> {
    val known = remember { HashMap<Wallet?, Set<Long>>() }
    return remember(account, rows) {
        val now = rows.mapTo(HashSet()) { it.id }
        val before = known.put(account, now)
        if (before.isNullOrEmpty()) emptySet() else now - before
    }
}

/** Paying from MoMo, one tap from the balance it comes out of. */
@Composable
private fun PayButtons(onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().arrives()) {
        PayButton("To MTN", AppIcons.Send, Hue.YELLOW, Modifier.weight(1f)) { onPay(PayRoute.MOMO_NUMBER) }
        PayButton("To Airtel", AppIcons.Send, Hue.RED, Modifier.weight(1f)) { onPay(PayRoute.EKASH_NUMBER) }
        PayButton("To a shop", AppIcons.Storefront, Hue.GREEN, Modifier.weight(1f)) { onPay(PayRoute.MOMO_PAY) }
        PayButton("To my bank", AppIcons.AccountBalance, Hue.BLUE, Modifier.weight(1f)) { onPay(PayRoute.EKASH_ACCOUNT) }
    }
}

@Composable
private fun PayButton(label: String, icon: ImageVector, hue: Hue, modifier: Modifier, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier.clickable(press, indication = null, role = Role.Button, onClick = onClick).indication(press, Sinks).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HueAvatar(icon, hue, Modifier.opensNext(28.dp), size = 56.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(7.sp, MaterialTheme.typography.labelLarge.fontSize, 0.5.sp),
            modifier = Modifier.padding(horizontal = 2.dp),
        )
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
            WalletRow(card, slice = walletColor(card.type, AppTheme.colors).takeIf { inBar.size >= 2 && inBar.any { it.type == card.type } }, onClick = { onOpen(card) })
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

/**
 * One account: its logo, how fresh its figure is, the amount and its share, with the colour of its [slice] in the bar
 * above. A tap brings its card to the front.
 */
@Composable
private fun WalletRow(card: WalletCardUi, slice: Color?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WalletMark(card.type, size = 40.dp)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (slice != null) {
                        Box(Modifier.size(8.dp).background(slice, CircleShape))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        shareText(percent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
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

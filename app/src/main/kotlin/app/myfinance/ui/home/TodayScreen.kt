package app.myfinance.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.DaysMoney
import app.myfinance.insights.Hue
import app.myfinance.insights.LeftToday
import app.myfinance.insights.SafeToSpend
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.Pattern
import app.myfinance.ui.components.PaymentRow
import app.myfinance.ui.components.PrintedNote
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.ShareBar
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.StateLabel
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.note
import app.myfinance.ui.components.tightRows
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.SunGauge
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.theme.OnNote
import java.time.LocalDate
import kotlin.math.roundToInt

/** Where the page of today's figure leads. */
data class TodayActions(
    val onBack: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onOpenBudgets: () -> Unit = {},
    /** The day the next salary comes; null goes back to the app's guess. */
    val onSetPayday: (LocalDate?) -> Unit = {},
)

@Composable
fun TodayScreen(actions: TodayActions, viewModel: HomeViewModel) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    TodayContent(state, actions.copy(onSetPayday = viewModel::setPayday))
}

/**
 * What today's one figure is made of: what a day may cost by your money and by your budget, what today cost, and how each of
 * the two adds up.
 */
@Composable
fun TodayContent(state: HomeUiState, actions: TodayActions = TodayActions()) {
    val left = state.left
    val list = rememberLazyListState()
    val noteGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    var pickingPayday by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            // The note says what the page is about, until it is scrolled away.
            AppTopBar(
                title = left?.takeIf { noteGone }?.let { LeftText.says(it).replaceFirstChar(Char::uppercase) }.orEmpty(),
                subtitle = left?.takeIf { noteGone }?.let { moneyText(LeftText.figure(it), "RWF") },
                onBack = actions.onBack,
                over = list,
                actions = { if (state.example) ExamplePill() },
            )
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = left != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            gap = 0.dp,
        ) {
            if (left == null) return@ArrivingList
            item("note") { TodayNote(left, state.today, state.spendsFrom, Modifier.padding(horizontal = ScreenPadding)) }
            item("shares") { SharesPart(left, state.today, actions.onOpenBudgets) }
            item("spent") { SpentTitle(left) }
            items(state.spentToday, key = { "tx-${it.id}" }, contentType = { "transaction" }) { row ->
                PaymentRow(row, onClick = { actions.onOpenTransaction(row.id) }, Modifier.animateItem().arrives())
            }
            val safe = left.safe
            val byMoney = left.byMoney
            if (safe != null && byMoney != null) {
                // Yours can't be said of an example: Home asks for it there.
                val payday = { pickingPayday = true }.takeIf { !state.example }
                item("money") { MoneyPart(safe, byMoney, state.spendsFrom, payday) }
            }
            val budget = left.budget
            val byBudget = left.byBudget
            if (budget != null && byBudget != null) item("budget") { BudgetPart(left, budget, byBudget, state.today, actions.onOpenBudgets) }
        }
    }
    val safe = left?.safe
    if (pickingPayday && safe != null) {
        val set = { date: LocalDate? ->
            actions.onSetPayday(date)
            pickingPayday = false
        }
        PaydayPicker(safe.payday, safe.paydaySetByYou, state.today, onPick = set, onForget = { set(null) }, onDismiss = { pickingPayday = false })
    }
}

/** The figure itself with its sun, on a note in the colour of the card on Home, and what the days after today have. */
@Composable
private fun TodayNote(left: LeftToday, today: LocalDate, from: List<String>, modifier: Modifier = Modifier) {
    val note = AppTheme.colors.note(Hue.BLUE)
    PrintedNote(note, Pattern.of(Hue.BLUE), modifier) {
        OnNote(note) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SunGauge(left.part, 88.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        RollingAmount(LeftText.figure(left), "RWF", style = MaterialTheme.typography.displayMedium, currencyScale = 0.42f)
                        Text(LeftText.says(left), style = MaterialTheme.typography.titleLarge)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(moneyWords(LeftText.under(left, today, LocalHideAmounts.current)), style = MaterialTheme.typography.titleMedium)
                val tomorrow = left.fromTomorrowMinor
                when {
                    left.shortMinor > 0 -> "What must come out before then is more than ${from.joinToString(" and ")} ${if (from.size == 1) "holds" else "hold"}."
                    left.safe?.daysLeft == 1 -> if (left.safe?.paydayFromSalary == true) "Payday is tomorrow." else "The month ends today."
                    tomorrow == null || tomorrow == 0L -> null
                    else -> "With nothing more spent today, each day from tomorrow has ${moneyText(tomorrow, "RWF")}."
                }?.let { Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}

/** A day's share by one of the two things it can go by. */
private class DayShare(val by: String, val money: DaysMoney, val until: String, val counts: Boolean)

/** What a day may cost by your money and by your budget, side by side, and which of them today goes by. */
@Composable
private fun SharesPart(left: LeftToday, today: LocalDate, onOpenBudgets: () -> Unit) {
    val shares = listOfNotNull(
        left.byMoney?.let { money -> left.safe?.let { DayShare("By your money", money, "until ${LeftText.payday(it)}", counts = !left.goesByBudget) } },
        left.byBudget?.let { DayShare("By your budget", it, "until the end of ${LeftText.month(today)}", counts = left.goesByBudget) },
    )
    val both = shares.size > 1
    PagePart("What a day may cost", subtitle = if (both) "Today goes by the one that leaves less" else null) {
        val edge = Modifier.padding(horizontal = ScreenPadding)
        if (tightRows()) {
            Column(edge, verticalArrangement = Arrangement.spacedBy(8.dp)) { shares.forEach { ShareBox(it, both, Modifier.fillMaxWidth()) } }
        } else {
            Row(edge.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shares.forEach { ShareBox(it, both, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        if (left.byBudget == null) {
            Text(
                "With a monthly budget, today goes by whichever of the two leaves less.",
                Modifier.padding(horizontal = PageEdge).padding(top = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.muted,
            )
            SmallButton("Set a budget", onOpenBudgets, Modifier.padding(horizontal = ScreenPadding).padding(top = 4.dp))
        }
    }
}

@Composable
private fun ShareBox(share: DayShare, both: Boolean, modifier: Modifier = Modifier) {
    AppCard(modifier, contentPadding = PaddingValues(16.dp)) {
        Text(share.by, style = MaterialTheme.typography.titleSmall)
        RollingAmount(share.money.perDayMinor, "RWF", style = Figures.note, currencyScale = 0.55f)
        Text(share.until, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
        if (both && share.counts) StateLabel(AppIcons.CheckCircle, "Counts today", AppTheme.colors.ink, Modifier.padding(top = 8.dp))
    }
}

/** What today cost, over the payments that make it up. */
@Composable
private fun SpentTitle(left: LeftToday) {
    Column(Modifier.arrives()) {
        PartTitle("Spent today", subtitle = if (left.spentMinor == 0L) "Nothing yet" else moneyText(left.spentMinor, "RWF"))
        if (left.billsMinor > 0) {
            Text(
                "${moneyText(left.billsMinor, "RWF")} of it went to bills. They are set aside before the days share the rest, so they take nothing from today.",
                Modifier.padding(horizontal = PageEdge).padding(top = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** How the money until payday comes to a day's share: what there is, what has to come out of it first, and how many days it is for. */
@Composable
private fun MoneyPart(safe: SafeToSpend, byMoney: DaysMoney, from: List<String>, onPayday: (() -> Unit)?) {
    PagePart("Your money", subtitle = SafeText.until(safe).replaceFirstChar(Char::uppercase)) {
        if (safe.setAsideMinor > 0 && safe.availableMinor > 0) {
            SafeBar(safe, from, Modifier.padding(horizontal = PageEdge).padding(top = 4.dp, bottom = 8.dp))
        }
        SumLine("On ${from.joinToString(" and ")} now", safe.availableMinor)
        // What is short is short now, whatever today cost: it is the same figure as at the top.
        val short = safe.shortMinor > 0
        val today = byMoney.minor - safe.safeMinor
        if (today > 0 && !short) SumLine("Spent today", today, signed = true)
        safe.payments.forEach { SumLine(SafeText.named(it), -it.amountMinor) }
        safe.bills.forEach { SumLine(it.name, -it.amountMinor) }
        if (safe.savingMinor > 0) SumLine("Still to save", -safe.savingMinor)
        RowLine()
        Total(if (short) DaysMoney(safe.safeMinor, safe.daysLeft) else byMoney)
        SafeText.fromBinance(safe, LocalHideAmounts.current)?.let {
            Text(
                moneyWords(it),
                Modifier.padding(horizontal = PageEdge).padding(top = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.muted,
            )
        }
        onPayday?.let { SmallButton(paydayAction(safe), it, Modifier.padding(horizontal = ScreenPadding).padding(top = 8.dp), icon = AppIcons.CalendarCheck) }
    }
}

/** How the budget of the month comes to a day's share. */
@Composable
private fun BudgetPart(left: LeftToday, budget: BudgetStatus, byBudget: DaysMoney, today: LocalDate, onOpenBudgets: () -> Unit) {
    PagePart(
        "Your budget",
        subtitle = "Until the end of ${LeftText.month(today)} (${SafeText.days(byBudget.days)})",
        action = "Budgets",
        onAction = onOpenBudgets,
    ) {
        SumLine("Left of ${moneyText(budget.limitMinor, "RWF")}", budget.leftMinor)
        if (left.takenMinor > 0) SumLine("Spent today", left.takenMinor, signed = true)
        if (left.billsInBudgetMinor > 0) SumLine("Bills still to come", -left.billsInBudgetMinor)
        RowLine()
        Total(byBudget)
    }
}

/** What the lines over it come to, and for one day. */
@Composable
private fun Total(money: DaysMoney) {
    if (money.minor < 0) {
        SumLine("Short", -money.minor, strong = true)
    } else {
        SumLine("For ${SafeText.days(money.days)}", money.minor, strong = true)
        if (money.days > 1) SumLine("A day", money.perDayMinor, strong = true)
    }
}

/** One line of a sum: what is taken off has a minus, and what is added to the first line a plus. */
@Composable
private fun SumLine(label: String, minor: Long, signed: Boolean = false, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.weight(1f),
            style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.width(12.dp))
        AmountText(minor, "RWF", style = Figures.row, signed = signed, showCurrency = false)
    }
}

/** The money on the accounts you spend [from]: the part safe to spend, and the part set aside. */
@Composable
private fun SafeBar(safe: SafeToSpend, from: List<String>, modifier: Modifier = Modifier) {
    val total = safe.availableMinor.coerceAtLeast(1)
    val aside = safe.setAsideMinor.coerceIn(0, total)
    val colors = AppTheme.colors
    Column(modifier) {
        ShareBar(
            listOf(colors.ink to total - aside, colors.chartMuted to aside).filter { it.second > 0 },
            "${(aside * 100.0 / total).roundToInt()}% of the money on ${from.joinToString(" and ")} is set aside",
        )
        Spacer(Modifier.height(8.dp))
        LegendRow(listOf(Key(colors.ink, "To spend"), Key(colors.chartMuted, "Set aside")), line = false)
    }
}

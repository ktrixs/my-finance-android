package app.myfinance.ui.insights

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.Hue
import app.myfinance.insights.InsightKind
import app.myfinance.insights.MonthSummary
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.AmountLine
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.CategoryMap
import app.myfinance.ui.components.CategoryRankRow
import app.myfinance.ui.components.DailyBars
import app.myfinance.ui.components.Flows
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.InsightRow
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PlaceRow
import app.myfinance.ui.components.RecurringRow
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.WalletMark
import app.myfinance.ui.components.moneyNumber
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyNumber
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken
import kotlin.math.abs

/** What the parts of the page have in common: the month they tell about, and which of them are unfolded. */
@Stable
internal class MonthPage(
    val state: InsightsUiState,
    val summary: MonthSummary,
    val actions: InsightsActions,
    val list: LazyListState,
    unfolded: MutableState<List<Folded>>,
) {
    private var unfolded by unfolded
    val currency: String get() = summary.currency

    /** What a tap has just opened, until there is room made for it. */
    var asked: Folded? = null

    fun isOpen(part: Folded) = part in unfolded

    fun toggle(part: Folded) {
        asked = part.takeUnless(::isOpen)
        unfolded = if (isOpen(part)) unfolded - part else unfolded + part
    }

    fun open(category: Category) = actions.onOpenCategory(category.key, summary.month, currency)

    fun openPayee(key: String) = actions.onOpenPayee(key, summary.month, currency)

    /** An amount at the end of a line: only the number, as long as everything counts in RWF. */
    @Composable
    fun figure(minor: Long): String = if (currency == "RWF") moneyNumber(minor) else moneyText(minor, currency)

    @Composable
    fun roughly(minor: Long): String = if (currency == "RWF") roughMoneyNumber(minor) else roughMoneyText(minor, currency)
}

/** What asks for something to be done. */
@Composable
internal fun StandsOut(page: MonthPage) = PagePart("What stands out") {
    page.state.insights.forEach { insight ->
        InsightRow(insight, onClick = {
            val key = insight.categoryKey
            when {
                insight.kind == InsightKind.UNSORTED -> page.actions.onOpenSort()
                insight.kind == InsightKind.UNTOLD -> page.actions.onOpenUntold()
                insight.kind == InsightKind.BUDGET && key == null -> page.actions.onOpenBudgets()
                key != null -> page.actions.onOpenCategory(key, page.summary.month, page.currency)
            }
        })
    }
}

/** Every category as a field on the map, and once asked for as a line under it, with what it came to. */
@Composable
internal fun WhereItWent(page: MonthPage) {
    val categories = page.summary.categories
    PagePart("Where it went", action = page.words(Folded.CATEGORIES, "All ${categories.size}").takeIf { categories.size > 1 }, onAction = { page.toggle(Folded.CATEGORIES) }) {
        CategoryMap(
            categories,
            page.currency,
            onOpen = { page.open(it.category) },
            onOthers = { if (!page.isOpen(Folded.CATEGORIES)) page.toggle(Folded.CATEGORIES) },
            Modifier.padding(horizontal = ScreenPadding - 2.dp),
        )
        Unfolds(page, Folded.CATEGORIES) {
            Spacer(Modifier.height(8.dp))
            val max = categories.maxOf { it.amountMinor }
            categories.forEach { total -> CategoryRankRow(total, max, page.currency, onClick = { page.open(total.category) }) }
        }
    }
}

/** The words that unfold [part], and those that fold it again. */
private fun MonthPage.words(part: Folded, more: String): String = if (isOpen(part)) "Show less" else more

@Composable
internal fun PaidMost(page: MonthPage) = PagePart("Paid most", subtitle = "Each of them has a page of its own") {
    page.summary.places.take(5).forEach { place ->
        PlaceRow(place, page.currency, onClick = place.matchKey?.let { key -> { page.openPayee(key) } })
    }
}

/** The month as a sum, and the five before it for whoever wants to compare. */
@Composable
internal fun InAndOut(page: MonthPage) {
    val summary = page.summary
    val more = page.words(Folded.SIX_MONTHS, "Six months").takeIf { page.state.flows.count { it.incomeMinor > 0 || it.spentMinor > 0 } > 1 }
    PagePart("In and out", action = more, onAction = { page.toggle(Folded.SIX_MONTHS) }) {
        page.Line("Came in", summary.incomeMinor)
        page.Line("Spent", summary.spentMinor)
        if (page.state.paymentsSpentMinor > 0) {
            Said("${moneyText(page.state.paymentsSpentMinor, page.currency)} of it is payments to make" + if (page.state.overallBudget != null) ", which your budget leaves out." else ".")
        }
        if (summary.incomeMinor > 0) {
            RowLine()
            page.Line(if (summary.netMinor < 0) "More than came in" else "Left over", abs(summary.netMinor), strong = true)
        }
        if (more != null) {
            Unfolds(page, Folded.SIX_MONTHS) {
                Spacer(Modifier.height(16.dp))
                Flows(page.state.flows, page.currency, inShort = "In", outShort = "Out")
            }
        }
    }
}

/** What is looked at once a month, each on a line that says it in short. */
internal fun LazyListScope.lines(page: MonthPage) {
    val state = page.state
    val summary = page.summary
    val aDay = summary.spentMinor / summary.daysElapsed.coerceAtLeast(1)
    line(page, Folded.DAYS, "Day by day", { "${page.roughly(aDay)} ${"a day".unbroken()}" }, { Tile(AppIcons.ChartBar) }) {
        Said(
            if (summary.betBackMinor > 0) {
                "Tap a day to see what went out. ${moneyText(summary.betBackMinor, page.currency)} of it came back from betting, which the month and its average leave out."
            } else {
                "Tap a day to see what it cost."
            },
        )
        DailyBars(summary.dailyOut, summary.daysElapsed, aDay, page.currency, Modifier.padding(horizontal = PageEdge))
    }
    if (state.recurring.isNotEmpty()) {
        line(page, Folded.REGULAR, "Regular payments", { "${page.roughly(state.recurringMonthlyMinor)} ${"a month".unbroken()}" }, { Tile(AppIcons.Repeat) }) {
            state.recurring.forEach { RecurringRow(it, state.today, page.currency, onClick = { page.openPayee(it.matchKey) }) }
        }
    }
    if (summary.fees.isNotEmpty()) {
        line(page, Folded.FEES, "Fees & charges", { page.figure(summary.feesMinor) }, { Tile(AppIcons.Percent) }) {
            Said("What MoMo, the bank and Binance kept.")
            summary.fees.forEach { page.Line(it.label, it.amountMinor) }
            RowLine()
            page.Line("Total", summary.feesMinor, strong = true)
            All("See each of them") { page.open(Categories.FEES) }
        }
    }
    if (summary.fromBinanceMinor > 0 && page.currency == "RWF") {
        line(page, Folded.BINANCE, "Paid from Binance", { page.figure(summary.fromBinanceMinor) }, { WalletMark(Wallet.BINANCE, size = 44.dp) }) {
            Said("Part of what you spent, at each day's rate.")
            if (BINANCE in state.currencies) All("See the month in $BINANCE") { page.actions.onCurrency(BINANCE) }
        }
    }
    if (summary.incomeCategories.isNotEmpty()) {
        line(page, Folded.INCOME, "Where money came from", { page.figure(summary.incomeMinor) }, { Tile(AppIcons.Banknote) }) {
            val max = summary.incomeCategories.maxOf { it.amountMinor }
            summary.incomeCategories.forEach { total ->
                // Betting has a page of its own, with what went in next to what came back.
                CategoryRankRow(total, max, page.currency, onClick = if (total.category == Categories.BETTING) ({ page.open(total.category) }) else null)
            }
        }
    }
    state.loans?.let { loans ->
        line(page, Folded.LOANS, "Loans", { page.owed(loans) }, { Tile(AppIcons.Handshake) }) { Loans(page, loans) }
    }
}

private fun LazyListScope.line(
    page: MonthPage,
    part: Folded,
    name: String,
    value: @Composable () -> String,
    picture: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = item(part) { FoldedLine(page, part, name, value(), picture, content) }

@Composable
private fun MonthPage.owed(loans: LoanMonthUi): String = when {
    loans.owedToYouNowMinor > 0 -> "${figure(loans.owedToYouNowMinor)} owed to you"
    loans.youOweNowMinor > 0 -> "you owe ${figure(loans.youOweNowMinor)}"
    else -> "all paid back"
}

@Composable
private fun Loans(page: MonthPage, loans: LoanMonthUi) {
    Said("They count as neither spending nor income.")
    if (loans.lentMinor > 0) page.Line("You lent", loans.lentMinor)
    if (loans.paidYouBackMinor > 0) page.Line("Paid back to you", loans.paidYouBackMinor)
    if (loans.borrowedMinor > 0) page.Line("You borrowed", loans.borrowedMinor)
    if (loans.youPaidBackMinor > 0) page.Line("You paid back", loans.youPaidBackMinor)
    RowLine()
    if (loans.owedToYouNowMinor > 0 || loans.youOweNowMinor == 0L) page.Line("Owed to you now", loans.owedToYouNowMinor, strong = true)
    if (loans.youOweNowMinor > 0) page.Line("You owe now", loans.youOweNowMinor, strong = true)
    All("See all loans", page.actions.onOpenLoans)
}

@Composable
private fun Said(text: String) =
    Text(text, Modifier.padding(horizontal = PageEdge).padding(bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)

/** What something comes to. The currency is only said where it isn't the usual one. */
@Composable
private fun MonthPage.Line(name: String, minor: Long, strong: Boolean = false) =
    AmountLine(name, minor, currency, strong = strong, showCurrency = currency != "RWF")

/** The way from what is unfolded to the page about it. */
@Composable
private fun All(text: String, onClick: () -> Unit) = SmallButton(text, onClick, Modifier.padding(start = ScreenPadding, top = 6.dp))

@Composable
private fun Tile(icon: ImageVector) = HueAvatar(icon, Hue.GRAY)

/** The way into "Live off your savings", with its answer. */
@Composable
internal fun IndependenceCard(independence: IndependenceUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.PiggyBank, Hue.AQUA, size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Until you could live off your savings", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
                Text(independence.headline, style = MaterialTheme.typography.headlineSmall)
                Text(independence.note, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
            }
            Icon(AppIcons.CaretRight, contentDescription = "See how", tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
        }
    }
}

private const val BINANCE = "USDT"

package app.myfinance.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.insights.CategoryTotal
import app.myfinance.insights.Hue
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightKind
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.PlaceTotal
import app.myfinance.insights.RecurringPayment
import app.myfinance.ui.Format
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import java.time.LocalDate

/**
 * What tints the bar over a [list] once something is scrolled under it. The bar only hears of scrolling by hand, so a
 * list that goes back to its top by itself, as when its tab is tapped again, clears the tint here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberBarOver(list: LazyListState): TopAppBarScrollBehavior {
    val bar = TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(list, bar.state) {
        snapshotFlow { list.canScrollBackward }.collect { scrolled -> if (!scrolled) bar.state.contentOffset = 0f }
    }
    return bar
}

/**
 * The bar at the top of a screen: the background colour, tinted once the content scrolls under it. A tab has its
 * name large on the left. A page over the tabs has a round button back, and its name in the middle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    val height = barHeight(subtitle != null)
    if (onBack == null) {
        TopAppBar(
            title = {
                Column {
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Subtitle(subtitle)
                }
            },
            modifier = modifier,
            actions = {
                actions()
                Spacer(Modifier.width(BAR_EDGE))
            },
            expandedHeight = height,
            scrollBehavior = scrollBehavior,
            colors = colors,
        )
    } else {
        CenterAlignedTopAppBar(
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SlidesOn(title, Alignment.Center) {
                        Text(it, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Subtitle(subtitle, Alignment.Center)
                }
            },
            modifier = modifier,
            navigationIcon = { CircleIconButton(AppIcons.ArrowBack, "Back", onBack, Modifier.padding(start = BAR_EDGE)) },
            actions = {
                actions()
                Spacer(Modifier.width(BAR_EDGE))
            },
            expandedHeight = height,
            scrollBehavior = scrollBehavior,
            colors = colors,
        )
    }
}

/** Room for the title and the line under it at the text size set on the phone. */
@Composable
private fun barHeight(twoLines: Boolean): Dp {
    val type = MaterialTheme.typography
    val words = with(LocalDensity.current) { type.titleLarge.lineHeight.toDp() + if (twoLines) type.bodySmall.lineHeight.toDp() else 0.dp }
    return maxOf(TopAppBarDefaults.TopAppBarExpandedHeight, words + 12.dp)
}

/** The line under a title. */
@Composable
private fun Subtitle(text: String?, align: Alignment = Alignment.CenterStart) {
    if (text == null) return
    SlidesOn(text, align) {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Words in the bar that slide up into place when they change. */
@Composable
private fun SlidesOn(text: String, align: Alignment, words: @Composable (String) -> Unit) {
    AnimatedContent(
        text,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(110)) + slideOutVertically { -it / 2 }) using null
        },
        contentAlignment = align,
        label = "words",
    ) { words(it) }
}

/** What the bar's round buttons need beside them to line up with the edges of the cards below. */
private val BAR_EDGE = 8.dp

fun insightIcon(kind: InsightKind): ImageVector = when (kind) {
    InsightKind.BUDGET -> AppIcons.PieChart
    InsightKind.UNSORTED -> AppIcons.Category
    InsightKind.CATEGORY_UP -> AppIcons.TrendingUp
    InsightKind.CATEGORY_DOWN -> AppIcons.TrendingDown
    InsightKind.FEES -> AppIcons.Percent
    InsightKind.TOP_PLACE -> AppIcons.Storefront
    InsightKind.OVERDRAFT -> AppIcons.CreditCard
}

fun insightHue(kind: InsightKind): Hue = when (kind) {
    InsightKind.BUDGET -> Hue.YELLOW
    InsightKind.UNSORTED -> Hue.VIOLET
    InsightKind.CATEGORY_UP -> Hue.RED
    InsightKind.CATEGORY_DOWN -> Hue.GREEN
    InsightKind.FEES -> Hue.GRAY
    InsightKind.TOP_PLACE -> Hue.BLUE
    InsightKind.OVERDRAFT -> Hue.ORANGE
}

/** An observation as a card, for the row of insights on Home. */
@Composable
fun InsightCard(insight: Insight, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.width(280.dp).height(156.dp), onClick = onClick, contentPadding = PaddingValues(18.dp)) {
        HueAvatar(insightIcon(insight.kind), insightHue(insight.kind), size = 36.dp)
        Spacer(Modifier.height(12.dp))
        Text(moneyWords(insight.title), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(
            moneyWords(insight.text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How much of a month's spending was paid from Binance, under the total; nothing when none was. */
@Composable
fun FromBinanceNote(summary: MonthSummary) {
    if (summary.fromBinanceMinor <= 0 || summary.currency != "RWF") return
    Spacer(Modifier.height(8.dp))
    Text(
        "${moneyText(summary.fromBinanceMinor, summary.currency)} of it was paid from Binance.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** An observation as a list row, for the Insights screen. */
@Composable
fun InsightRow(insight: Insight, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().opensNext().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        HueAvatar(insightIcon(insight.kind), insightHue(insight.kind), size = 36.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(moneyWords(insight.title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(moneyWords(insight.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A category in a ranked list: its avatar, name and amount, and a bar whose length compares it with the
 * largest category. The share of the total is written at the end of the bar.
 */
@Composable
fun CategoryRankRow(
    total: CategoryTotal,
    maxMinor: Long,
    currency: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    barColor: Color = AppTheme.colors.chart,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(total.category, size = 38.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    total.category.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                AmountText(total.amountMinor, currency, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RankBar(
                    if (maxMinor > 0) (total.amountMinor.toDouble() / maxMinor).toFloat() else 0f,
                    modifier = Modifier.weight(1f),
                    color = barColor,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (total.percent == 0 && total.amountMinor > 0) "<1%" else "${total.percent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(32.dp),
                )
            }
        }
    }
}

/** A payment that comes back every week or month, with when it is next due. */
@Composable
fun RecurringRow(payment: RecurringPayment, today: LocalDate, currency: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(payment.category, size = 38.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(payment.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${payment.cadence.label} · next ${Format.nearDay(payment.nextDate, today)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        AmountText(payment.typicalMinor, currency, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f)
    }
}

/** A payee and what went to it. */
@Composable
fun PlaceRow(place: PlaceTotal, currency: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(place.category, size = 38.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(place.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    if (place.count == 1) "1 payment" else "${place.count} payments",
                    // A betting company runs both ways.
                    if (place.backMinor > 0) "${moneyText(place.backMinor, currency)} back" else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        CostText(place.amountMinor, currency, style = MaterialTheme.typography.titleSmall)
    }
}

/** What something cost you, or in green with a plus what you came out ahead when [minor] is below 0. */
@Composable
fun CostText(minor: Long, currency: String, style: TextStyle, modifier: Modifier = Modifier) = AmountText(
    if (minor < 0) -minor else minor,
    currency,
    modifier,
    style = style,
    color = if (minor < 0) AppTheme.colors.moneyIn else Color.Unspecified,
    signed = minor < 0,
    tabular = true,
    currencyScale = 0.72f,
)

/**
 * Six months of money going both ways, with the chosen month's figures under the chart. [inShort] and [outShort] name
 * those figures, where there is less room.
 */
@Composable
fun FlowsCard(
    title: String,
    flows: List<MonthFlow>,
    currency: String,
    modifier: Modifier = Modifier,
    inName: String = "Money in",
    outName: String = "Money out",
    inShort: String = inName,
    outShort: String = outName,
    netName: String = "Left over",
) {
    val colors = AppTheme.colors
    var selected by remember(flows) { mutableIntStateOf(flows.lastIndex) }
    val flow = flows.getOrNull(selected) ?: return
    AppCard(modifier) {
        SectionHeader(title, subtitle = "The last six months")
        Spacer(Modifier.height(14.dp))
        CashFlowChart(flows, currency, selected, onSelect = { selected = it })
        Spacer(Modifier.height(10.dp))
        LegendRow(listOf(colors.chartIncome to inName, colors.chartSpending to outName), line = false)
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = colors.grid)
        Spacer(Modifier.height(12.dp))
        Text(flow.month.format(MONTH), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat(inShort, flow.incomeMinor, currency, Modifier.weight(1f), showCurrency = false)
            MiniStat(outShort, flow.spentMinor, currency, Modifier.weight(1f), showCurrency = false)
            MiniStat(netName, flow.netMinor, currency, Modifier.weight(1f), signed = true, showCurrency = false)
        }
    }
}

/** A label and an amount on one line, for a card that adds something up. */
@Composable
fun AmountLine(label: String, minor: Long, currency: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        CostText(minor, currency, style = MaterialTheme.typography.titleSmall)
    }
}

/** A label and a value on one line, for detail lists. A value that names an account has the logo of its [company] in front. */
@Composable
fun LabelValueRow(label: String, value: String, modifier: Modifier = Modifier, company: Company? = null) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(0.58f)) {
            if (company != null) {
                LogoTile(company, size = 20.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

package app.myfinance.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import app.myfinance.ui.theme.Figures
import java.time.LocalDate

fun insightIcon(kind: InsightKind): ImageVector = when (kind) {
    InsightKind.BUDGET -> AppIcons.ChartPie
    InsightKind.UNSORTED -> AppIcons.Shapes
    InsightKind.CATEGORY_UP -> AppIcons.TrendUp
    InsightKind.CATEGORY_DOWN -> AppIcons.TrendDown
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

/** An observation as a card in its colour, for the row of insights on Home. */
@Composable
fun InsightCard(insight: Insight, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors.hue(insightHue(insight.kind))
    AppCard(modifier.width(260.dp).height(164.dp), onClick = onClick, contentPadding = PaddingValues(16.dp), color = colors.field) {
        Icon(insightIcon(insight.kind), contentDescription = null, tint = colors.ink, modifier = Modifier.size(26.dp))
        Spacer(Modifier.weight(1f))
        Text(moneyWords(insight.title), style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text(
            moneyWords(insight.text),
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink.copy(alpha = ON_FIELD),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How strong words that say less are in the ink of a coloured field. */
const val ON_FIELD = 0.82f

/** How much of a month's spending was paid from Binance, under the total; nothing when none was. */
@Composable
fun FromBinanceNote(summary: MonthSummary) {
    if (summary.fromBinanceMinor <= 0 || summary.currency != "RWF") return
    Text(
        "${moneyText(summary.fromBinanceMinor, summary.currency)} of the total was paid from Binance.",
        Modifier.padding(top = NextSentence),
        style = MaterialTheme.typography.bodyLarge,
        color = AppTheme.colors.muted,
    )
}

/** An observation as a list row, for the Insights screen. */
@Composable
fun InsightRow(insight: Insight, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().opensNext().clickable(onClick = onClick).padding(horizontal = PageEdge, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        HueAvatar(insightIcon(insight.kind), insightHue(insight.kind))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(moneyWords(insight.title), style = MaterialTheme.typography.titleMedium)
            Text(moneyWords(insight.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A category in a ranked list: its tile, name and amount, and a bar in its colour whose length compares it with the
 * largest category. The share of the total is written at the end of the bar.
 */
@Composable
fun CategoryRankRow(
    total: CategoryTotal,
    maxMinor: Long,
    currency: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(total.category)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WordsAndEnd(end = { AmountText(total.amountMinor, currency, style = Figures.row, showCurrency = currency != "RWF") }) {
                    RowName(total.category.name)
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RankBar(
                    if (maxMinor > 0) (total.amountMinor.toDouble() / maxMinor).toFloat() else 0f,
                    modifier = Modifier.weight(1f),
                    color = markOf(total.category.hue),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (total.percent == 0 && total.amountMinor > 0) "<1%" else "${total.percent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(min = 34.dp),
                )
            }
        }
    }
}

/** A colour strong enough for a mark by itself on the page: the field in the light, the brighter ink in the dark. */
@Composable
@ReadOnlyComposable
fun markOf(hue: Hue): Color = AppTheme.colors.run { hue(hue).let { if (dark) it.ink else it.field } }

/** A payment that comes back every week or month, with when it is next due. */
@Composable
fun RecurringRow(payment: RecurringPayment, today: LocalDate, currency: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(payment.category)
        Spacer(Modifier.width(14.dp))
        WordsAndEnd(end = { AmountText(payment.typicalMinor, currency, style = Figures.row, showCurrency = currency != "RWF") }) {
            RowName(payment.name)
            Text(
                "${payment.cadence.label} · next ${Format.nearDay(payment.nextDate, today)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A payee and what went to it. */
@Composable
fun PlaceRow(place: PlaceTotal, currency: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.opensNext().clickable(onClick = onClick) else Modifier)
            .padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(place.category)
        Spacer(Modifier.width(14.dp))
        WordsAndEnd(end = { CostText(place.amountMinor, currency, style = Figures.row, showCurrency = currency != "RWF") }) {
            RowName(place.name)
            Text(
                listOfNotNull(
                    place.code?.let { "Code $it" },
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
    }
}

/** What something cost you, or in green with a plus what you came out ahead when [minor] is below 0. */
@Composable
fun CostText(minor: Long, currency: String, style: TextStyle, modifier: Modifier = Modifier, showCurrency: Boolean = true) = AmountText(
    if (minor < 0) -minor else minor,
    currency,
    modifier,
    style = style,
    color = if (minor < 0) AppTheme.colors.moneyIn else Color.Unspecified,
    signed = minor < 0,
    showCurrency = showCurrency,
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
    PagePart(title, modifier, subtitle = "The last six months") {
        Column(Modifier.padding(horizontal = PageEdge)) {
            CashFlowChart(flows, currency, selected, onSelect = { selected = it })
            Spacer(Modifier.height(10.dp))
            LegendRow(listOf(Key(colors.chartIncome, inName), Key(colors.ink, outName)), line = false)
        }
        Spacer(Modifier.height(14.dp))
        AppCard(Modifier.padding(horizontal = ScreenPadding).fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            Text(flow.month.format(MONTH), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniStat(inShort, flow.incomeMinor, currency, Modifier.weight(1f), showCurrency = false)
                MiniStat(outShort, flow.spentMinor, currency, Modifier.weight(1f), showCurrency = false)
                MiniStat(netName, flow.netMinor, currency, Modifier.weight(1f), signed = true, showCurrency = false)
            }
        }
    }
}

/** A label and an amount on one line, for a card that adds something up. */
@Composable
fun AmountLine(label: String, minor: Long, currency: String, modifier: Modifier = Modifier, strong: Boolean = false, showCurrency: Boolean = true) {
    Row(modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        CostText(minor, currency, style = Figures.row, showCurrency = showCurrency)
    }
}

/**
 * A label and a value on one line, for detail lists, or the value under its label where rows are tight. One that names an
 * account has the logo of its [company] in front.
 */
@Composable
fun LabelValueRow(label: String, value: String, modifier: Modifier = Modifier, company: Company? = null, valueColor: Color = AppTheme.colors.ink) {
    val name = @Composable { place: Modifier ->
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = place)
    }
    val told = @Composable { place: Modifier, align: TextAlign ->
        Row(place, horizontalArrangement = if (align == TextAlign.End) Arrangement.End else Arrangement.Start) {
            if (company != null) {
                LogoTile(company, size = 22.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor, textAlign = align)
        }
    }
    val row = modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 13.dp)
    if (tightRows()) {
        Column(row) {
            name(Modifier)
            told(Modifier, TextAlign.Start)
        }
    } else {
        Row(row, verticalAlignment = Alignment.Top) {
            name(Modifier.weight(0.42f))
            Spacer(Modifier.width(12.dp))
            told(Modifier.weight(0.58f), TextAlign.End)
        }
    }
}

/** The line between two of those. */
@Composable
fun RowLine(modifier: Modifier = Modifier) = HorizontalDivider(modifier.padding(horizontal = PageEdge), color = AppTheme.colors.line)

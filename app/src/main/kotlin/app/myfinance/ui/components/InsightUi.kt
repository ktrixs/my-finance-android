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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.myfinance.insights.CategoryTotal
import app.myfinance.insights.Hue
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightKind
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.PlaceTotal
import app.myfinance.insights.RecurringPayment
import app.myfinance.ui.Format
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import java.time.LocalDate

/** The bar at the top of a screen: the background colour, tinted once the content scrolls under it. */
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
    TopAppBar(
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    AnimatedContent(
                        subtitle,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(110)) + slideOutVertically { -it / 2 }) using null
                        },
                        label = "subtitle",
                    ) {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(AppIcons.ArrowBack, contentDescription = "Back") }
            }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    )
}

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
                if (place.count == 1) "1 payment" else "${place.count} payments",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        AmountText(place.amountMinor, currency, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f)
    }
}

/** A label and a value on one line, for detail lists. */
@Composable
fun LabelValueRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.58f))
    }
}

package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.myfinance.data.LedgerRow
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import java.time.LocalDate

/** One transaction as a list shows it. [signedMinor] is negative for money out. */
@Immutable
data class TxItem(
    val id: Long,
    val title: String,
    val subtitle: String,
    val category: Category,
    val signedMinor: Long,
    val currency: String,
    val transfer: Boolean,
    /** Under the amount: the time, or the day for older rows. */
    val time: String,
    /** What it counts for in RWF, for spending and income on Binance; null for everything else. */
    val rwfMinor: Long? = null,
)

/** One day of a transaction list, with what was spent that day in RWF. */
@Immutable
data class DayGroup(val date: LocalDate, val title: String, val spentMinor: Long, val items: List<TxItem>)

/**
 * What a row adds to what a list says went out, in RWF: the amount for spending (less for a refund) and any fee. What
 * betting gave back counts as money in here, so that the sums over a list agree with its rows; only a month's figures
 * take it off what was put in.
 */
fun LedgerRow.spendingMinor(): Long {
    val t = inRwf.txn
    if (t.currency != LedgerRow.RWF) return 0
    val base = when {
        categorized.category.type != CategoryType.SPENDING -> 0L
        t.direction == Direction.DEBIT -> t.amountMinor
        categorized.category == Categories.BETTING -> 0L
        else -> -t.amountMinor
    }
    return base + t.feeMinor
}

/** What a row adds to what a list says came in, in RWF. */
fun LedgerRow.incomeMinor(): Long {
    val t = inRwf.txn
    val credit = t.direction == Direction.CREDIT
    return when {
        t.currency != LedgerRow.RWF -> 0
        categorized.category == Categories.BETTING -> if (credit) t.amountMinor else 0
        categorized.category.type == CategoryType.INCOME -> if (credit) t.amountMinor else -t.amountMinor
        else -> 0
    }
}

/**
 * Rows (newest first) grouped by day, each day headed "Today", "Yesterday" or its date. By default a
 * day's total is what was spent that day in RWF.
 */
fun groupByDay(
    rows: List<LedgerRow>,
    today: LocalDate,
    dayTotal: (List<LedgerRow>) -> Long = { day -> day.sumOf { it.spendingMinor() } },
    item: (LedgerRow) -> TxItem = { it.toItem() },
): List<DayGroup> =
    rows.groupBy { it.categorized.txn.date }.map { (date, dayRows) ->
        DayGroup(
            date = date,
            title = Format.dayHeader(date, today),
            spentMinor = dayTotal(dayRows).coerceAtLeast(0),
            items = dayRows.map(item),
        )
    }

/**
 * With [today], the row names the day ("Yesterday", "19 Dec") instead of the time, for lists not grouped by day.
 * In a list of one account, [within], it doesn't name that account again.
 */
fun LedgerRow.toItem(today: LocalDate? = null, within: Wallet? = null): TxItem {
    val e = entity
    val moneyIn = e.direction == Direction.CREDIT
    val whenText = if (today != null) Format.rowTime(e.occurredAt, e.utcOffsetSeconds, today) else Format.time(e.occurredAt, e.utcOffsetSeconds)
    val label = TxText.categoryLabel(this)
    val subtitle = if (wallet.type == within) label else "$label · ${wallet.displayName}"
    return TxItem(
        id = e.id,
        title = TxText.title(this),
        subtitle = subtitle,
        category = categorized.category,
        signedMinor = if (moneyIn) e.amountMinor else -e.amountMinor,
        currency = e.currency,
        transfer = categorized.category.type == CategoryType.TRANSFER,
        time = whenText,
        rwfMinor = inRwf.txn.takeIf { it.currency != e.currency && categorized.category.type != CategoryType.TRANSFER }?.amountMinor,
    )
}

@Composable
fun TransactionRow(item: TxItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().opensNext().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(item.category, size = 42.dp)
        Spacer(Modifier.width(14.dp))
        // Each line shares its own room: a long worth in RWF under the amount takes nothing from the name above it.
        Column(Modifier.weight(1f)) {
            TwoSided {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AmountText(
                    item.signedMinor,
                    item.currency,
                    style = MaterialTheme.typography.titleSmall,
                    signed = true,
                    tabular = true,
                    currencyScale = 0.72f,
                    color = when {
                        item.transfer -> MaterialTheme.colorScheme.onSurfaceVariant
                        item.signedMinor > 0 -> AppTheme.colors.moneyIn
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            TwoSided {
                Text(
                    moneyWords(item.subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    (item.rwfMinor?.let { moneyText(it, LedgerRow.RWF) + " · " } ?: "") + item.time,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** One line of a row, with something at either end of it. */
@Composable
private fun TwoSided(content: @Composable RowScope.() -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content)

/** A day heading in a list: "Today" on the left, what went out that day on the right. */
@Composable
fun DayHeader(title: String, spentMinor: Long, currency: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (spentMinor > 0) {
            AmountText(
                -spentMinor,
                currency,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                signed = true,
                tabular = true,
            )
        }
    }
}

/**
 * Each day under its heading, its transactions on one card. Every row is an item of its own, so a long day is put
 * together as it scrolls into view instead of all at once.
 */
fun LazyListScope.transactionDays(days: List<DayGroup>, currency: String, onOpen: (Long) -> Unit) {
    days.forEach { day ->
        item("h-${day.date}", "day") { DayHeader(day.title, day.spentMinor, currency, Modifier.animateItem().arrives()) }
        itemsIndexed(day.items, key = { _, item -> item.id }, contentType = { _, _ -> "transaction" }) { i, item ->
            TransactionRow(
                item,
                onClick = { onOpen(item.id) },
                Modifier.animateItem().arrives().padding(horizontal = ScreenPadding).partOfCard(first = i == 0, last = i == day.items.lastIndex),
            )
        }
    }
}

/** A row of a card whose rows are separate items. The first and last have the card's round corners. */
@Composable
internal fun Modifier.partOfCard(first: Boolean, last: Boolean): Modifier {
    val color = AppTheme.colors.card
    if (!first && !last) return background(color)
    val top = if (first) CARD_CORNER else 0.dp
    val bottom = if (last) CARD_CORNER else 0.dp
    return clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(color)
        .padding(top = if (first) 6.dp else 0.dp, bottom = if (last) 6.dp else 0.dp)
}

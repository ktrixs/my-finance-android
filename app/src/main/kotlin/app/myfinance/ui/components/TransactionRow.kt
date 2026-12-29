package app.myfinance.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.myfinance.data.LedgerRow
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categorized
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.unbroken
import java.time.LocalDate

/** One transaction as a list shows it. What rows show, with their fees, adds up to the sums over a list. */
@Immutable
data class TxItem(
    val id: Long,
    val title: String,
    val subtitle: String,
    val category: Category,
    /** Negative for money out. What it counts for, with what came back taken off, or all of it when it doesn't count. */
    val signedMinor: Long,
    val currency: String,
    /** Under the amount: the time, or the day for older rows. */
    val time: String,
    /** The amount is in what a list says went out or came in. What isn't stands in grey; see [Analytics.counts]. */
    val counts: Boolean = true,
    /** What it counts for in RWF, for spending and income on Binance; null for everything else. */
    val rwfMinor: Long? = null,
    /** What it cost on top, where the sums over the list have that in them. */
    val fee: FeeItem? = null,
    /** It has no category yet, and this is where the list asks for one. */
    val ask: Ask? = null,
)

/** The fee of a payment, or the interest in what the overdraft took back. In RWF as soon as that is known. */
@Immutable
data class FeeItem(val minor: Long, val currency: String, val interest: Boolean = false)

/** One day of a transaction list, with what was spent that day in RWF. */
@Immutable
data class DayGroup(val date: LocalDate, val title: String, val spentMinor: Long, val items: List<TxItem>)

/** What a row adds to what a list says went out, in RWF; see [Analytics.wentOut]. */
fun LedgerRow.spendingMinor(): Long = if (inRwf.txn.currency == LedgerRow.RWF) Analytics.wentOut(inRwf) else 0

/** What a row adds to what a list says came in, in RWF; see [Analytics.cameIn]. */
fun LedgerRow.incomeMinor(): Long = if (inRwf.txn.currency == LedgerRow.RWF) Analytics.cameIn(inRwf) else 0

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
            spentMinor = dayTotal(dayRows),
            items = dayRows.map(item),
        )
    }

/**
 * With [today], the row names the day ("Yesterday", "19 Dec") instead of the time, for lists not grouped by day.
 * In a list of one account, [within], it doesn't name that account again.
 */
fun LedgerRow.toItem(today: LocalDate? = null, within: Wallet? = null): TxItem {
    val e = entity
    val counts = Analytics.counts(categorized)
    fun written(c: Categorized) = if (counts) c.countsMinor else c.txn.amountMinor
    val whenText = if (today != null) Format.rowTime(e.occurredAt, e.utcOffsetSeconds, today) else Format.time(e.occurredAt, e.utcOffsetSeconds)
    val fee = (inRwf.takeIf { it.txn.currency == LedgerRow.RWF } ?: categorized).txn
    return TxItem(
        id = e.id,
        title = TxText.title(this),
        subtitle = TxText.cameBack(this) ?: if (wallet.type == within) TxText.categoryLabel(this) else TxText.filedAndWhere(this),
        category = categorized.category,
        signedMinor = if (e.direction == Direction.CREDIT) written(categorized) else -written(categorized),
        currency = e.currency,
        time = whenText,
        counts = counts,
        rwfMinor = inRwf.takeIf { it.txn.currency != e.currency && categorized.category.type != CategoryType.TRANSFER }?.let(::written),
        fee = if (fee.feeMinor > 0) FeeItem(fee.feeMinor, fee.currency, interest = TxText.isInterest(this)) else null,
    )
}

@Composable
fun TransactionRow(item: TxItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().opensNext().clickable(onClick = onClick).padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChangingAvatar(item.category)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (tightRows()) {
                RowName(item.title)
                Filed(item)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Amount(item)
                    WorthAndTime(item)
                }
            } else {
                // Each line shares its own room: a long worth in RWF under the amount takes nothing from the name above it.
                TwoSided {
                    RowName(item.title, Modifier.weight(1f))
                    Amount(item)
                }
                TwoSided {
                    Filed(item, Modifier.weight(1f))
                    WorthAndTime(item)
                }
            }
        }
    }
}

@Composable
private fun Amount(item: TxItem) = AmountText(
    item.signedMinor,
    item.currency,
    style = Figures.row,
    signed = true,
    // RWF goes without saying: nearly everything is in it, and the page says so at its top.
    showCurrency = item.currency != LedgerRow.RWF,
    color = when {
        !item.counts -> MaterialTheme.colorScheme.onSurfaceVariant
        item.signedMinor > 0 -> AppTheme.colors.moneyIn
        else -> MaterialTheme.colorScheme.onSurface
    },
)

/** What it counts as, and which account it is from. */
@Composable
private fun Filed(item: TxItem, modifier: Modifier = Modifier) =
    Small(moneyWords(item.subtitle), modifier, maxLines = if (tightRows()) 2 else 1)

/** "20,294 RWF · fee 100 · 14:32". */
@Composable
private fun WorthAndTime(item: TxItem) = Small(
    listOfNotNull(
        item.rwfMinor?.let { moneyText(it, LedgerRow.RWF) },
        item.fee?.let { (if (it.interest) "interest " else "fee ") + if (it.currency == LedgerRow.RWF) moneyNumber(it.minor) else moneyText(it.minor, it.currency) }?.unbroken(),
        item.time,
    ).joinToString(" · "),
)

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) = Text(
    text,
    modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
)

/** One line of a row, with something at either end of it. */
@Composable
private fun TwoSided(content: @Composable RowScope.() -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content)

/** A day heading in a list: "Today" on the left, what went out that day on the right. */
@Composable
fun DayHeader(title: String, spentMinor: Long, currency: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = PageEdge, end = PageEdge, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (spentMinor > 0) {
            AmountText(-spentMinor, currency, style = Figures.small, color = MaterialTheme.colorScheme.onSurfaceVariant, signed = true, showCurrency = currency != LedgerRow.RWF)
        }
    }
}

/**
 * Each day under its heading, its transactions straight on the page. Every row is an item of its own, so a long day is
 * put together as it scrolls into view instead of all at once.
 */
fun LazyListScope.transactionDays(days: List<DayGroup>, currency: String, onOpen: (Long) -> Unit) {
    days.forEach { day ->
        item("h-${day.date}", "day") { DayHeader(day.title, day.spentMinor, currency, Modifier.animateItem().arrives()) }
        items(day.items, key = { item -> item.id }, contentType = { "transaction" }) { item ->
            PaymentRow(item, onClick = { onOpen(item.id) }, Modifier.animateItem().arrives())
        }
    }
}

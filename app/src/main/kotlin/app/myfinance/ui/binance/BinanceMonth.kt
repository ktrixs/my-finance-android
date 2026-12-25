package app.myfinance.ui.binance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.myfinance.data.BinanceState
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.db.isP2pOrder
import app.myfinance.insights.Analytics
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Hue
import app.myfinance.parser.Direction
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.icons.AppIcons
import java.time.YearMonth

/** The ways USDT comes to Binance and leaves it, by what they count as. */
enum class MoveKind(val label: String, val icon: ImageVector) {
    BOUGHT("Bought", AppIcons.Savings),
    RECEIVED("Received", AppIcons.CallReceived),
    CAME_IN("From other wallets", AppIcons.ArrowDownward),
    PAID("Paid", AppIcons.CreditCard),
    SOLD("Sold", AppIcons.CallMade),
    WENT_OUT("To other wallets", AppIcons.ArrowUpward),
}

/** One of those ways in one month: what it did to the balance, and what became of it in your spending, income and savings. */
@Immutable
data class MoveLine(val kind: MoveKind, val signedUsdtMinor: Long, val detail: String)

object BinanceMonth {
    /** What moved on Binance in [month], way by way; ways with nothing in them are left out. */
    fun lines(state: BinanceState, month: YearMonth): List<MoveLine> {
        val paidFor = state.buys.associate { it.usdtTxId to it.rwfMinor } + state.sales.associate { it.usdtTxId to it.rwfMinor }
        return state.entries.filter { YearMonth.from(it.categorized.txn.date) == month }
            .groupBy { kindOf(it, exchanged = it.id in paidFor) }
            .map { (kind, rows) -> MoveLine(kind, rows.sumOf(::signed), detail(kind, rows, paidFor)) }
            .sortedBy { it.kind }
    }

    private fun kindOf(row: LedgerRow, exchanged: Boolean): MoveKind {
        val credit = row.entity.direction == Direction.CREDIT
        return when {
            exchanged || row.entity.isP2pOrder -> if (credit) MoveKind.BOUGHT else MoveKind.SOLD
            // A refund comes off what was paid.
            row.categorized.category.type == CategoryType.SPENDING -> MoveKind.PAID
            row.categorized.category.type == CategoryType.INCOME -> MoveKind.RECEIVED
            else -> if (credit) MoveKind.CAME_IN else MoveKind.WENT_OUT
        }
    }

    private fun signed(row: LedgerRow): Long = with(row.categorized.txn) {
        if (direction == Direction.CREDIT) amountMinor else -(amountMinor + feeMinor)
    }

    private fun detail(kind: MoveKind, rows: List<LedgerRow>, paidFor: Map<Long, Long>): String {
        // Null while no rate is known.
        val inRwf = rows.map { it.inRwf.txn }.takeIf { all -> all.all { it.currency == LedgerRow.RWF } }
        fun rwf(minor: Long) = Money.format(minor, LedgerRow.RWF)
        fun count(one: String, many: String) = "${rows.size} ${if (rows.size == 1) one else many}"
        return when (kind) {
            MoveKind.BOUGHT, MoveKind.SOLD -> {
                val total = inRwf?.let { all -> rows.indices.sumOf { paidFor[rows[it].id] ?: all[it].amountMinor } }
                val times = if (kind == MoveKind.BOUGHT) count("buy", "buys") + ". Saved, not spent" else count("sale", "sales") + ". Out of your savings, not income"
                total?.let { "${rwf(it)} in $times" } ?: times
            }
            MoveKind.PAID -> {
                val total = inRwf?.let { rows.sumOf { Analytics.spent(it.inRwf) } }
                count("payment", "payments") + when {
                    total == null -> ". Set the rate to count it as spending"
                    total > 0 -> ", ${rwf(total)} of this month's spending"
                    // More came back than was paid.
                    else -> ", taken off this month's spending"
                }
            }
            MoveKind.RECEIVED -> inRwf?.let { all -> "${rwf(all.sumOf { it.amountMinor })} of this month's income" } ?: "Set the rate to count it as income"
            MoveKind.CAME_IN -> count("transfer", "transfers") + ". Not income"
            MoveKind.WENT_OUT -> {
                val fees = inRwf?.sumOf { it.feeMinor } ?: 0
                count("transfer", "transfers") + ". Not spending" + if (fees > 0) ", but for ${rwf(fees)} of fees" else ""
            }
        }
    }
}

/** What moved on Binance this month, and what each part of it counts as. */
@Composable
internal fun BinanceMonthCard(lines: List<MoveLine>, modifier: Modifier = Modifier) {
    AppCard(modifier, contentPadding = PaddingValues(vertical = 14.dp)) {
        SectionHeader("This month", Modifier.padding(horizontal = 20.dp), subtitle = "What came to Binance and left it, and what it counts as")
        Spacer(Modifier.height(4.dp))
        lines.forEach { line ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                HueAvatar(line.kind.icon, Hue.ORANGE, size = 36.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(line.kind.label, style = MaterialTheme.typography.bodyLarge)
                    Text(moneyWords(line.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                AmountText(
                    line.signedUsdtMinor,
                    BinanceBook.CURRENCY,
                    style = MaterialTheme.typography.bodyLarge,
                    signed = true,
                    tabular = true,
                    currencyScale = 0.75f,
                )
            }
        }
        if (lines.any { it.kind == MoveKind.CAME_IN || it.kind == MoveKind.WENT_OUT }) {
            Text(
                "The app can't tell whose the other wallets are. If one of these paid someone, or paid you, open it in the history and pick what it was.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

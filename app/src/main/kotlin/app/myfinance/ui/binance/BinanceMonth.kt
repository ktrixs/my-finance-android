package app.myfinance.ui.binance

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.Figures
import java.time.YearMonth

/** The ways USDT comes to Binance and leaves it, by what they count as. */
enum class MoveKind(val label: String, val icon: ImageVector, val hue: Hue) {
    BOUGHT("Bought", AppIcons.PiggyBank, Hue.AQUA),
    RECEIVED("Received", AppIcons.ArrowIn, Hue.GREEN),
    CAME_IN("From other wallets", AppIcons.ArrowDown, Hue.GRAY),
    PAID("Paid", AppIcons.CreditCard, Hue.ORANGE),
    SOLD("Sold", AppIcons.ArrowOut, Hue.BLUE),
    WENT_OUT("To other wallets", AppIcons.ArrowUp, Hue.GRAY),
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
                val payments = rows.count { it.entity.direction == Direction.DEBIT && it.categorized.countsMinor > 0 }
                val paid = if (payments == 1) "1 payment" else "$payments payments"
                when {
                    payments == 0 -> "Came back, so it isn't spending"
                    total == null -> "$paid. Set the rate to count it as spending"
                    total > 0 -> "$paid, ${rwf(total)} of this month's spending"
                    // A betting company gave back more than it got.
                    else -> "$paid, nothing of this month's spending"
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
internal fun BinanceMonthPart(lines: List<MoveLine>, modifier: Modifier = Modifier) {
    PagePart("This month", modifier, subtitle = "What came to Binance and left it, and what it counts as") {
        lines.forEach { line ->
            Row(Modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                HueAvatar(line.kind.icon, line.kind.hue)
                Spacer(Modifier.width(14.dp))
                WordsAndEnd(
                    end = {
                        AmountText(
                            line.signedUsdtMinor,
                            BinanceBook.CURRENCY,
                            style = Figures.row,
                            signed = true,
                            tabular = true,
                            currencyScale = 0.75f,
                        )
                    },
                ) {
                    Text(line.kind.label, style = MaterialTheme.typography.titleMedium)
                    Text(moneyWords(line.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (lines.any { it.kind == MoveKind.CAME_IN || it.kind == MoveKind.WENT_OUT }) {
            Text(
                "The app can't tell whose the other wallets are. If one of these paid someone, or paid you, open it in the history and pick what it was.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = PageEdge, vertical = 8.dp),
            )
        }
    }
}

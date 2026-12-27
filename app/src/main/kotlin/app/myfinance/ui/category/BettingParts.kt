package app.myfinance.ui.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.myfinance.insights.BettingTotal
import app.myfinance.insights.Categories
import app.myfinance.ui.Format
import app.myfinance.ui.components.AmountLine
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.FlowsCard
import app.myfinance.ui.components.LeadMark
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.MiniStat
import app.myfinance.ui.components.PageLead
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.theme.AppTheme
import java.time.format.TextStyle
import java.util.Locale

/** The top of Betting's page: the month, the last six and all of it, each with what went in and what came back. */
internal fun LazyListScope.bettingParts(betting: BettingUi, state: CategoryUiState) {
    item("month") { BettingMonth(betting, state) }
    if (betting.flows.count { it.incomeMinor > 0 || it.spentMinor > 0 } > 1) {
        item("flows") {
            FlowsCard("Month by month", betting.flows, state.currency, inName = "Came back", outName = "Put in", netName = "Result")
        }
    }
    // With one month of it, the first part has said it all.
    if (betting.ever != betting.month) item("ever") { BettingEver(betting, state.currency) }
}

@Composable
private fun BettingMonth(betting: BettingUi, state: CategoryUiState) {
    val colors = AppTheme.colors
    val cost = betting.month.costMinor
    val ahead = cost < 0
    val result = when {
        ahead -> "Ahead"
        cost > 0 -> "Cost you"
        else -> "Betting"
    }
    PageLead(
        mark = { CategoryAvatar(Categories.BETTING, size = LeadMark) },
        title = result + if (state.month == state.currentMonth) " this month" else " in ${state.month.format(MONTH)}",
        figure = {
            RollingAmount(
                if (ahead) -cost else cost,
                state.currency,
                style = MaterialTheme.typography.displayLarge,
                color = if (ahead) colors.moneyIn else colors.ink,
                signed = ahead,
            )
        },
    ) {
        Text(monthWords(betting, state), style = MaterialTheme.typography.bodyLarge, color = colors.muted)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("You put in", betting.month.putInMinor, state.currency, Modifier.weight(1f))
            MiniStat("Came back", betting.month.cameBackMinor, state.currency, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "What comes back is taken off what you put in that month. In a month you are ahead, what is on top counts as income.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
    }
}

@Composable
private fun BettingEver(betting: BettingUi, currency: String) {
    val ever = betting.ever
    PagePart("Since ${Format.date(betting.since)}", subtitle = "All the betting the app knows of") {
        AmountLine("Put in, ${payments(ever)}", ever.putInMinor, currency)
        AmountLine("Came back, ${payouts(ever)}", ever.cameBackMinor, currency)
        RowLine()
        AmountLine(if (ever.costMinor < 0) "Ahead" else "Cost you", ever.costMinor, currency, strong = true)
    }
}

/** "23 payments, 1 payout. November ended 27,000 RWF ahead." */
@Composable
private fun monthWords(betting: BettingUi, state: CategoryUiState): String {
    val month = betting.month
    val before = betting.monthBefore
    val beforeName = state.month.minusMonths(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    return listOfNotNull(
        if (month.isEmpty) "No betting in ${state.month.format(MONTH)}" else "${payments(month)}, ${payouts(month)}",
        when {
            before.isEmpty -> null
            before.costMinor < 0 -> "$beforeName ended ${moneyText(-before.costMinor, state.currency)} ahead"
            before.costMinor == 0L -> "$beforeName came out even"
            else -> "$beforeName cost you ${moneyText(before.costMinor, state.currency)}"
        },
    ).joinToString(" ") { "$it." }
}

private val BettingTotal.isEmpty: Boolean get() = payments + payouts == 0

private fun payments(total: BettingTotal): String = if (total.payments == 1) "1 payment" else "${total.payments} payments"

private fun payouts(total: BettingTotal): String = when (total.payouts) {
    0 -> "nothing back"
    1 -> "1 payout"
    else -> "${total.payouts} payouts"
}

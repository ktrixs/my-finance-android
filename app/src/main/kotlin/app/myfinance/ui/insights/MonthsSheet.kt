package app.myfinance.ui.insights

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.myfinance.insights.MonthFlow
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppSheet
import app.myfinance.ui.components.MONTH
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.RankBar
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.SheetTitle
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import java.time.YearMonth

/** Every month there is anything of, to go to one. It comes up from under the name of the month the page is about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MonthsSheet(months: List<MonthFlow>, chosen: YearMonth, current: YearMonth, currency: String, onPick: (YearMonth) -> Unit, onDismiss: () -> Unit) =
    AppSheet(onDismiss) { MonthsToPickFrom(months, chosen, current, currency, onPick) }

/** The [months] with what each of them cost, the newest first, next to the most expensive one. */
@Composable
internal fun MonthsToPickFrom(months: List<MonthFlow>, chosen: YearMonth, current: YearMonth, currency: String, onPick: (YearMonth) -> Unit) {
    val most = months.maxOf { it.spentMinor }.coerceAtLeast(1)
    SheetTitle("Go to a month", subtitle = "What you spent in each")
    LazyColumn(
        // The one the page is about is in sight, with some of what is around it.
        state = rememberLazyListState((months.indexOfFirst { it.month == chosen } - 3).coerceAtLeast(0)),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        items(months, key = { it.month.toString() }) { flow ->
            val here = flow.month == chosen
            Column(
                Modifier.fillMaxWidth()
                    .selectable(here, role = Role.RadioButton) { onPick(flow.month) }
                    .padding(horizontal = PageEdge, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WordsAndEnd(end = { AmountText(flow.spentMinor, currency, style = Figures.row, showCurrency = currency != "RWF") }) {
                        RowName(if (flow.month.year == current.year) monthName(flow.month) else flow.month.format(MONTH))
                    }
                }
                Spacer(Modifier.height(6.dp))
                RankBar(
                    (flow.spentMinor.toDouble() / most).toFloat(),
                    color = if (here) AppTheme.colors.ink else AppTheme.colors.chartMuted,
                )
            }
        }
    }
}

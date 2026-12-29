package app.myfinance.ui.untold

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Untold
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.BOX_MARK
import app.myfinance.ui.components.DetailBox
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PartTitle
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.tightRows
import app.myfinance.ui.components.walletHue
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.HomeViewModel
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Money that moved on I&M without an alert. What the page shows is part of what Home knows. */
@Composable
fun UntoldScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: HomeViewModel) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    UntoldContent(state, onBack, onCount = { viewModel.count(it, onOpenTransaction) })
}

@Composable
fun UntoldContent(state: HomeUiState, onBack: () -> Unit = {}, onCount: (Untold) -> Unit = {}) {
    val list = rememberLazyListState()
    val untold = state.accounts.firstOrNull { it.card.type == Wallet.IM_BANK }?.untold.orEmpty()
    Scaffold(
        topBar = { AppTopBar("Without an alert", onBack = onBack, over = list) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            gap = 0.dp,
        ) {
            if (untold.isEmpty()) {
                item("none") { EmptyState(AppIcons.CheckCircle, "Nothing is missing", "Every balance I&M states leads to the next one.", hue = walletHue(Wallet.IM_BANK)) }
                return@ArrivingList
            }
            item("why") {
                Text(
                    "I&M doesn't send an alert for everything, but every alert says what is on the account. Where one doesn't lead to the " +
                        "next, money moved in between. No figure has it in until you count it, and then you can say what it was for.",
                    Modifier.padding(horizontal = PageEdge).padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppTheme.colors.muted,
                )
            }
            untold.groupBy { it.month }.forEach { (month, those) ->
                item("m-$month") { MonthTitle(month, those) }
                items(those, key = { "u-${it.after}-${it.before}" }, contentType = { "untold" }) { one ->
                    UntoldRow(one, onCount = { onCount(one) }, Modifier.animateItem().arrives())
                }
            }
        }
    }
}

/** The way there from I&M's page. */
@Composable
fun UntoldBox(untold: List<Untold>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        DetailBox("Money moved without an alert", moneyWords(UntoldText.largest(untold)), onClick, mark = { HueAvatar(AppIcons.Bank, walletHue(Wallet.IM_BANK), size = BOX_MARK) })
    }
}

@Composable
private fun MonthTitle(month: YearMonth, those: List<Untold>) {
    val left = -those.filter { it.minor < 0 }.sumOf { it.minor }
    val came = those.filter { it.minor > 0 }.sumOf { it.minor }
    PartTitle(
        month.format(MONTH),
        Modifier.padding(bottom = 4.dp),
        subtitle = listOfNotNull(
            left.takeIf { it > 0 }?.let { "${moneyText(it, "RWF")} left" },
            came.takeIf { it > 0 }?.let { "${moneyText(it, "RWF")} came" },
        ).joinToString(", "),
    )
}

@Composable
private fun UntoldRow(untold: Untold, onCount: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(start = PageEdge, end = PageEdge, top = 10.dp, bottom = 4.dp)) {
        val name = @Composable { at: Modifier -> RowName(UntoldText.title(untold), at, lines = 2) }
        // It is in no sum, so it is grey like all that isn't.
        val amount = @Composable { AmountText(untold.minor, "RWF", style = Figures.row, signed = true, showCurrency = false, color = AppTheme.colors.muted) }
        if (tightRows()) {
            name(Modifier)
            amount()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                name(Modifier.weight(1f))
                amount()
            }
        }
        Text(moneyWords(UntoldText.proof(untold)), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)
        SmallButton("Count it", onCount, Modifier.padding(top = 2.dp))
    }
}

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

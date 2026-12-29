package app.myfinance.ui.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayRoute
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ExamplePill
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.walletHue
import app.myfinance.ui.components.walletIcon
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.pay.PayButtons
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.untold.UntoldBox

/** Where an account's page leads. */
data class AccountActions(
    val onBack: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    /** Everything on this account, in Activity. */
    val onOpenActivity: () -> Unit = {},
    val onPay: (PayRoute) -> Unit = {},
    /** To what moved on I&M without an alert. */
    val onOpenUntold: () -> Unit = {},
)

@Composable
fun AccountScreen(type: Wallet, actions: AccountActions, viewModel: HomeViewModel) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    AccountContent(state, type, actions)
}

/** One account: its note, ways to pay from it if it is MoMo, and what moved on it last. */
@Composable
fun AccountContent(state: HomeUiState, type: Wallet, actions: AccountActions = AccountActions()) {
    val account = state.accounts.firstOrNull { it.card.type == type }
    val card = account?.card
    val list = rememberLazyListState()
    val noteGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    Scaffold(
        topBar = {
            // The note says what the page is about, until it is scrolled away.
            AppTopBar(
                title = if (noteGone) card?.name.orEmpty() else "",
                subtitle = card?.amountMinor?.takeIf { noteGone }?.let { moneyText(it, card.currency) },
                onBack = actions.onBack,
                over = list,
                actions = { if (state.example && type == Wallet.MOMO) ExamplePill() },
            )
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        val fresh = rememberNewcomers(account?.recent.orEmpty())
        ArrivingList(
            ready = account != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            gap = 0.dp,
        ) {
            if (account == null) return@ArrivingList
            item("note") { WholeNote(account, state.today, Modifier.padding(horizontal = ScreenPadding)) }
            if (type == Wallet.MOMO) {
                item("pay") { PayButtons(state.payBank, actions.onPay, Modifier.padding(horizontal = 8.dp).padding(top = 14.dp)) }
            }
            state.bankNotice?.takeIf { type == Wallet.IM_BANK }?.let { notice ->
                item("bank") { BankNoticeCard(notice, actions.onOpenSettings, Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = 16.dp)) }
            }
            if (account.untold.isNotEmpty()) {
                item("untold") { UntoldBox(account.untold, actions.onOpenUntold, Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = 16.dp)) }
            }
            if (account.recent.isEmpty()) {
                item("none") {
                    EmptyState(walletIcon(type), "Nothing on ${account.card.name} yet", "What moves on this account shows up here.", hue = walletHue(type))
                }
            } else {
                latest("Latest on ${account.card.name}", account.recent, fresh, onAll = actions.onOpenActivity, actions.onOpenTransaction)
            }
        }
    }
}

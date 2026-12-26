package app.myfinance.ui.pay

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.insights.Hue
import app.myfinance.pay.PayRoute
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class PayTabViewModel @Inject constructor(book: PayBook) : ViewModel() {
    val state: StateFlow<PayTabState> = book.data.filterNotNull()
        .map { PayTab.build(it, System.currentTimeMillis()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PayTabState())
}

/** Where the Pay tab leads. Every action defaults to doing nothing, for pictures of it. */
data class PayTabActions(
    val onPay: (PayRoute) -> Unit = {},
    val onPayAgain: (PayAgain) -> Unit = {},
    val onOpenTokens: () -> Unit = {},
)

@Composable
fun PayTabScreen(actions: PayTabActions, viewModel: PayTabViewModel = hiltViewModel()) {
    val state by viewModel.state.collectWhenSeen { it.loading }
    PayTabContent(state, actions)
}

/**
 * Everything MoMo pays for, from one place: someone's number, a shop, your bank and every bill, and those you paid
 * before with nothing left to say but how much. Paying itself opens over this page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayTabContent(
    state: PayTabState,
    actions: PayTabActions = PayTabActions(),
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val list = rememberTabListState(Tab.PAY)
    val scroll = rememberBarOver(list)
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Pay", subtitle = momoHad(state.momoMinor, state.momoAt, today, zone), scrollBehavior = scroll) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(
                start = ScreenPadding,
                top = padding.calculateTopPadding() + 4.dp,
                end = ScreenPadding,
                bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp,
            ),
        ) {
            if (state.loading) return@ArrivingList
            item("ways") { PayButtons(state.bank, actions.onPay) }
            // One that may still have to be typed into the meter comes first, and makes way again after a few days.
            val token = state.token
            if (token != null && state.tokenIsNew) {
                item("new-token") {
                    TokenCard(
                        token.token,
                        Modifier.animateItem(),
                        about = listOfNotNull(token.token.about, asOf(token, today)).joinToString(", ").replaceFirstChar { it.uppercase() },
                    ) {
                        if (state.tokens > 1) TextButton(onClick = actions.onOpenTokens) { Text("See all") }
                    }
                }
            }
            if (state.again.isNotEmpty()) item("again") { AgainCard(state.again, actions.onPayAgain, Modifier.animateItem()) }
            item("bills") { BillsCard(actions.onPay, Modifier.animateItem()) }
            if (token != null && !state.tokenIsNew) item("tokens") { TokensRow(token, today, actions.onOpenTokens, Modifier.animateItem()) }
        }
    }
}

/** Those you paid before, in a row to look through. */
@Composable
private fun AgainCard(again: List<PayAgain>, onPay: (PayAgain) -> Unit, modifier: Modifier = Modifier) {
    val row = rememberLazyListState()
    // Whoever you paid last comes first. By itself the row would stay on the one that was first until then.
    val first = again.first().payee.key
    var seenFirst by rememberSaveable { mutableStateOf(first) }
    LaunchedEffect(first) {
        if (seenFirst != first) row.animateScrollToItem(0)
        seenFirst = first
    }
    // It scrolls, so larger text can have the room it needs.
    val each = 84.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.7f)
    AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp)) {
        SectionHeader("Pay again", Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(6.dp))
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = 8.dp)) {
            items(again, key = { it.payee.key }) { AgainButton(it, onPay, Modifier.animateItem().width(each)) }
        }
    }
}

/** Up to two lines for a name, or one with what tells it apart under it. */
@Composable
private fun AgainButton(again: PayAgain, onPay: (PayAgain) -> Unit, modifier: Modifier) {
    val bill = Bills.of(again.payee.kind)
    val style = MaterialTheme.typography.labelMedium
    PictureButton(
        onClick = { onPay(again) },
        picture = {
            val round = Modifier.opensNext(PICTURE / 2)
            if (bill == null) PayeeAvatar(again.payee, round, PICTURE) else HueAvatar(bill.icon, bill.hue, round, PICTURE)
        },
        modifier = modifier,
    ) {
        Text(
            again.payee.name,
            style = style,
            textAlign = TextAlign.Center,
            maxLines = if (again.under == null) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        again.under?.let { Text(it, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    }
}

/** Every bill that MTN's menus take, for whoever would otherwise have to know its code. */
@Composable
private fun BillsCard(onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp)) {
        SectionHeader("Bills and top-ups", Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.padding(horizontal = 8.dp)) {
            val inOneRow = if (maxWidth < WIDE) Bills.ALL.size / 2 else Bills.ALL.size
            val style = rememberFitting(Bills.ALL.map { it.title }, MaterialTheme.typography.labelMedium, maxWidth / inOneRow - 4.dp)
            Column {
                Bills.ALL.chunked(inOneRow).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { bill ->
                            PictureButton(
                                onClick = { onPay(bill.route) },
                                picture = { PayTile(null, bill.icon, bill.hue, PICTURE) },
                                modifier = Modifier.weight(1f),
                            ) { Text(bill.title, style = style, maxLines = 1) }
                        }
                    }
                }
            }
        }
    }
}

/** The way to the electricity tokens of before. */
@Composable
private fun TokensRow(last: BoughtToken, today: LocalDate, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Bolt, Hue.YELLOW)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Electricity tokens", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Last: " + listOfNotNull(last.token.about?.replaceFirstChar { it.lowercase() }, asOf(last, today)).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "today 14:20", or "19 Dec". */
private fun asOf(token: BoughtToken, today: LocalDate): String =
    HomeStateBuilder.asOfLocal(Format.at(token.at, token.utcOffsetSeconds).toLocalDateTime(), today).unbroken()

private val PICTURE = 52.dp

/** From here on there is room for all the bills in one row: a phone on its side, or a tablet. */
private val WIDE = 560.dp

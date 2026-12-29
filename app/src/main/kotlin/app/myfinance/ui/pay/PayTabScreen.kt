package app.myfinance.ui.pay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.insights.Hue
import app.myfinance.pay.PayRoute
import app.myfinance.ui.Format
import app.myfinance.ui.LocalBarRoom
import app.myfinance.ui.Tab
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.FieldButton
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PictureButton
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.TabTopBar
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.OpenLand
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.rememberTabListState
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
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
    /** To the page with the one field that takes anyone, and there with your contacts to pick from. */
    val onFind: () -> Unit = {},
    val onContacts: () -> Unit = {},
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
 * Everything MoMo pays for, from one place: anyone by name, number or code, those you paid before with nothing left to
 * say but how much, someone new, and every bill. Paying itself opens over this page.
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
        topBar = { TabTopBar("Pay", scroll, list) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + LocalBarRoom.current + 24.dp,
            ),
            gap = 0.dp,
        ) {
            item("momo") { MomoPart(state, actions, padding.calculateTopPadding(), today, zone) }
            if (state.loading) return@ArrivingList
            // One that may still have to be typed into the meter comes first, and makes way again after a few days.
            val token = state.token
            if (token != null && state.tokenIsNew) {
                item("new-token") {
                    TokenCard(
                        token.token,
                        Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = CardGap),
                        about = listOfNotNull(token.token.about, asOf(token, today)).joinToString(", ").replaceFirstChar { it.uppercase() },
                        onAll = if (state.tokens > 1) actions.onOpenTokens else null,
                    )
                }
            }
            if (state.again.isNotEmpty()) item("again") { AgainPart(state.again, actions.onPayAgain, Modifier.animateItem()) }
            item("new") {
                PagePart("Someone new", Modifier.animateItem()) { PayButtons(state.bank, actions.onPay, Modifier.padding(horizontal = 10.dp)) }
            }
            item("bills") { BillsPart(actions.onPay, Modifier.animateItem()) }
            if (token != null && !state.tokenIsNew) item("tokens") {
                TokensRow(token, today, actions.onOpenTokens, Modifier.animateItem().padding(horizontal = ScreenPadding).padding(top = 18.dp))
            }
        }
    }
}

/** What there is to pay from, as MoMo's last message had it, and the one field to say who gets it. */
@Composable
private fun MomoPart(state: PayTabState, actions: PayTabActions, above: Dp, today: LocalDate, zone: ZoneId) {
    val colors = AppTheme.colors
    LandPart(above, OpenLand.LOW, scenery = { density, size, top -> OpenLand(density, size, top, colors, low = true) }) {
        Column(Modifier.padding(start = PageEdge, end = OpenLand.BESIDE)) {
            val at = state.momoAt
            Text(
                when {
                    state.loading -> ""
                    state.momoMinor == null || at == null -> "From your MoMo"
                    else -> "On MoMo, ${HomeStateBuilder.asOfLocal(Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime(), today)}"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.loading || state.momoMinor != null) {
                RollingAmount(state.momoMinor, "RWF", style = MaterialTheme.typography.displayMedium)
            } else {
                Text("The balance comes with MoMo's next message.", Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        FieldButton(PayText.ANYONE, AppIcons.Search, actions.onFind, Modifier.padding(horizontal = ScreenPadding).padding(top = 10.dp)) {
            ContactsButton(actions.onContacts)
        }
    }
}

/** Those you paid before, in a row to look through. */
@Composable
private fun AgainPart(again: List<PayAgain>, onPay: (PayAgain) -> Unit, modifier: Modifier = Modifier) {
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
    PagePart("Pay again", modifier) {
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = ScreenPadding - 7.dp)) {
            items(again, key = { it.payee.key }) { AgainButton(it, onPay, Modifier.animateItem().width(each)) }
        }
    }
}

/** What they are called, and what you paid them last. */
@Composable
private fun AgainButton(again: PayAgain, onPay: (PayAgain) -> Unit, modifier: Modifier) {
    val bill = Bills.of(again.payee.kind)
    val style = MaterialTheme.typography.labelMedium
    PictureButton(
        onClick = { onPay(again) },
        picture = {
            val round = Modifier.opensNext(ROUND / 2)
            if (bill == null) PayeeAvatar(again.payee, round, ROUND, CircleShape) else HueAvatar(bill.icon, bill.hue, round, ROUND, CircleShape)
        },
        modifier = modifier,
    ) {
        val under = again.lastMinor != null || again.under != null
        Text(
            again.name,
            style = style,
            textAlign = TextAlign.Center,
            maxLines = if (under) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp).semantics { contentDescription = again.payee.name },
        )
        if (again.lastMinor != null) {
            AmountText(again.lastMinor, "RWF", style = Figures.small, showCurrency = false)
        } else {
            again.under?.let { Text(it, style = style, color = AppTheme.colors.muted, maxLines = 1) }
        }
    }
}

/** Every bill that MTN's menus take, for whoever would otherwise have to know its code. */
@Composable
private fun BillsPart(onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    PagePart(PayText.BILLS, modifier) {
        BoxWithConstraints(Modifier.padding(horizontal = 10.dp)) {
            val inOneRow = if (maxWidth < WIDE) Bills.ALL.size / 2 else Bills.ALL.size
            val style = rememberFitting(Bills.ALL.map { it.title }, MaterialTheme.typography.labelMedium, maxWidth / inOneRow - 4.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Bills.ALL.chunked(inOneRow).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { bill ->
                            PictureButton(
                                onClick = { onPay(bill.route) },
                                picture = { HueAvatar(bill.icon, bill.hue, Modifier.opensNext(TILE * 0.32f), TILE) },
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
    AppCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Lightning, Hue.YELLOW)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Electricity tokens", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Last: " + listOfNotNull(last.token.about?.replaceFirstChar { it.lowercase() }, asOf(last, today)).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.muted,
                )
            }
            Icon(AppIcons.CaretRight, contentDescription = null, tint = AppTheme.colors.muted)
        }
    }
}

/** "today 14:20", or "19 Dec". */
private fun asOf(token: BoughtToken, today: LocalDate): String =
    HomeStateBuilder.asOfLocal(Format.at(token.at, token.utcOffsetSeconds).toLocalDateTime(), today).unbroken()

/** From here on there is room for all bills in one row: a phone on its side, or a tablet. */
private val WIDE = 560.dp

/** How large a payee is among those to pay again, and a bill's tile. */
private val ROUND = 62.dp
private val TILE = 54.dp

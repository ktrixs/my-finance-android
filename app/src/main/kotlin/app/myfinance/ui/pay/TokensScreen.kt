package app.myfinance.ui.pay

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.ui.Format
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberBarOver
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class TokensViewModel @Inject constructor(book: PayBook) : ViewModel() {
    /** Null until they are read. */
    val tokens: StateFlow<List<BoughtToken>?> = book.data.filterNotNull().map(PayTab::tokens)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun TokensScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: TokensViewModel = hiltViewModel()) {
    val tokens by viewModel.tokens.collectAsStateWithLifecycle()
    TokensContent(tokens, onBack, onOpenTransaction)
}

/** Every electricity token there is a message of, for the one that never made it into the meter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TokensContent(tokens: List<BoughtToken>?, onBack: () -> Unit = {}, onOpenTransaction: (Long) -> Unit = {}, today: LocalDate = LocalDate.now()) {
    val list = rememberLazyListState()
    val scroll = rememberBarOver(list)
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Electricity tokens", subtitle = "From MoMo's messages, newest first", onBack = onBack, scrollBehavior = scroll) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = tokens != null,
            list = list,
            contentPadding = PaddingValues(
                start = ScreenPadding,
                top = padding.calculateTopPadding() + 4.dp,
                end = ScreenPadding,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            if (tokens == null) return@ArrivingList
            if (tokens.isEmpty()) {
                item("none") { EmptyState(AppIcons.Bolt, "No tokens yet", "Electricity you buy from MoMo shows up here with its token.") }
            }
            items(tokens, key = { it.txId }) { bought ->
                TokenCard(
                    bought.token,
                    title = bought.token.units?.let { "$it units" } ?: "Electricity",
                    about = listOfNotNull(
                        bought.token.meter?.let { "For $it" },
                        moneyText(bought.amountMinor, "RWF").unbroken(),
                        Format.shortDayTime(bought.at, bought.utcOffsetSeconds, today).unbroken(),
                    ).joinToString(" · "),
                    onClick = { onOpenTransaction(bought.txId) },
                ) {
                    Icon(AppIcons.ChevronRight, contentDescription = "Open this payment", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

package app.myfinance.ui.review

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.insights.Hue
import app.myfinance.parser.BinanceCardEmail
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ReviewViewModel @Inject constructor(private val dao: ReviewItemDao) : ViewModel() {
    /** Null until they are read. */
    val items: StateFlow<List<ReviewItemEntity>?> = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismiss(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }
}

@Composable
fun ReviewScreen(onBack: () -> Unit, viewModel: ReviewViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    Scaffold(
        topBar = { AppTopBar("Alerts to review", onBack = onBack, over = list) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = items != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item {
                Text(
                    "These alerts came from MoMo, MoKash, I&M or Binance, but the app doesn't know their layout yet, so they " +
                        "are not in your totals. They stay on this phone. Send the text to the developer to have the " +
                        "layout added, then dismiss it.",
                    Modifier.arrives().padding(horizontal = PageEdge).padding(bottom = 6.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppTheme.colors.muted,
                )
            }
            if (items?.isEmpty() == true) {
                item { EmptyState(AppIcons.CheckCircle, "Nothing to review", "The app has understood every alert so far.", hue = Hue.GREEN) }
            }
            items(items.orEmpty(), key = { it.id }) { item -> UnreadAlert(item, onDismiss = { viewModel.dismiss(item.id) }, Modifier.animateItem()) }
        }
    }
}

/** An alert as it came, to be copied, with where it came from and when. */
@Composable
private fun UnreadAlert(item: ReviewItemEntity, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        val offset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(item.receivedAt)).totalSeconds
        Text(item.sender ?: TxText.source(item.channel), style = MaterialTheme.typography.titleMedium)
        Text(Format.dateTime(item.receivedAt, offset), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
        Spacer(Modifier.height(8.dp))
        SelectionContainer { Text(item.rawText, style = MaterialTheme.typography.bodyMedium) }
        // Why a card payment isn't counted is something you can act on; the others name a layout.
        if (item.sender == BinanceCardEmail.SENDER) {
            Spacer(Modifier.height(8.dp))
            Text(item.reason, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(8.dp))
        SmallButton("Dismiss", onDismiss)
    }
}

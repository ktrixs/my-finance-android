package app.myfinance.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.parser.BinanceCardEmail
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.ScreenPadding
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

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
    Scaffold(
        topBar = { AppTopBar("Alerts to review", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingList(
            ready = items != null,
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item {
                Text(
                    "These alerts came from MoMo, MoKash, I&M or Binance, but the app doesn't know their layout yet, so they " +
                        "are not in your totals. They stay on this phone. Send the text to the developer to have the " +
                        "layout added, then dismiss it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (items?.isEmpty() == true) {
                item { Text("Nothing to review.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(items.orEmpty(), key = { it.id }) { item ->
                AppCard(Modifier.fillMaxWidth().animateItem(), contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val zone = ZoneId.systemDefault()
                        val offset = zone.rules.getOffset(java.time.Instant.ofEpochMilli(item.receivedAt)).totalSeconds
                        Text(
                            "${item.sender ?: TxText.source(item.channel)} · ${Format.dateTime(item.receivedAt, offset)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SelectionContainer { Text(item.rawText, style = MaterialTheme.typography.bodyMedium) }
                        // Why a card payment isn't counted is something you can act on; the others name a layout.
                        if (item.sender == BinanceCardEmail.SENDER) Text(item.reason, style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { viewModel.dismiss(item.id) }, modifier = Modifier.align(Alignment.End)) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }
    }
}
